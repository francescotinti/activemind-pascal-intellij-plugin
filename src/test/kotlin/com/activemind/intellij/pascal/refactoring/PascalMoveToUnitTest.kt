package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.psi.PsiFile
import com.intellij.refactoring.BaseRefactoringProcessor
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Moving a unit-level declaration into another unit of the project.
 *
 * Both files are pinned: what leaves the source, what arrives in the target and in which section, and
 * the `uses` clauses that keep every reference compiling. Driven through the processor, as Change
 * Signature is, so the usage view never opens and a conflict is `ConflictsInTestsException`.
 */
class PascalMoveToUnitTest : BasePlatformTestCase() {

    private fun target(text: String): PascalFile = myFixture.addFileToProject("target.pas", text) as PascalFile

    private fun declarationAtCaret(): PascalNamedElement =
        PascalMoveDeclaration.target(myFixture.file.findElementAt(myFixture.caretOffset)) ?: error("nothing movable at the caret")

    private fun move(source: String, target: PascalFile): Pair<String, String> {
        myFixture.configureByText("u.pas", source)
        BaseRefactoringProcessor.runWithDisabledPreview<RuntimeException> {
            PascalMoveToUnitProcessor(project, declarationAtCaret(), target).run()
        }
        return myFixture.file.text to target.text
    }

    private fun refused(source: String, target: PascalFile): String {
        myFixture.configureByText("u.pas", source)
        val before = myFixture.file.text to target.text
        val exception = org.junit.Assert.assertThrows(BaseRefactoringProcessor.ConflictsInTestsException::class.java) {
            BaseRefactoringProcessor.runWithDisabledPreview<RuntimeException> {
                PascalMoveToUnitProcessor(project, declarationAtCaret(), target).run()
            }
        }
        assertEquals("nothing is written on a conflict", before, myFixture.file.text to target.text)
        return exception.messages.joinToString("\n")
    }

    private val emptyTarget = """
        unit Target;
        interface
        implementation
        end.
    """.trimIndent()

    // ---------------------------------------------------------------- routines

    fun testARoutineMovesBothHalvesAndTheCallerImportsTheTarget() {
        val (source, target) = move(
            """
            unit U;
            interface
            function Ad<caret>d(A, B: Integer): Integer;
            implementation
            function Add(A, B: Integer): Integer;
            begin
              Result := A + B;
            end;
            procedure Caller;
            begin
              WriteLn(Add(1, 2));
            end;
            end.
            """.trimIndent(),
            target(emptyTarget),
        )
        assertEquals(
            """
            unit U;
            interface
            implementation
            uses
              Target;
            procedure Caller;
            begin
              WriteLn(Add(1, 2));
            end;
            end.
            """.trimIndent(),
            source,
        )
        assertEquals(
            """
            unit Target;
            interface
            function Add(A, B: Integer): Integer;
            implementation
            function Add(A, B: Integer): Integer;
            begin
              Result := A + B;
            end;
            end.
            """.trimIndent(),
            target,
        )
    }

    fun testACallerInAThirdUnitImportsTheTarget() {
        val caller = myFixture.addFileToProject(
            "caller.pas",
            """
            unit Caller;
            interface
            uses U;
            implementation
            procedure P;
            begin
              Greet;
            end;
            end.
            """.trimIndent(),
        )
        move(
            """
            unit U;
            interface
            procedure Gr<caret>eet;
            implementation
            procedure Greet;
            begin
            end;
            end.
            """.trimIndent(),
            target(emptyTarget),
        )
        // The caller names Greet only in a body, so the import goes to the implementation clause: an
        // interface import would be one more edge in the graph of interface uses, the only kind that cycles.
        assertTrue(caller.text, caller.text.contains("implementation\nuses\n  Target;"))
        assertTrue(caller.text, caller.text.contains("interface\nuses U;"))
    }

    // ---------------------------------------------------------------- types, constants

    fun testAConstantJoinsTheTargetsConstSection() {
        val (source, target) = move(
            """
            unit U;
            interface
            const
              A = 1;
              Lim<caret>it = 10;
            implementation
            end.
            """.trimIndent(),
            target(
                """
                unit Target;
                interface
                const
                  Base = 0;
                implementation
                end.
                """.trimIndent(),
            ),
        )
        assertEquals("unit U;\ninterface\nconst\n  A = 1;\nimplementation\nend.", source)
        assertEquals("unit Target;\ninterface\nconst\n  Base = 0;\n  Limit = 10;\nimplementation\nend.", target)
    }

    fun testAClassTakesItsMethodBodiesAlong() {
        val (source, target) = move(
            """
            unit U;
            interface
            type
              TFo<caret>o = class
              public
                procedure Run;
                procedure Stop;
              end;
            implementation
            procedure TFoo.Run;
            begin
            end;
            procedure TFoo.Stop;
            begin
            end;
            end.
            """.trimIndent(),
            target(emptyTarget),
        )
        assertEquals("unit U;\ninterface\nimplementation\nend.", source)
        assertEquals(
            """
            unit Target;
            interface
            type
              TFoo = class
              public
                procedure Run;
                procedure Stop;
              end;
            implementation
            procedure TFoo.Run;
            begin
            end;

            procedure TFoo.Stop;
            begin
            end;
            end.
            """.trimIndent(),
            target,
        )
    }

