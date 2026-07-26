package com.activemind.intellij.pascal.editor

import com.intellij.openapi.actionSystem.IdeActions
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalEditorFeaturesTest : BasePlatformTestCase() {

    /**
     * Highlighting must not start while the project is still indexing.
     *
     * Introducing a stub index made the fixture index on setup, and indexing cancels the daemon —
     * which a highlighting test reports as "You must not cancel daemon inside highlighting test".
     * The production code is not involved; the test simply has to wait for smart mode.
     */
    private fun awaitSmartMode() {
        com.intellij.testFramework.DumbModeTestUtils.waitForSmartMode(project)
    }

    // --- commenter --------------------------------------------------------------

    fun testLineCommentToggle() {
        myFixture.configureByText("T.pas", "begin\n  WriteLn<caret>('x');\nend.")
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
        assertTrue("line must be commented", myFixture.editor.document.text.contains("//  WriteLn('x');")
            || myFixture.editor.document.text.contains("//WriteLn"))
    }

    fun testLineCommentIsReversible() {
        myFixture.configureByText("T.pas", "begin\n<selection>  WriteLn('x');</selection>\nend.")
        val original = myFixture.editor.document.text
        // A selection keeps both toggles on the same line; with a bare caret the first action
        // moves the caret down and the second would comment a different line.
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_LINE)
        assertEquals("toggling twice must restore the source", original, myFixture.editor.document.text)
    }

    fun testBlockCommentUsesBraces() {
        myFixture.configureByText("T.pas", "begin\n<selection>WriteLn('x');</selection>\nend.")
        myFixture.performEditorAction(IdeActions.ACTION_COMMENT_BLOCK)
        val text = myFixture.editor.document.text
        assertTrue("block comment must use { }", text.contains("{WriteLn('x');}"))
    }

    // --- folding ----------------------------------------------------------------

    fun testFoldingProducesRegionsWithoutCrashing() {
        myFixture.configureByText(
            "T.pas",
            """
            unit U;
            interface
            const
              A = 1;
            implementation
            procedure Long;
            begin
              WriteLn('one');
              WriteLn('two');
              WriteLn('three');
            end;
            end.
            """.trimIndent()
        )
        awaitSmartMode()
        myFixture.doHighlighting() // folding regions are produced by the highlighting pass
        val regions = myFixture.editor.foldingModel.allFoldRegions
        assertTrue("expected at least one fold region", regions.isNotEmpty())
        assertTrue("nothing may be collapsed on open", regions.none { !it.isExpanded })
    }

    fun testFoldingOnBrokenFileDoesNotCrash() {
        myFixture.configureByText("T.pas", "unit U; interface const A = ; implementation")
        awaitSmartMode()
        myFixture.doHighlighting()
        assertNotNull(myFixture.editor.foldingModel.allFoldRegions)
    }

    // --- structure view ---------------------------------------------------------

    fun testStructureViewListsDeclarations() {
        myFixture.configureByText(
            "T.pas",
            """
            unit U;
            interface
            const
              Max = 100;
            type
              TId = Integer;
            implementation
            procedure DoWork;
            begin
            end;
            end.
            """.trimIndent()
        )
        // Build the model straight from the factory: the UI component is not on the test
        // classpath, and the tree contents are what we actually want to assert.
        val builder = com.activemind.intellij.pascal.navigation.PascalStructureViewFactory()
            .getStructureViewBuilder(myFixture.file)
        val model = (builder as com.intellij.ide.structureView.TreeBasedStructureViewBuilder)
            .createStructureViewModel(null)

        val labels = mutableListOf<String>()
        fun walk(element: com.intellij.ide.structureView.StructureViewTreeElement) {
            labels += element.presentation.presentableText.orEmpty()
            element.children.forEach { child ->
                (child as? com.intellij.ide.structureView.StructureViewTreeElement)?.let(::walk)
            }
        }
        walk(model.root)
        assertTrue("structure must mention the constant, got $labels", labels.any { it.contains("Max") })
        assertTrue("structure must mention the type, got $labels", labels.any { it.contains("TId") })
        assertTrue("structure must mention the routine, got $labels", labels.any { it.contains("DoWork") })
    }
}
