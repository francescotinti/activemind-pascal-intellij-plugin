package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Moving a declaration between the interface and the implementation of its unit.
 *
 * Every output is pinned byte for byte. The shape of what is left behind and of what arrives — the
 * section keyword that goes along or stays, the comment that follows its declaration, the indentation
 * of a new section — is the whole difficulty of this refactoring, and a substring check would pass on
 * a unit that no longer compiles.
 */
class PascalMoveDeclarationTest : BasePlatformTestCase() {

    private val toInterface = "Move to interface section"
    private val toImplementation = "Move to implementation section"

    // ---------------------------------------------------------------- routines

    fun testARoutineMovedToTheInterfaceGetsItsHeadingCopied() {
        assertEquals(
            """
            unit U;
            interface
            function Add(A, B: Integer): Integer;
            implementation
            function Add(A, B: Integer): Integer;
            begin
              Result := A + B;
            end;
            end.
            """.trimIndent(),
            move(
                """
                unit U;
                interface
                implementation
                function Ad<caret>d(A, B: Integer): Integer;
                begin
                  Result := A + B;
                end;
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testTheHeadingKeepsItsDirectivesAndLandsAfterTheLastDeclaration() {
        assertEquals(
            """
            unit U;
            interface
            uses SysUtils;
            const
              Limit = 1;
            procedure Fast(X: Integer); inline;
            implementation
            procedure Fast(X: Integer); inline;
            begin
            end;
            end.
            """.trimIndent(),
            move(
                """
                unit U;
                interface
                uses SysUtils;
                const
                  Limit = 1;
                implementation
                procedure Fa<caret>st(X: Integer); inline;
                begin
                end;
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testARoutineMovedToTheImplementationLosesItsHeadingAndKeepsItsBody() {
        assertEquals(
            """
            unit U;
            interface
            implementation
            procedure Helper;
            begin
            end;
            end.
            """.trimIndent(),
            move(
                """
                unit U;
                interface
                procedure Hel<caret>per;
                implementation
                procedure Helper;
                begin
                end;
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testTheCommentAboveAHeadingFollowsItToTheBody() {
        assertEquals(
            """
            unit U;
            interface
            procedure Kept;
            implementation
            // Does the thing.
            procedure Helper;
            begin
            end;
            procedure Kept;
            begin
            end;
            end.
            """.trimIndent(),
            move(
                """
                unit U;
                interface
                // Does the thing.
                procedure Hel<caret>per;
                procedure Kept;
                implementation
                procedure Helper;
                begin
                end;
                procedure Kept;
                begin
                end;
                end.
                """.trimIndent(),
            ),
        )
    }

    // ---------------------------------------------------------------- types, constants, variables

    fun testTheLastDeclarationOfASectionTakesTheKeywordAlong() {
        assertEquals(
            """
            unit U;
            interface
            implementation
            const
              Limit = 10;
            end.
            """.trimIndent(),
            move(
                """
                unit U;
                interface
                const
                  Lim<caret>it = 10;
                implementation
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testATypeMovesWithItsCommentAndLeavesTheSectionToTheOthers() {
        assertEquals(
            """
            unit U;
            interface
            type
              TOther = Integer;
            implementation
            type
              // The point.
              TPoint = record X: Integer; end;
            end.
            """.trimIndent(),
            move(
                """
                unit U;
                interface
                type
                  // The point.
                  TPo<caret>int = record X: Integer; end;
                  TOther = Integer;
                implementation
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testAConstantJoinsAnInterfaceSectionOfTheSameKind() {
        assertEquals(
            """
            unit U;
            interface
            const
              A = 1;
              B = 2;
            implementation
            end.
            """.trimIndent(),
            move(
                """
                unit U;
                interface
                const
                  A = 1;
                implementation
                const
                  B<caret> = 2;
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testAVariableMovedToTheImplementationGoesBeforeEveryBody() {
        assertEquals(
            """
            unit U;
            interface
            implementation
            uses SysUtils;
            var
              Count: Integer;
            procedure P;
            begin
              Count := 1;
            end;
            end.
            """.trimIndent(),
            move(
                """
                unit U;
                interface
                var
                  Cou<caret>nt: Integer;
                implementation
                uses SysUtils;
                procedure P;
                begin
                  Count := 1;
                end;
                end.
                """.trimIndent(),
            ),
        )
    }

    // ---------------------------------------------------------------- what is refused

    fun testAHeadingThatWouldExposeAPrivateTypeIsRefused() {
        val reason = refused(
            """
            unit U;
            interface
            implementation
            type
              TSecret = class end;
            procedure Us<caret>e(S: TSecret);
            begin
            end;
            end.
            """.trimIndent(),
        )
        assertTrue(reason, reason.contains("TSecret"))
    }

    fun testADeclarationUsedByAnotherUnitStaysInTheInterface() {
        myFixture.addFileToProject(
            "client.pas",
            """
            unit Client;
            interface
            uses U;
            implementation
            procedure P;
            begin
              WriteLn(Shared);
            end;
            end.
            """.trimIndent(),
        )
        val reason = refused(
            """
            unit U;
            interface
            const
              Sha<caret>red = 42;
            implementation
            end.
            """.trimIndent(),
        )
        assertTrue(reason, reason.contains("Shared"))
        assertTrue(reason, reason.contains("client.pas"))
    }

    fun testARoutineWithoutABodyCannotBeMovedToTheImplementation() {
        val reason = refused(
            """
            unit U;
            interface
            procedure Decl<caret>aredOnly;
            implementation
            end.
            """.trimIndent(),
        )
        assertTrue(reason, reason.contains("DeclaredOnly"))
    }

    fun testARoutineAlreadyDeclaredIsNotCopiedTwice() {
        val reason = refused(
            """
            unit U;
            interface
            procedure Twice;
            implementation
            procedure Twi<caret>ce;
            begin
            end;
            end.
            """.trimIndent(),
        )
        assertTrue(reason, reason.contains("Twice"))
    }

    fun testAMethodIsNotOffered() {
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            type
              TFoo = class
              public
                procedure Bar;
              end;
            implementation
            procedure TFoo.B<caret>ar;
            begin
            end;
            end.
            """.trimIndent(),
        )
        assertTrue(myFixture.availableIntentions.none { it.text == toInterface || it.text == toImplementation })
    }

    fun testOnlyTheRightDirectionIsOffered() {
        myFixture.configureByText("u.pas", "unit U;\ninterface\nconst\n  A<caret> = 1;\nimplementation\nend.")
        val texts = myFixture.availableIntentions.map { it.text }
        assertTrue(texts.toString(), toImplementation in texts)
        assertFalse(texts.toString(), toInterface in texts)
    }

    // ---------------------------------------------------------------- through the IDE

    fun testTheIntentionAppliesAndPreviews() {
        val text = """
            unit U;
            interface
            implementation
            function Ad<caret>d(A, B: Integer): Integer;
            begin
              Result := A + B;
            end;
            end.
        """.trimIndent()
        myFixture.configureByText("u.pas", text)
        val intention = myFixture.findSingleIntention(toInterface)

        val preview = myFixture.getIntentionPreviewText(intention).orEmpty()
        assertTrue("the preview shows the heading in the interface: $preview", preview.contains("interface\nfunction Add(A, B: Integer): Integer;\nimplementation"))
        assertEquals("the preview does not touch the file", text.replace("<caret>", ""), myFixture.file.text)

        myFixture.launchAction(intention)
        assertTrue(myFixture.file.text, myFixture.file.text.contains("interface\nfunction Add(A, B: Integer): Integer;\nimplementation"))
    }

    fun testOneUndoPutsTheFileBack() {
        val file = myFixture.configureByText(
            "u.pas",
            "unit U;\ninterface\ntype\n  TA<caret> = Integer;\n  TB = Integer;\nimplementation\nend.",
        ) as PascalFile
        val document = file.fileDocument
        val before = document.text
        val plan = PascalMoveDeclaration.plan(file, targetAtCaret(), checkUsages = false) as PascalMoveDeclarationPlan.Ready
        PascalTextEdits.apply(project, file, plan.edits, "move")
        assertTrue(document.text != before)

        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).getSelectedEditor(file.virtualFile)
        com.intellij.openapi.command.undo.UndoManager.getInstance(project).undo(editor)
        assertEquals(before, document.text)
    }

    // ---------------------------------------------------------------- helpers

    private fun targetAtCaret(): PascalNamedElement =
        PascalMoveDeclaration.target(myFixture.file.findElementAt(myFixture.caretOffset))
            ?: error("no movable declaration at the caret")

    /** Plans against the declaration under the caret and drives the shipped writer. */
    private fun move(text: String): String {
        val file = myFixture.configureByText("u.pas", text) as PascalFile
        val plan = PascalMoveDeclaration.plan(file, targetAtCaret(), checkUsages = true)
        val ready = plan as? PascalMoveDeclarationPlan.Ready ?: error("refused: $plan")
        PascalTextEdits.apply(project, file, ready.edits, "move")
        return file.text
    }

    private fun refused(text: String): String {
        val file = myFixture.configureByText("u.pas", text) as PascalFile
        val plan = PascalMoveDeclaration.plan(file, targetAtCaret(), checkUsages = true)
        return (plan as? PascalMoveDeclarationPlan.Refused)?.reason ?: error("not refused: $plan")
    }

    @Suppress("unused")
    private fun named(file: PascalFile, name: String): PascalNamedElement =
        PsiTreeUtil.findChildrenOfType(file, PascalNamedElement::class.java).first { it.name == name }
}
