package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.refactoring.BaseRefactoringProcessor
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Change Signature: both halves of the routine, every call site, the overrides when asked.
 *
 * Driven headless through the processor itself, inside `runWithDisabledPreview` so the usage view never
 * opens; a conflict surfaces as `ConflictsInTestsException`, as it does for Safe Delete. Every result is
 * pinned on the whole file, because the shape of a parameter list — the grouping of `A, B: Integer`, the
 * modifier, the default at the end — is exactly what a signature rewrite gets wrong.
 */
class PascalChangeSignatureTest : BasePlatformTestCase() {

    private fun p(name: String, type: String, modifier: PascalParameterModifier = PascalParameterModifier.NONE, originalIndex: Int? = null, default: String? = null, callSiteValue: String? = null) =
        PascalParameterModel(name, type, modifier, default, originalIndex, callSiteValue)

    private fun routineAtCaret(): PascalRoutineDecl =
        PsiTreeUtil.getParentOfType(myFixture.file.findElementAt(myFixture.caretOffset), PascalRoutineDecl::class.java)
            ?: (myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve() as? PascalRoutineDecl)
            ?: error("no routine at the caret")

    private fun change(text: String, parameters: List<PascalParameterModel>, overrides: Boolean = true): String {
        myFixture.configureByText("u.pas", text)
        val root = PascalChangeSignature.rootOf(routineAtCaret())
        val model = PascalChangeSignature.modelOf(root).copy(parameters = parameters)
        BaseRefactoringProcessor.runWithDisabledPreview<RuntimeException> {
            PascalChangeSignatureProcessor(project, root, model, overrides).run()
        }
        return myFixture.file.text
    }

    private fun refused(text: String, parameters: List<PascalParameterModel>): String {
        myFixture.configureByText("u.pas", text)
        val before = myFixture.file.text
        val root = PascalChangeSignature.rootOf(routineAtCaret())
        val model = PascalChangeSignature.modelOf(root).copy(parameters = parameters)
        val exception = org.junit.Assert.assertThrows(BaseRefactoringProcessor.ConflictsInTestsException::class.java) {
            BaseRefactoringProcessor.runWithDisabledPreview<RuntimeException> {
                PascalChangeSignatureProcessor(project, root, model, true).run()
            }
        }
        assertEquals("nothing is written when there is a conflict", before, myFixture.file.text)
        return exception.messages.joinToString("\n")
    }

    // ---------------------------------------------------------------- the model

    fun testTheModelFlattensGroupsAndReadsModifiersAndDefaults() {
        myFixture.configureByText(
            "u.pas",
            "unit U;\ninterface\nprocedure Gr<caret>eet(const Name: string; A, B: Integer; var Count: Integer; Times: Integer = 1);\nimplementation\nend.",
        )
        val model = PascalChangeSignature.modelOf(routineAtCaret())
        assertEquals(
            listOf(
                p("Name", "string", PascalParameterModifier.CONST, 0),
                p("A", "Integer", PascalParameterModifier.NONE, 1),
                p("B", "Integer", PascalParameterModifier.NONE, 2),
                p("Count", "Integer", PascalParameterModifier.VAR, 3),
                p("Times", "Integer", PascalParameterModifier.NONE, 4, default = "1"),
            ),
            model.parameters,
        )
        assertNull(model.resultTypeText)
    }

    fun testRenderingRegroupsAdjacentParametersOfTheSameShape() {
        val rendered = PascalChangeSignature.renderParameterList(
            listOf(
                p("A", "Integer"), p("B", "Integer"),
                p("S", "string", PascalParameterModifier.CONST),
                p("C", "Integer", default = "0"),
            ),
        )
        assertEquals("(A, B: Integer; const S: string; C: Integer = 0)", rendered)
        assertEquals("", PascalChangeSignature.renderParameterList(emptyList()))
    }

    // ---------------------------------------------------------------- adding, with call sites

    fun testAddingAParameterWithACallSiteValueRewritesBothHalvesAndEveryCall() {
        assertEquals(
            """
            unit U;
            interface
            procedure Greet(const Name: string; Times: Integer);
            implementation
            procedure Greet(const Name: string; Times: Integer);
            begin
            end;
            procedure Caller;
            begin
              Greet('a', 1);
              GREET('b', 1);
            end;
            end.
            """.trimIndent(),
            change(
                """
                unit U;
                interface
                procedure Gr<caret>eet(const Name: string);
                implementation
                procedure Greet(const Name: string);
                begin
                end;
                procedure Caller;
                begin
                  Greet('a');
                  GREET('b');
                end;
                end.
                """.trimIndent(),
                listOf(
                    p("Name", "string", PascalParameterModifier.CONST, 0),
                    p("Times", "Integer", callSiteValue = "1"),
                ),
            ),
        )
    }

