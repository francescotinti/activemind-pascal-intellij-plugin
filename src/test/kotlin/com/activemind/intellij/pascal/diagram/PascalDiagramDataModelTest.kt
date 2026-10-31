package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.diagram.DiagramRelationships
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The diagram's nodes, edges and collapse state — tested, which 1.13.x said was impossible.
 *
 * That claim was wrong and is corrected here. `DiagramDataModel(project, provider)` needs no
 * `DiagramBuilder` and no `Graph2D`: those are needed to *render*, not to decide what to render. So the
 * node set, the edge set, and which class is collapsed are all reachable from a light test, and the
 * only thing genuinely left to the sandbox is the drawing itself.
 *
 * Each test builds its own model and disposes it, because the model is stateful by design — the
 * collapse set has to survive a refresh — and a shared one would let one test's folding decide
 * another's result.
 */
class PascalDiagramDataModelTest : BasePlatformTestCase() {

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

    private fun <T> withModel(seed: PascalTypeDecl? = null, body: (PascalDiagramDataModel) -> T): T {
        val model = PascalDiagramDataModel(project, provider, seed)
        return try {
            body(model)
        } finally {
            model.dispose()
        }
    }

    private fun family() {
        addUnit("Model", "IStore = interface\nend;\nTEntitaArchivio = class\nend;")
        addUnit("Fatture", "TFattura = class(TEntitaArchivio, IStore)\n  FImporto: Currency;\nend;", uses = "Model")
        addUnit("Anagrafiche", "TAnagrafica = class(TEntitaArchivio)\nend;", uses = "Model")
    }

    // ---------------------------------------------------------------- nodes and edges

    fun testEveryClassOfTheProjectBecomesANode() = withModel { model ->
        family()
        model.refreshDataModel()

        assertEquals(
            setOf("Model.IStore", "Model.TEntitaArchivio", "Fatture.TFattura", "Anagrafiche.TAnagrafica"),
            model.nodes.map { it.qualifiedName }.toSet(),
        )
    }

    fun testTheEdgesCarryTheRelationTheGraphProved() {
        family()
        withModel { model ->
            val byTarget = model.edges.associate { edge ->
                (edge.target.identifyingElement as PascalTypeDecl).name to edge.relationship
            }

            assertEquals(DiagramRelationships.GENERALIZATION, byTarget["TEntitaArchivio"])
            assertEquals(DiagramRelationships.REALIZATION, byTarget["IStore"])
        }
    }

    /** An ancestor outside the project has no node, so it has no edge either. */
    fun testAnEdgeToSomethingOutsideTheProjectIsNotDrawn() {
        addUnit("Derived", "TDerived = class(TNotAnywhere)\nend;")
        withModel { model ->
            assertEquals(1, model.nodes.size)
            assertEquals(0, model.edges.size)
        }
    }

    fun testARefreshDoesNotDuplicateNodes() {
        family()
        withModel { model ->
            val before = model.nodes.size
            model.refreshDataModel()
            model.refreshDataModel()

            assertEquals("nodes are keyed by name, so a rebuild replaces them", before, model.nodes.size)
        }
    }

    fun testTheClassTheDiagramWasOpenedOnIsAlwaysPresent() {
        family()
        withModel(seed = named("TFattura")) { model ->
            assertTrue(
                "opening a diagram on a class and not finding it would be the one unambiguous bug",
                model.nodes.any { it.qualifiedName == "Fatture.TFattura" },
            )
        }
    }

    fun testAMemberDroppedOnTheCanvasDoesNotBecomeANode() {
        family()
        withModel { model ->
            val field = PascalDiagramElementManager()
                .getNodeItems(named("TFattura"))
                .first { it is PascalFieldDecl }

            assertNull("only a class is a node", model.addElement(field as? com.intellij.psi.PsiElement))
        }
    }

    // ---------------------------------------------------------------- collapsing

    fun testNothingIsCollapsedToStartWith() {
        family()
        withModel { model ->
            assertFalse(model.isCollapsed(named("TFattura")))
            assertFalse(model.isEverythingCollapsed)
        }
    }

    fun testOneClassCanBeCollapsedWithoutAffectingTheOthers() {
        family()
        withModel { model ->
            model.setCollapsed(named("TFattura"), true)

            assertTrue(model.isCollapsed(named("TFattura")))
            assertFalse("its neighbour is untouched", model.isCollapsed(named("TAnagrafica")))
            assertFalse(model.isEverythingCollapsed)
        }
    }

    /** The member filter is what actually hides them, and it has to see the model's decision. */
    fun testACollapsedClassReportsNoMembersInAnyCategory() {
        family()
        withModel { model ->
            val contentManager = model.nodeContentManager as PascalDiagramNodeContentManager
            val type = named("TFattura")
            val field = PascalDiagramElementManager().getNodeItems(type).first { it is PascalFieldDecl }

            assertTrue(
                "expanded, the field is in the Fields category",
                PascalDiagramCategories.ALL.any { contentManager.isInCategory(type, field, it, null) },
            )

            model.setCollapsed(type, true)

            assertFalse(
                "collapsed, it is in none of them",
                PascalDiagramCategories.ALL.any { contentManager.isInCategory(type, field, it, null) },
            )
            assertTrue(
                "and its neighbour still shows its own",
                PascalDiagramCategories.ALL.any {
                    contentManager.isInCategory(named("TEntitaArchivio"), field, it, null)
                },
            )
        }
    }

    fun testCollapseAllAndExpandAllAreInverses() {
        family()
        withModel { model ->
            model.collapseAll()
            assertTrue(model.isEverythingCollapsed)
            assertTrue(model.isCollapsed(named("TFattura")))

            model.expandAll()
            assertFalse(model.isEverythingCollapsed)
            assertFalse(model.isCollapsed(named("TFattura")))
        }
    }

    /**
     * Collapsing has to survive a refresh, and a refresh throws every node away.
     *
     * This is the whole reason the set is keyed by qualified name instead of by node: collapsing a
     * class and then typing one character would otherwise expand it again.
     */
    fun testACollapsedClassStaysCollapsedAcrossARefresh() {
        family()
        withModel { model ->
            model.setCollapsed(named("TFattura"), true)

            model.refreshDataModel()

            assertTrue("the choice must outlive the nodes it was made on", model.isCollapsed(named("TFattura")))
        }
    }

    /**
     * After "collapse all", a class the next refresh *adds* starts collapsed too.
     *
     * Without this, "collapse all" would be undone by the following refresh for every node the rebuild
     * recreates — which is all of them — and the button would look like it had not worked.
     */
    fun testCollapseAllAlsoCoversClassesAddedLater() {
        family()
        withModel { model ->
            model.collapseAll()

            addUnit("Nuova", "TNuova = class\n  FCampo: Integer;\nend;")
            model.refreshDataModel()

            assertTrue("a class that appeared after the choice follows it", model.isCollapsed(named("TNuova")))
            assertTrue(model.isEverythingCollapsed)
        }
    }

    fun testExpandAllStopsCollapsingNewClassesToo() {
        family()
        withModel { model ->
            model.collapseAll()
            model.expandAll()

            addUnit("Nuova", "TNuova = class\nend;")
            model.refreshDataModel()

            assertFalse(model.isCollapsed(named("TNuova")))
        }
    }

    fun testCollapsingSomethingThatIsNotAClassIsIgnored() {
        family()
        withModel { model ->
            model.setCollapsed(null, true)
            model.setCollapsed(named("TFattura").containingFile, true)

            assertFalse(model.isEverythingCollapsed)
        }
    }
}