    // ---------------------------------------------------------------- what the moved text needs

    fun testTheTargetImportsWhatTheMovedTextUses() {
        myFixture.addFileToProject(
            "helpers.pas",
            "unit Helpers;\ninterface\nfunction Twice(X: Integer): Integer;\nimplementation\nfunction Twice(X: Integer): Integer;\nbegin\n  Result := X * 2;\nend;\nend.",
        )
        val (_, target) = move(
            """
            unit U;
            interface
            uses Helpers;
            function Qu<caret>ad(X: Integer): Integer;
            implementation
            function Quad(X: Integer): Integer;
            begin
              Result := Twice(Twice(X));
            end;
            end.
            """.trimIndent(),
            target(emptyTarget),
        )
        assertTrue(target, target.contains("uses\n  Helpers;"))
    }

    fun testADependencyOnTheSourcesInterfaceMakesTheTargetImportTheSource() {
        val (_, target) = move(
            """
            unit U;
            interface
            type
              TId = Integer;
            function Ne<caret>xt(X: TId): TId;
            implementation
            function Next(X: TId): TId;
            begin
              Result := X + 1;
            end;
            end.
            """.trimIndent(),
            target(emptyTarget),
        )
        assertTrue(target, target.contains("uses\n  U;"))
        assertTrue(target, target.contains("function Next(X: TId): TId;"))
    }

    // ---------------------------------------------------------------- conflicts

    fun testANameAlreadyInTheTargetIsAConflict() {
        val conflict = refused(
            "unit U;\ninterface\nprocedure Gr<caret>eet;\nimplementation\nprocedure Greet;\nbegin\nend;\nend.",
            target("unit Target;\ninterface\nprocedure Greet;\nimplementation\nprocedure Greet;\nbegin\nend;\nend."),
        )
        assertTrue(conflict, conflict.contains("Greet"))
    }

    fun testADependencyOnTheSourcesImplementationIsAConflict() {
        val conflict = refused(
            """
            unit U;
            interface
            procedure Us<caret>e;
            implementation
            const
              Secret = 1;
            procedure Use;
            begin
              WriteLn(Secret);
            end;
            end.
            """.trimIndent(),
            target(emptyTarget),
        )
        assertTrue(conflict, conflict.contains("Secret"))
    }

    /**
     * `TRec` needs `TId` from U's interface, so Target would import U in its interface; and U's interface
     * still declares `Current: TRec`, so U would import Target in its interface. FPC refuses that cycle.
     */
    fun testACircularInterfaceDependencyIsAConflict() {
        val conflict = refused(
            """
            unit U;
            interface
            type
              TId = Integer;
              TR<caret>ec = record Id: TId; end;
            var
              Current: TRec;
            implementation
            end.
            """.trimIndent(),
            target(emptyTarget),
        )
        assertTrue(conflict, conflict.contains("Target") || conflict.contains("circular", ignoreCase = true))
    }

    fun testANoninterfaceTargetIsAConflict() {
        val conflict = refused(
            "unit U;\ninterface\nprocedure Gr<caret>eet;\nimplementation\nprocedure Greet;\nbegin\nend;\nend.",
            target("program Target;\nbegin\nend."),
        )
        assertTrue(conflict, conflict.isNotBlank())
    }

    // ---------------------------------------------------------------- what the handler accepts

    fun testOnlyUnitLevelDeclarationsCanMove() {
        myFixture.configureByText(
            "u.pas",
            "unit U;\ninterface\ntype\n  TFoo = class\n  public\n    procedure Bar(Arg: Integer);\n  end;\nimplementation\nprocedure TFoo.Bar(Arg: Integer);\nbegin\nend;\nend.",
        )
        val handler = PascalMoveToUnitHandler()
        val file = myFixture.file
        val method = file.findElementAt(file.text.indexOf("TFoo.Bar") + 6)!!
        val parameter = file.findElementAt(file.text.indexOf("Arg: Integer);\nbegin") + 1)!!
        val type = file.findElementAt(file.text.indexOf("TFoo = class") + 1)!!
        assertFalse("a method", handler.canMove(arrayOf(method), null, null))
        assertFalse("a parameter", handler.canMove(arrayOf(parameter), null, null))
        assertTrue("a type", handler.canMove(arrayOf(type), null, null))
    }

    // ---------------------------------------------------------------- undo

    fun testOneUndoPutsBothFilesBack() {
        val targetText = emptyTarget
        val targetFile = target(targetText)
        val sourceText = "unit U;\ninterface\nprocedure Gr<caret>eet;\nimplementation\nprocedure Greet;\nbegin\nend;\nend."
        val (source, _) = move(sourceText, targetFile)
        assertFalse(source.contains("Greet"))

        // The command touched a file that is not open, so the platform asks before undoing it.
        val file: PsiFile = myFixture.file
        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).getSelectedEditor(file.virtualFile)
        val previous = com.intellij.openapi.ui.TestDialogManager.setTestDialog(com.intellij.openapi.ui.TestDialog.OK)
        try {
            com.intellij.openapi.command.undo.UndoManager.getInstance(project).undo(editor)
        } finally {
            com.intellij.openapi.ui.TestDialogManager.setTestDialog(previous)
        }
        assertEquals(sourceText.replace("<caret>", ""), file.fileDocument.text)
        assertEquals(targetText, targetFile.fileDocument.text)
    }
}