    fun testAddingAParameterWithAHeadingDefaultLeavesTheCallsAlone() {
        val result = change(
            """
            unit U;
            interface
            procedure Gr<caret>eet(const Name: string);
            implementation
            procedure Greet(const Name: string);
            begin
            end;
            procedure Caller;
            begin
              Greet('a');
            end;
            end.
            """.trimIndent(),
            listOf(
                p("Name", "string", PascalParameterModifier.CONST, 0),
                p("Times", "Integer", default = "1"),
            ),
        )
        assertTrue(result, result.contains("procedure Greet(const Name: string; Times: Integer = 1);\nimplementation\nprocedure Greet(const Name: string; Times: Integer = 1);"))
        assertTrue(result, result.contains("Greet('a');"))
    }

    fun testABareCallGetsAnArgumentList() {
        val result = change(
            """
            unit U;
            interface
            procedure Re<caret>set;
            implementation
            procedure Reset;
            begin
            end;
            procedure Caller;
            begin
              Reset;
            end;
            end.
            """.trimIndent(),
            listOf(p("Level", "Integer", callSiteValue = "0")),
        )
        assertTrue(result, result.contains("procedure Reset(Level: Integer);\nimplementation\nprocedure Reset(Level: Integer);"))
        assertTrue(result, result.contains("  Reset(0);"))
    }

    fun testACallInAnotherUnitIsRewritten() {
        val caller = myFixture.addFileToProject(
            "caller.pas",
            """
            unit Caller;
            interface
            uses U;
            implementation
            procedure P;
            begin
              Greet('x');
            end;
            end.
            """.trimIndent(),
        )
        change(
            """
            unit U;
            interface
            procedure Gr<caret>eet(const Name: string);
            implementation
            procedure Greet(const Name: string);
            begin
            end;
            end.
            """.trimIndent(),
            listOf(
                p("Name", "string", PascalParameterModifier.CONST, 0),
                p("Times", "Integer", callSiteValue = "1"),
            ),
        )
        assertTrue(caller.text, caller.text.contains("Greet('x', 1);"))
    }

    // ---------------------------------------------------------------- removing, reordering, renaming

    fun testRemovingTheMiddleParameterDropsItsArgument() {
        val result = change(
            """
            unit U;
            interface
            function Mi<caret>x(A: Integer; B: string; C: Boolean): Integer;
            implementation
            function Mix(A: Integer; B: string; C: Boolean): Integer;
            begin
              Result := A;
            end;
            procedure Caller;
            begin
              WriteLn(Mix(1, 'two', True));
            end;
            end.
            """.trimIndent(),
            listOf(p("A", "Integer", originalIndex = 0), p("C", "Boolean", originalIndex = 2)),
        )
        assertTrue(result, result.contains("function Mix(A: Integer; C: Boolean): Integer;\nimplementation\nfunction Mix(A: Integer; C: Boolean): Integer;"))
        assertTrue(result, result.contains("WriteLn(Mix(1, True));"))
    }

    fun testReorderingMovesTheArguments() {
        val result = change(
            """
            unit U;
            interface
            procedure Sw<caret>ap(A: Integer; B: string);
            implementation
            procedure Swap(A: Integer; B: string);
            begin
            end;
            procedure Caller;
            begin
              Swap(1, 'x');
            end;
            end.
            """.trimIndent(),
            listOf(p("B", "string", originalIndex = 1), p("A", "Integer", originalIndex = 0)),
        )
        assertTrue(result, result.contains("procedure Swap(B: string; A: Integer);\nimplementation\nprocedure Swap(B: string; A: Integer);"))
        assertTrue(result, result.contains("Swap('x', 1);"))
    }

