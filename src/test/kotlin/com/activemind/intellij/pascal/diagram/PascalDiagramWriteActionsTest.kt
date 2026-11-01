package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.generate.PascalMemberGeneration
import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.diagram.DiagramNode
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.psi.PsiElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * What the canvas offers, and on what.
 *
 * The dialogs are not driven here — a modal dialog cannot be shown in a light test — so what is checked
 * is everything decided before and after one: which nodes offer which action, and whether the action
 * asks the platform to wrap it in a write command. The writing itself is covered by
 * `PascalAddMemberTest` and `PascalNewClassTest`, which drive the planners directly.
 *
 * The `isUndoable` tests are a regression net for 1.14.0, which shipped three presentation-only
 * actions taking a write lock and an undo slot because `DiagramAction.isUndoable` returns true by
 * default.
 */
class PascalDiagramWriteActionsTest : BasePlatformTestCase() {

    private val provider = PascalUmlProvider()

    private fun addUnit(name: String, types: String) {
        myFixture.addFileToProject(
            "${name.lowercase()}.pas",
            """
            unit $name;
            interface
            type
            ${types.trimIndent().prependIndent("  ")}
            implementation
            end.
            """.trimIndent(),
        )
    }

    private fun named(name: String): PascalTypeDecl =
        PascalClassGraph.getInstance(project).declaredTypes().first { it.name == name }

    private fun nodeFor(name: String): DiagramNode<PsiElement> = PascalDiagramNode(named(name), provider)

    private fun model(): PascalDiagramDataModel = PascalDiagramDataModel(project, provider, null)

    private fun writeActions() = listOf(
        PascalDiagramNewFieldAction(),
        PascalDiagramNewPropertyAction(),
        PascalDiagramNewDerivedClassAction(),
        PascalDiagramOverrideMethodsAction(),
    )

    // ---------------------------------------------------------------- what is offered, and where

    fun testAllWriteActionsAreOfferedOnAClass() {
        addUnit("Model", "TThing = class\nend;")
        val node = nodeFor("TThing")

        writeActions().forEach {
            assertTrue("${it.javaClass.simpleName} must be available on a class", it.isAvailable(node))
        }
    }

    fun testNoWriteActionIsOfferedOnAnInterfaceRecordOrHelper() {
        addUnit(
            "Model",
            """
            IStore = interface
            end;
            TThing = class
            end;
            TPoint = record
              X: Integer;
            end;
            TThingHelper = class helper for TThing
            end;
            """,
        )

        listOf("IStore", "TPoint", "TThingHelper").forEach { typeName ->
            val node = nodeFor(typeName)
            writeActions().forEach {
                assertFalse(
                    "${it.javaClass.simpleName} must not be offered on $typeName",
                    it.isAvailable(node),
                )
            }
        }
    }

    /**
     * `classOf` resolves an element to the class that **contains** it, and that is the contract.
     *
     * It is what makes the Structure View entry work: there the user selects a field, and "New Field"
     * has to act on the class the field belongs to. On the canvas the question never arises, because a
     * node's element is always a type declaration.
     *
     * It also has to survive being handed anything at all, which is the erasure hazard of 1.13.1 one
     * layer up: the parameter is `Any?` so a member, a file and a null all answer rather than throw.
     */
    fun testAnyElementResolvesToTheClassThatContainsIt() {
        addUnit("Model", "TThing = class\n  FCampo: Integer;\nend;")
        val field = PascalDiagramElementManager().getNodeItems(named("TThing")).first() as PsiElement

        assertEquals(
            "a field resolves to its own class, which is what the Structure View entry relies on",
            PascalMemberGeneration.classOf(named("TThing")),
            PascalMemberGeneration.classOf(field),
        )
        assertNull("nothing resolves to nothing", PascalMemberGeneration.classOf(null))
        assertNull("a file is not inside a class", PascalMemberGeneration.classOf(named("TThing").containingFile))
        writeActions().forEach { assertFalse("a null node offers nothing", it.isAvailable(null)) }
    }

    // ---------------------------------------------------------------- the undo contract

    /**
     * The write actions open their own command, so the platform must not open one around them.
     *
     * `DiagramAction.actionPerformed` wraps the action in a `WriteCommandAction` when `isUndoable` is
     * true — and it also runs the preparation step in a `ReadAction`, under which a modal dialog must
     * not be shown. Both reasons point the same way.
     */
    fun testTheWriteActionsTellThePlatformNotToWrapThem() {
        writeActions().forEach {
            assertFalse(
                "${it.javaClass.simpleName} must not be platform-wrapped",
                it.isUndoable(noEvent()),
            )
        }
    }

    /** 1.14.0 regression: folding a class changes nothing and must not reach the undo stack. */
    fun testTheCollapseActionsAreNotUndoable() {
        listOf(
            PascalToggleClassBodyAction(),
            PascalCollapseAllClassesAction(),
            PascalExpandAllClassesAction(),
        ).forEach {
            assertFalse(
                "${it.javaClass.simpleName} changes no code, so it must not be undoable",
                it.isUndoable(noEvent()),
            )
        }
    }

    // ---------------------------------------------------------------- the canvas afterwards

    /**
     * A class created from the canvas lands on the canvas.
     *
     * The dialog cannot run here, so the step after it is exercised directly: the model has to accept a
     * declaration it did not enumerate itself, which is what `addElement` is for.
     */
    fun testAClassAddedAfterwardsBecomesANode() {
        addUnit("Base", "TBase = class\nend;")
        val model = model()
        try {
            addUnit("Derived", "TDerived = class\nend;")
            val added = model.addElement(named("TDerived"))

            assertNotNull("the new class must become a node", added)
            assertTrue(model.nodes.any { it.qualifiedName == "Derived.TDerived" })
        } finally {
            model.dispose()
        }
    }

    /** A real event from the platform's own test factory, not a stand-in. */
    private fun noEvent(): AnActionEvent =
        com.intellij.testFramework.TestActionEvent.createTestEvent(DataContext { null })
}
