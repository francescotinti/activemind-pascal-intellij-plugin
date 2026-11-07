package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.util.concurrent.Callable
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * What the canvas asks while it **paints**, answered without touching PSI, stubs or indices.
 *
 * IntelliJ IDEA 2026.3 forbids the read/write lock inside `paint()`: a `ReadAction` taken there is reported
 * and runs **without** the lock, and every PSI access inside it then fails `softAssertReadAccess`. The
 * Diagrams plugin builds its node components inside the paint
 * (`DefaultUmlRenderer.tuneNode → DiagramNodeContainer.<init>`), and from there it calls the node's icon,
 * tooltip and qualified name, the content manager's `isInCategory`, the visibility manager's level and the
 * element manager's item icons and labels. 1.44.0 computed all of them from the PSI on the spot, which on
 * 2026.3 meant a hundred «Plugin to blame» errors per diagram and a canvas with nothing on it.
 *
 * A light test cannot forbid the lock — `ApplicationEx.withLocksProhibited` is `@ApiStatus.Internal` — but
 * it can do the next best thing: run the paint-path calls on a pooled thread **without a read action**. Any
 * PSI read there asserts read access, and in tests that assertion is a failure. So each test here says:
 * the answer the canvas needs is already in hand when the canvas asks for it.
 */
class PascalDiagramPaintPathTest : BasePlatformTestCase() {

    private val provider = PascalUmlProvider()

    private fun addUnit(name: String, types: String, uses: String? = null) {
        myFixture.addFileToProject(
            "${name.lowercase()}.pas",
            """
            unit $name;
            interface
            ${uses?.let { "uses $it;" } ?: ""}
            type
            ${types.trimIndent().prependIndent("  ")}
            implementation
            end.
            """.trimIndent(),
        )
    }

    private fun named(name: String): PascalTypeDecl =
        PascalClassGraph.getInstance(project).declaredTypes().first { it.name == name }

    private fun family() {
        addUnit("Model", "IStore = interface\nend;\nTEntitaArchivio = class\nend;")
        addUnit(
            "Fatture",
            """
            TFattura = class(TEntitaArchivio, IStore)
            private
              FImporto: Currency;
            protected
              function GetImporto: Currency;
            public
              property Importo: Currency read GetImporto;
            end;
            """,
            uses = "Model",
        )
    }

    private fun <T> withModel(body: (PascalDiagramDataModel) -> T): T {
        val model = PascalDiagramDataModel(project, provider, null)
        return try {
            body(model)
        } finally {
            model.dispose()
        }
    }

    /**
     * Runs [body] the way the canvas runs: on a thread that holds no read action.
     *
     * The guard inside is there because the platform's threading assertions are silent when they are
     * satisfied — a harness that accidentally ran under the lock would prove nothing and look green.
     */
    private fun <T> offTheLock(body: () -> T): T {
        val future = ApplicationManager.getApplication().executeOnPooledThread(
            Callable {
                assertFalse("the paint harness must run without read access", ApplicationManager.getApplication().isReadAccessAllowed)
                body()
            },
        )
        return try {
            future.get(30, TimeUnit.SECONDS)
        } catch (e: ExecutionException) {
            throw e.cause ?: e
        }
    }

    private fun PascalDiagramDataModel.nodeNamed(fqn: String): PascalDiagramNode =
        nodes.first { it.qualifiedName == fqn }

    // ---------------------------------------------------------------- the node itself

    fun testANodeAnswersIconTooltipAndQualifiedNameOffTheLock() {
        family()
        withModel { model ->
            val node = model.nodeNamed("Fatture.TFattura")

            offTheLock {
                assertSame(AllIcons.Nodes.Class, node.icon)
                assertEquals("Fatture.TFattura", node.tooltip)
                assertEquals("Fatture.TFattura", node.qualifiedName)
                assertEquals("TFattura", model.getNodeName(node))
            }
        }
    }

    fun testAnInterfaceNodeCarriesTheInterfaceIcon() {
        family()
        withModel { model ->
            val node = model.nodeNamed("Model.IStore")
            offTheLock { assertSame(AllIcons.Nodes.Interface, node.icon) }
        }
    }

    // ---------------------------------------------------------------- the item filter