    fun testRenamingAParameterUpdatesTheBodyButNotItsGroupMate() {
        assertEquals(
            """
            unit U;
            interface
            function Sum(Count, B: Integer): Integer;
            implementation
            function Sum(Count, B: Integer): Integer;
            var
              C: Integer;
            begin
              C := Count;
              Result := Count + B + C;
            end;
            end.
            """.trimIndent(),
            change(
                """
                unit U;
                interface
                function Su<caret>m(A, B: Integer): Integer;
                implementation
                function Sum(A, B: Integer): Integer;
                var
                  C: Integer;
                begin
                  C := A;
                  Result := A + B + C;
                end;
                end.
                """.trimIndent(),
                listOf(p("Count", "Integer", originalIndex = 0), p("B", "Integer", originalIndex = 1)),
            ),
        )
    }

    fun testChangingATypeAndAModifierTouchesOnlyTheHeadings() {
        val result = change(
            """
            unit U;
            interface
            procedure Fi<caret>ll(S: string);
            implementation
            procedure Fill(S: string);
            begin
            end;
            procedure Caller;
            begin
              Fill('x');
            end;
            end.
            """.trimIndent(),
            listOf(p("S", "AnsiString", PascalParameterModifier.CONST, originalIndex = 0)),
        )
        assertTrue(result, result.contains("procedure Fill(const S: AnsiString);\nimplementation\nprocedure Fill(const S: AnsiString);"))
        assertTrue(result, result.contains("  Fill('x');"))
    }

    // ---------------------------------------------------------------- methods and overrides

    fun testAMethodChangesBothHalvesAndTheQualifiedCalls() {
        val result = change(
            """
            unit U;
            interface
            type
              TFoo = class
              public
                procedure Ba<caret>r(X: Integer);
                procedure Other;
              end;
            implementation
            procedure TFoo.Bar(X: Integer);
            begin
            end;
            procedure TFoo.Other;
            var
              F: TFoo;
            begin
              Bar(1);
              F.Bar(2);
            end;
            end.
            """.trimIndent(),
            listOf(p("X", "Integer", originalIndex = 0), p("Y", "Integer", callSiteValue = "0")),
        )
        assertTrue(result, result.contains("procedure Bar(X, Y: Integer);"))
        assertTrue(result, result.contains("procedure TFoo.Bar(X, Y: Integer);"))
        assertTrue(result, result.contains("  Bar(1, 0);"))
        assertTrue(result, result.contains("  F.Bar(2, 0);"))
    }

    private fun aHierarchy(caretOn: String) = """
        unit U;
        interface
        type
          TBase = class
          public
            procedure Run(X: Integer); virtual;
          end;
          TChild = class(TBase)
          public
            procedure Run(X: Integer); override;
          end;
        implementation
        procedure TBase.Run(X: Integer);
        begin
        end;
        procedure TChild.Run(X: Integer);
        begin
          inherited Run(X);
        end;
        procedure Caller;
        var
          C: TChild;
        begin
          C.Run(3);
        end;
        end.
    """.trimIndent().replace(caretOn, caretOn.replace("Run", "R<caret>un"))

    fun testTheOverridesAndTheirInheritedCallsFollowTheBaseMethod() {
        val result = change(
            aHierarchy("procedure Run(X: Integer); virtual;"),
            listOf(p("X", "Integer", originalIndex = 0), p("Flag", "Boolean", callSiteValue = "False")),
        )
        assertTrue(result, result.contains("procedure Run(X: Integer; Flag: Boolean); virtual;"))
        assertTrue(result, result.contains("procedure Run(X: Integer; Flag: Boolean); override;"))
        assertTrue(result, result.contains("procedure TBase.Run(X: Integer; Flag: Boolean);"))
        assertTrue(result, result.contains("procedure TChild.Run(X: Integer; Flag: Boolean);"))
        assertTrue(result, result.contains("  inherited Run(X, False);"))
        assertTrue(result, result.contains("  C.Run(3, False);"))
    }

    fun testStartingFromTheOverrideChangesTheBaseMethod() {
        val result = change(
            aHierarchy("procedure TChild.Run(X: Integer);"),
            listOf(p("X", "Integer", originalIndex = 0), p("Flag", "Boolean", callSiteValue = "False")),
        )
        assertTrue(result, result.contains("procedure TBase.Run(X: Integer; Flag: Boolean);"))
        assertTrue(result, result.contains("procedure TChild.Run(X: Integer; Flag: Boolean);"))
    }

    fun testWithoutOverridesOnlyTheBaseChanges() {
        val result = change(
            aHierarchy("procedure Run(X: Integer); virtual;"),
            listOf(p("X", "Integer", originalIndex = 0), p("Flag", "Boolean", callSiteValue = "False")),
            overrides = false,
        )
        assertTrue(result, result.contains("procedure TBase.Run(X: Integer; Flag: Boolean);"))
        assertTrue(result, result.contains("procedure TChild.Run(X: Integer);"))
    }

