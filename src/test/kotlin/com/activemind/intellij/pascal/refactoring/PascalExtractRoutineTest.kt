package com.activemind.intellij.pascal.refactoring

import com.intellij.openapi.util.TextRange
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Extract Routine: whole statements of one list, or one expression, become a routine of their own.
 *
 * The analysis decides the parameters — by value, `var`, or a local of the new routine — from how the
 * selection reads and writes each name and whether the rest of the body still needs it. Every output is
 * pinned byte for byte: the heading, the `var` block, the reindented body, where the routine lands and
 * what the selection turns into are the whole refactoring.
 */
class PascalExtractRoutineTest : BasePlatformTestCase() {

    private fun selectionRange(): TextRange {
        val selection = myFixture.editor.selectionModel
        return if (selection.hasSelection()) TextRange(selection.selectionStart, selection.selectionEnd)
        else TextRange(myFixture.caretOffset, myFixture.caretOffset)
    }

    private fun analyze(text: String): PascalExtractAnalysis {
        myFixture.configureByText("u.pas", text)
        return PascalExtractRoutine.analyze(myFixture.file, selectionRange())
    }

    private fun extract(text: String, name: String): String {
        val analysis = analyze(text) as? PascalExtractAnalysis.Ready ?: error("refused: ${analyze(text)}")
        val plan = PascalExtractRoutine.plan(analysis, name) as? PascalExtractPlan.Ready ?: error("plan refused")
        PascalExtractRoutineHandler.apply(project, myFixture.file, plan)
        return myFixture.file.text
    }

    private fun refused(text: String): String =
        (analyze(text) as? PascalExtractAnalysis.Refused)?.reason ?: error("not refused: ${analyze(text)}")

    // ---------------------------------------------------------------- statements

    fun testALoopBecomesAProcedureWithAVarParameterAndALocal() {
        assertEquals(
            """
            unit U;
            interface
            implementation
            procedure Compute(var Total: Integer);
            var
              I: Integer;
            begin
              for I := 1 to 10 do
                Total := Total + I;
            end;

            procedure Work;
            var
              I, Total: Integer;
            begin
              Total := 0;
              Compute(Total);
              WriteLn(Total);
            end;
            end.
            """.trimIndent(),
            extract(
                """
                unit U;
                interface
                implementation
                procedure Work;
                var
                  I, Total: Integer;
                begin
                  Total := 0;
                  <selection>for I := 1 to 10 do
                    Total := Total + I;</selection>
                  WriteLn(Total);
                end;
                end.
                """.trimIndent(),
                "Compute",
            ),
        )
    }

    fun testAValueOnlyReadIsPassedByValue() {
        assertEquals(
            """
            unit U;
            interface
            implementation
            procedure Show(N: Integer);
            begin
              WriteLn(N);
              WriteLn(N * 2);
            end;

            procedure Work(N: Integer);
            begin
              Show(N);
            end;
            end.
            """.trimIndent(),
            extract(
                """
                unit U;
                interface
                implementation
                procedure Work(N: Integer);
                begin
                  <selection>WriteLn(N);
                  WriteLn(N * 2);</selection>
                end;
                end.
                """.trimIndent(),
                "Show",
            ),
        )
    }

    fun testAVariableWrittenInsideALoopBodyIsPassedByVar() {
        val result = extract(
            """
            unit U;
            interface
            implementation
            procedure Work;
            var
              Count: Integer;
            begin
              Count := 0;
              while Count < 10 do
              begin
                <selection>Count := Count + 1;</selection>
              end;
            end;
            end.
            """.trimIndent(),
            "Step",
        )
        assertTrue(result, result.contains("procedure Step(var Count: Integer);\nbegin\n  Count := Count + 1;\nend;"))
        assertTrue(result, result.contains("    Step(Count);"))
    }