    fun testCollapseStateIsReadOffTheLock() {
        family()
        withModel { model ->
            val type = named("TFattura")
            val contentManager = model.nodeContentManager as PascalDiagramNodeContentManager
            val field = PascalDiagramElementManager().getNodeItems(type).first { it is PascalFieldDecl }

            offTheLock {
                assertFalse(model.isCollapsed(type))
                assertTrue(contentManager.isInCategory(type, field, PascalDiagramCategories.FIELDS, null))
            }

            model.setCollapsed(type, true)

            offTheLock {
                assertTrue(model.isCollapsed(type))
                assertFalse(contentManager.isInCategory(type, field, PascalDiagramCategories.FIELDS, null))
            }
        }
    }

    fun testVisibilityLevelsAreReadOffTheLock() {
        family()
        withModel { model ->
            val type = named("TFattura")
            val items = PascalDiagramElementManager().getNodeItems(type)
            val field = items.first { it is PascalFieldDecl }
            val method = items.first { it is PascalRoutineDecl }
            val visibility = model.visibilityManager

            offTheLock {
                assertEquals("private", visibility.getVisibilityLevel(field)?.name)
                assertEquals("protected", visibility.getVisibilityLevel(method)?.name)
            }
        }
    }

    // ---------------------------------------------------------------- the cache itself

    /**
     * The cache says what the live computation says, row by row.
     *
     * The live functions (`labelFor`, `iconFor`, `categoryOf`, `PascalVisibility`) are the one definition of
     * each answer and stay tested by `PascalDiagramTest`; this checks that moving *when* they run did not
     * change *what* they return.
     */
    fun testTheCacheAgreesWithTheLiveComputation() {
        family()
        withModel { model ->
            val type = named("TFattura")
            val elementManager = PascalDiagramElementManager()
            val visibility = PascalDiagramVisibilityManager()
            val node = model.presentation.nodeOf(type) ?: error("the model must have recorded TFattura")

            assertEquals(elementManager.getNodeItems(type).toList(), node.items)
            assertTrue("the fixture must have members", node.items.isNotEmpty())
            node.items.forEach { member ->
                val item = model.presentation.itemOf(member) ?: error("every member must be recorded: $member")
                assertEquals(elementManager.labelFor(member), item.label)
                assertSame(elementManager.iconFor(member), item.icon)
                assertSame(PascalDiagramCategories.categoryOf(member), item.category)
                assertEquals(visibility.getVisibilityLevel(member)?.name, item.visibility?.name)
            }
        }
    }

    /** A refresh throws every node away; the cache must be refilled, not left pointing at dead rows. */
    fun testTheCacheSurvivesARefresh() {
        family()
        withModel { model ->
            addUnit("Nuova", "TNuova = class\n  FCampo: Integer;\nend;")
            model.refreshDataModel()

            val type = named("TNuova")
            val node = model.nodeNamed("Nuova.TNuova")
            val field = model.presentation.nodeOf(type)?.items?.single() ?: error("TNuova's field must be recorded")

            offTheLock {
                assertEquals("TNuova", model.getNodeName(node))
                assertSame(AllIcons.Nodes.Field, model.visibilityManager.let { model.presentation.itemOf(field)?.icon })
                assertEquals("public", model.visibilityManager.getVisibilityLevel(field)?.name)
                assertFalse(model.isCollapsed(type))
            }
        }
    }

    /** A declaration the model never built is not answered with a read where a read is forbidden. */
    fun testAnUnknownDeclarationIsNotCollapsedAndReadsNothingOffTheLock() {
        family()
        withModel { model ->
            addUnit("Altra", "TAltra = class\nend;")
            val stranger = named("TAltra") // not in the model: no refresh since it was added

            offTheLock { assertFalse(model.isCollapsed(stranger)) }
        }
    }

    // ---------------------------------------------------------------- the hover

    /**
     * The tooltip is asked on `mouseMoved`, which is not paint but has no read action either: 1.44.0 on
     * 2026.3 threw «Read access is allowed from inside read-action only» out of the mouse handler, twice per
     * hover. The element manager has to take the read action itself.
     */
    fun testTheNodeTooltipTakesItsOwnReadAction() {
        family()
        val type = named("TFattura")
        val method = PascalDiagramElementManager().getNodeItems(type).first { it is PascalRoutineDecl }
        val elementManager = PascalDiagramElementManager()

        offTheLock {
            assertEquals("Fatture.TFattura", elementManager.getNodeTooltip(type))
            assertTrue(elementManager.getNodeTooltip(method as com.intellij.psi.PsiElement).orEmpty().contains("GetImporto"))
        }
    }
}