    // ---------------------------------------------------------------- overloads

    fun testOnlyTheCallsOfTheTargetOverloadChange() {
        val result = change(
            """
            unit U;
            interface
            procedure Lo<caret>g(const S: string);
            procedure Log(const S: string; Level: Integer);
            implementation
            procedure Log(const S: string);
            begin
            end;
            procedure Log(const S: string; Level: Integer);
            begin
            end;
            procedure Caller;
            begin
              Log('a');
              Log('b', 2);
            end;
            end.
            """.trimIndent(),
            listOf(p("S", "string", PascalParameterModifier.CONST, 0), p("Tag", "Char", callSiteValue = "'x'")),
        )
        assertTrue(result, result.contains("procedure Log(const S: string; Tag: Char);\nprocedure Log(const S: string; Level: Integer);"))
        assertTrue(result, result.contains("  Log('a', 'x');"))
        assertTrue(result, result.contains("  Log('b', 2);"))
    }

    // ---------------------------------------------------------------- conflicts

    fun testADuplicateParameterNameIsAConflict() {
        val conflict = refused(
            "unit U;\ninterface\nprocedure P<caret>(A: Integer);\nimplementation\nprocedure P(A: Integer);\nbegin\nend;\nend.",
            listOf(p("A", "Integer", originalIndex = 0), p("a", "string", callSiteValue = "''")),
        )
        assertTrue(conflict, conflict.contains("a", ignoreCase = true))
    }

    fun testADefaultBeforeAMandatoryParameterIsAConflict() {
        val conflict = refused(
            "unit U;\ninterface\nprocedure P<caret>(A: Integer);\nimplementation\nprocedure P(A: Integer);\nbegin\nend;\nend.",
            listOf(p("B", "Integer", default = "1"), p("A", "Integer", originalIndex = 0)),
        )
        assertTrue(conflict, conflict.contains("'A'"))
    }

    fun testANewParameterWithoutAValueIsAConflictWhenCallsExist() {
        val conflict = refused(
            "unit U;\ninterface\nprocedure P<caret>;\nimplementation\nprocedure P;\nbegin\nend;\nprocedure Q;\nbegin\n  P;\nend;\nend.",
            listOf(p("X", "Integer")),
        )
        assertTrue(conflict, conflict.contains("X"))
    }

    fun testAParameterNameThatCollidesWithALocalIsAConflict() {
        val conflict = refused(
            "unit U;\ninterface\nprocedure P<caret>(A: Integer);\nimplementation\nprocedure P(A: Integer);\nvar\n  Total: Integer;\nbegin\n  Total := A;\nend;\nend.",
            listOf(p("Total", "Integer", originalIndex = 0)),
        )
        assertTrue(conflict, conflict.contains("Total"))
    }

    fun testAnOperatorIsNotAccepted() {
        myFixture.configureByText(
            "u.pas",
            "unit U;\ninterface\ntype\n  TV = record X: Integer; end;\noperator + (A, B: TV) R: TV;\nimplementation\noperator + (A, B: TV) R: TV;\nbegin\n  R.X := A.X + B.X;\nend;\nend.",
        )
        val operator = PsiTreeUtil.findChildOfType(myFixture.file, PascalRoutineDecl::class.java)!!
        assertNotNull(PascalChangeSignature.refusal(operator))
    }

    // ---------------------------------------------------------------- undo

    fun testOneUndoPutsEverythingBack() {
        val text = """
            unit U;
            interface
            procedure Gr<caret>eet(const Name: string);
            implementation
            procedure Greet(const Name: string);
            begin
            end;
            procedure Caller;
            begin
              Greet('a');
            end;
            end.
        """.trimIndent()
        val after = change(text, listOf(p("Name", "string", PascalParameterModifier.CONST, 0), p("Times", "Integer", callSiteValue = "1")))
        assertTrue(after.contains("Greet('a', 1);"))

        val file: PsiFile = myFixture.file
        val editor = com.intellij.openapi.fileEditor.FileEditorManager.getInstance(project).getSelectedEditor(file.virtualFile)
        com.intellij.openapi.command.undo.UndoManager.getInstance(project).undo(editor)
        assertEquals(text.replace("<caret>", ""), file.fileDocument.text)
    }
}