    fun testAVariableWrittenFirstAndUnusedAfterwardsBecomesALocal() {
        val result = extract(
            """
            unit U;
            interface
            implementation
            procedure Work;
            var
              Tmp: string;
            begin
              <selection>Tmp := 'a';
              WriteLn(Tmp);</selection>
            end;
            end.
            """.trimIndent(),
            "Say",
        )
        assertTrue(result, result.contains("procedure Say;\nvar\n  Tmp: string;\nbegin\n  Tmp := 'a';\n  WriteLn(Tmp);\nend;"))
        assertTrue(result, result.contains("begin\n  Say;\nend;"))
    }

    fun testAnArgumentOfAVarParameterCountsAsAWrite() {
        val result = extract(
            """
            unit U;
            interface
            implementation
            procedure Fill(var S: string);
            begin
              S := 'x';
            end;
            procedure Work;
            var
              Text: string;
            begin
              <selection>Fill(Text);</selection>
              WriteLn(Text);
            end;
            end.
            """.trimIndent(),
            "Prepare",
        )
        assertTrue(result, result.contains("procedure Prepare(var Text: string);"))
    }

    // ---------------------------------------------------------------- methods and programs

    fun testAMethodBodyBecomesAPrivateMethod() {
        assertEquals(
            """
            unit U;
            interface
            type
              TFoo = class
              private
                FCount: Integer;
                procedure Step;
              public
                procedure Bump;
              end;
            implementation
            procedure TFoo.Bump;
            begin
              Step;
            end;

            procedure TFoo.Step;
            begin
              FCount := FCount + 1;
              WriteLn(FCount);
            end;
            end.
            """.trimIndent(),
            extract(
                """
                unit U;
                interface
                type
                  TFoo = class
                  private
                    FCount: Integer;
                  public
                    procedure Bump;
                  end;
                implementation
                procedure TFoo.Bump;
                begin
                  <selection>FCount := FCount + 1;
                  WriteLn(FCount);</selection>
                end;
                end.
                """.trimIndent(),
                "Step",
            ),
        )
    }

    /** A program's variables are global: the new routine sees them, so none becomes a parameter. */
    fun testTheMainBlockOfAProgramGetsARoutineBeforeIt() {
        assertEquals(
            """
            program P;
            var
              N: Integer;

            procedure Show;
            begin
              WriteLn(N);
            end;

            begin
              N := 1;
              Show;
            end.
            """.trimIndent(),
            extract(
                """
                program P;
                var
                  N: Integer;
                begin
                  N := 1;
                  <selection>WriteLn(N);</selection>
                end.
                """.trimIndent(),
                "Show",
            ),
        )
    }

    // ---------------------------------------------------------------- expressions

    fun testAnExpressionBecomesAFunction() {
        assertEquals(
            """
            unit U;
            interface
            implementation
            function Twice(Count: Integer): Integer;
            begin
              Result := Count;
            end;

            procedure Work(Count: Integer);
            var
              Total: Integer;
            begin
              Total := Twice(Count);
            end;
            end.
            """.trimIndent(),
            extract(
                """
                unit U;
                interface
                implementation
                procedure Work(Count: Integer);
                var
                  Total: Integer;
                begin
                  Total := <selection>Count</selection>;
                end;
                end.
                """.trimIndent(),
                "Twice",
            ),
        )
    }

    // ---------------------------------------------------------------- what is refused

    private fun inWork(body: String) = """
        unit U;
        interface
        implementation
        procedure Work(N: Integer);
        var
          I: Integer;
        begin
        $body
        end;
        end.
    """.trimIndent()

    fun testAPartialStatementIsRefused() {
        val reason = refused(inWork("  WriteLn(<selection>N);\n  WriteLn(N</selection>);"))
        assertTrue(reason, reason.isNotBlank())
    }

    fun testExitIsRefused() {
        assertTrue(refused(inWork("  <selection>if N = 0 then Exit;</selection>")).contains("Exit", ignoreCase = true))
    }

