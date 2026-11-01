package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.refactoring.BaseRefactoringProcessor
import com.intellij.refactoring.safeDelete.SafeDeleteHandler
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Safe Delete: a declaration goes only when nothing uses it, and both halves of a routine go together.
 *
 * Driven through `SafeDeleteHandler.invoke`, which in a test runs the platform's own processor
 * synchronously and turns an unsafe usage into `ConflictsInTestsException` — the same decision the
 * dialog would show. The "what is left" tests pin the whole file, because the shape of what remains
 * (an empty section, a stray keyword, a doubled blank line) is exactly what a delete gets wrong.
 */
class PascalSafeDeleteTest : BasePlatformTestCase() {

    // ---------------------------------------------------------------- what is deleted

    fun testALoneConstantTakesItsSectionKeywordWithIt() {
        assertEquals(
            """
            unit U;
            interface
            implementation
            end.
            """.trimIndent(),
            delete(
                """
                unit U;
                interface
                const
                  Unu<caret>sed = 1;
                implementation
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testOneOfTwoConstantsLeavesTheOther() {
        assertEquals(
            """
            unit U;
            interface
            const
              Kept = 2;
            implementation
            end.
            """.trimIndent(),
            delete(
                """
                unit U;
                interface
                const
                  Unu<caret>sed = 1;
                  Kept = 2;
                implementation
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testAnUnusedRoutineLosesBothHalves() {
        assertEquals(
            """
            unit U;
            interface
            implementation
            end.
            """.trimIndent(),
            delete(
                """
                unit U;
                interface
                function Unu<caret>sed: Integer;
                implementation
                function Unused: Integer;
                begin
                  Result := 1;
                end;
                end.
                """.trimIndent(),
            ),
        )
    }

    fun testDeletingFromTheImplementationHalfRemovesTheDeclarationToo() {
        val result = delete(
            """
            unit U;
            interface
            procedure Unused;
            procedure Kept;
            implementation
            procedure Unu<caret>sed;
            begin
            end;
            procedure Kept;
            begin
            end;
            end.
            """.trimIndent(),
        )
        assertFalse(result, result.contains("Unused"))
        // Both halves of Kept stay. Their indentation is not pinned: the platform re-indents the line
        // that follows a deleted element through the formatter, which puts a declaration two spaces in.
        assertEquals("both halves of Kept", 2, Regex("procedure Kept;").findAll(result).count())
    }

    fun testARecursiveRoutineIsNotItsOwnUsage() {
        val result = delete(
            """
            unit U;
            interface
            function Fa<caret>ct(N: Integer): Integer;
            implementation
            function Fact(N: Integer): Integer;
            begin
              if N <= 1 then Result := 1 else Result := N * Fact(N - 1);
            end;
            end.
            """.trimIndent(),
        )
        assertFalse(result, result.contains("Fact"))
    }

    fun testDeletingAClassTakesItsMethodBodies() {
        val result = delete(
            """
            unit U;
            interface
            type
              TGo<caret>ne = class
              public
                procedure Run;
              end;
              TKept = class
              public
                procedure Stay;
              end;
            implementation
            procedure TGone.Run;
            begin
            end;
            procedure TKept.Stay;
            begin
            end;
            end.
            """.trimIndent(),
        )
        assertFalse(result, result.contains("TGone"))
        assertTrue(result, result.contains("TKept = class"))
        assertTrue(result, result.contains("procedure TKept.Stay;"))
    }

    fun testAFieldOfAClass() {
        val result = delete(
            """
            unit U;
            interface
            type
              TThing = class
              private
                FGo<caret>ne: Integer;
                FKept: Integer;
              end;
            implementation
            end.
            """.trimIndent(),
        )
        assertFalse(result, result.contains("FGone"))
        assertTrue(result, result.contains("    FKept: Integer;"))
    }

    // ---------------------------------------------------------------- what stops it

    fun testAUsedRoutineReportsTheUsage() {
        val conflict = refused(
            """
            unit U;
            interface
            function Us<caret>ed: Integer;
            implementation
            function Used: Integer;
            begin
              Result := 1;
            end;
            procedure Caller;
            begin
              WriteLn(Used);
            end;
            end.
            """.trimIndent(),
        )
        assertTrue(conflict, conflict.contains("Used"))
    }

    fun testAUsageInAnotherUnitIsFoundWhateverItsCase() {
        myFixture.addFileToProject(
            "client.pas",
            """
            unit Client;
            interface
            uses U;
            implementation
            procedure P;
            begin
              WriteLn(SHAREDVALUE);
            end;
            end.
            """.trimIndent(),
        )
        val conflict = refused(
            """
            unit U;
            interface
            const
              Shared<caret>Value = 42;
            implementation
            end.
            """.trimIndent(),
        )
        assertTrue(conflict, conflict.contains("SharedValue"))
    }

    fun testAFieldReadByAPropertyIsAConflict() {
        val conflict = refused(
            """
            unit U;
            interface
            type
              TThing = class
              private
                FVa<caret>lue: Integer;
              public
                property Value: Integer read FValue write FValue;
              end;
            implementation
            end.
            """.trimIndent(),
        )
        assertTrue(conflict, conflict.contains("FValue"))
        assertTrue(conflict, conflict.contains("Value"))
    }

    /**
     * The usage that made the implicit `Self` visible as a gap: until 1.21.0 a field read only by the
     * class's own methods had no usages at all, and Safe Delete removed it without a word.
     */
    fun testAFieldUsedInAMethodBodyIsAConflict() {
        val conflict = refused(
            """
            unit U;
            interface
            type
              TThing = class
              private
                FCo<caret>unt: Integer;
              public
                procedure Bump;
              end;
            implementation
            procedure TThing.Bump;
            begin
              FCount := FCount + 1;
            end;
            end.
            """.trimIndent(),
        )
        assertTrue(conflict, conflict.contains("FCount"))
    }

    // ---------------------------------------------------------------- what is not offered

    fun testAParameterIsNotOffered() {
        myFixture.configureByText(
            "u.pas",
            "unit U;\ninterface\nprocedure P(A<caret>rg: Integer);\nimplementation\nprocedure P(Arg: Integer);\nbegin\nend;\nend.",
        )
        assertFalse(PascalRefactoringSupportProvider().isSafeDeleteAvailable(elementAtCaret()))
    }

    fun testAVariableDeclaredWithOthersIsNotOffered() {
        myFixture.configureByText(
            "u.pas",
            "unit U;\ninterface\nvar\n  A<caret>, B: Integer;\nimplementation\nend.",
        )
        assertFalse("A, B share one declaration", PascalRefactoringSupportProvider().isSafeDeleteAvailable(elementAtCaret()))

        myFixture.configureByText(
            "v.pas",
            "unit V;\ninterface\nvar\n  Alo<caret>ne: Integer;\nimplementation\nend.",
        )
        assertTrue("a single name is", PascalRefactoringSupportProvider().isSafeDeleteAvailable(elementAtCaret()))
    }

    // ---------------------------------------------------------------- helpers

    private fun elementAtCaret(): PsiElement =
        PsiTreeUtil.getParentOfType(myFixture.file.findElementAt(myFixture.caretOffset), PascalNamedElement::class.java)!!

    /** Runs the platform's Safe Delete on the element under the caret and returns the file afterwards. */
    private fun delete(text: String): String {
        myFixture.configureByText("u.pas", text)
        SafeDeleteHandler.invoke(project, arrayOf(elementAtCaret()), true)
        return myFixture.file.text
    }

    /** Runs Safe Delete expecting it to stop, and returns what it said. */
    private fun refused(text: String): String {
        myFixture.configureByText("u.pas", text)
        val before = myFixture.file.text
        val exception = org.junit.Assert.assertThrows(BaseRefactoringProcessor.ConflictsInTestsException::class.java) {
            SafeDeleteHandler.invoke(project, arrayOf(elementAtCaret()), true)
        }
        assertEquals("nothing is deleted when there is a conflict", before, myFixture.file.text)
        return exception.messages.joinToString("\n")
    }
}