    fun testABreakWhoseLoopIsOutsideTheSelectionIsRefused() {
        val reason = refused(inWork("  for I := 1 to N do\n  begin\n    <selection>if I = 3 then Break;</selection>\n  end;"))
        assertTrue(reason, reason.contains("Break", ignoreCase = true))
    }

    fun testABreakInsideItsOwnLoopIsFine() {
        val result = extract(inWork("  <selection>for I := 1 to N do\n    if I = 3 then Break;</selection>"), "Scan")
        assertTrue(result, result.contains("procedure Scan(N: Integer);"))
    }

    fun testResultInAFunctionIsRefused() {
        val reason = refused(
            "unit U;\ninterface\nimplementation\nfunction Calc(N: Integer): Integer;\nbegin\n  <selection>Result := N;</selection>\nend;\nend.",
        )
        assertTrue(reason, reason.contains("Result"))
    }

    fun testInheritedIsRefused() {
        val reason = refused(
            "unit U;\ninterface\ntype\n  TA = class procedure Go; virtual; end;\n  TB = class(TA) procedure Go; override; end;\nimplementation\nprocedure TA.Go; begin end;\nprocedure TB.Go;\nbegin\n  <selection>inherited Go;</selection>\nend;\nend.",
        )
        assertTrue(reason, reason.contains("inherited"))
    }

    fun testASelectionInsideWithIsRefused() {
        val reason = refused(
            "unit U;\ninterface\ntype\n  TP = record X: Integer; end;\nimplementation\nprocedure Work;\nvar\n  P: TP;\nbegin\n  with P do\n  begin\n    <selection>X := 1;</selection>\n  end;\nend;\nend.",
        )
        assertTrue(reason, reason.contains("with"))
    }

    fun testANestedRoutineIsRefused() {
        val reason = refused(
            "unit U;\ninterface\nimplementation\nprocedure Outer;\n  procedure Inner;\n  begin\n    <selection>WriteLn('x');</selection>\n  end;\nbegin\n  Inner;\nend;\nend.",
        )
        assertTrue(reason, reason.isNotBlank())
    }

    fun testALocalWithAnUnnameableTypeIsRefused() {
        val reason = refused(
            "unit U;\ninterface\nimplementation\nprocedure Work;\nvar\n  R: record X: Integer; end;\nbegin\n  <selection>R.X := 1;</selection>\n  WriteLn(R.X);\nend;\nend.",
        )
        assertTrue(reason, reason.contains("R"))
    }

    fun testAGotoIsRefused() {
        val reason = refused(inWork("  <selection>goto Done;</selection>\n  Done:"))
        assertTrue(reason, reason.contains("goto", ignoreCase = true))
    }

    fun testAnExpressionOfUnknownTypeIsRefused() {
        val reason = refused(inWork("  WriteLn(<selection>N + I</selection>);"))
        assertTrue(reason, reason.isNotBlank())
    }

    fun testANameAlreadyInScopeIsRefusedByThePlan() {
        val analysis = analyze(inWork("  <selection>WriteLn(N);</selection>")) as PascalExtractAnalysis.Ready
        val plan = PascalExtractRoutine.plan(analysis, "Work")
        assertTrue(plan.toString(), plan is PascalExtractPlan.Refused)
        assertTrue(plan.toString(), PascalExtractRoutine.plan(analysis, "begin") is PascalExtractPlan.Refused)
        assertTrue(plan.toString(), PascalExtractRoutine.plan(analysis, "Show") is PascalExtractPlan.Ready)
    }

    // ---------------------------------------------------------------- undo

    fun testOneUndoPutsTheFileBack() {
        val text = inWork("  <selection>WriteLn(N);</selection>")
        val after = extract(text, "Show")
        assertTrue(after.contains("Show(N);"))

        val file = myFixture.file
        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).getSelectedEditor(file.virtualFile)
        com.intellij.openapi.command.undo.UndoManager.getInstance(project).undo(editor)
        assertEquals(text.replace("<selection>", "").replace("</selection>", ""), file.fileDocument.text)
    }
}
