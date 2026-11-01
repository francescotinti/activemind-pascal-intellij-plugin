package com.activemind.intellij.pascal.refactoring

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalUsagesAndRenameTest : BasePlatformTestCase() {

    fun testFindUsagesOfLocalVariable() {
        myFixture.configureByText(
            "T.pas",
            """
            program P;
            var
              Tot<caret>al: Integer;
            begin
              Total := 1;
              WriteLn(Total);
            end.
            """.trimIndent()
        )
        val usages = myFixture.testFindUsages("T.pas")
        assertTrue("expected the two references, found ${usages.size}", usages.size >= 2)
    }

    fun testFindUsagesIsCaseInsensitive() {
        myFixture.configureByText(
            "T.pas",
            """
            program P;
            var
              Coun<caret>ter: Integer;
            begin
              COUNTER := 1;
              counter := 2;
            end.
            """.trimIndent()
        )
        val usages = myFixture.testFindUsages("T.pas")
        assertTrue("Pascal is case-insensitive, both spellings are usages: ${usages.size}", usages.size >= 2)
    }

    fun testFindUsagesIgnoresMatchesInsideStrings() {
        myFixture.configureByText(
            "T.pas",
            """
            program P;
            var
              Tot<caret>al: Integer;
            begin
              Total := 1;
              WriteLn('Total is not a usage');
            end.
            """.trimIndent()
        )
        val usages = myFixture.testFindUsages("T.pas")
        assertEquals("only the code reference counts, not the string literal", 1, usages.size)
    }

    fun testRenameLocalVariableUpdatesReferences() {
        myFixture.configureByText(
            "T.pas",
            """
            program P;
            var
              Tot<caret>al: Integer;
            begin
              Total := 1;
              WriteLn(Total);
            end.
            """.trimIndent()
        )
        myFixture.renameElementAtCaret("Amount")
        val text = myFixture.file.text
        assertFalse("old name must be gone: $text", text.contains("Total"))
        assertTrue("declaration must be renamed", text.contains("Amount: Integer"))
        assertTrue("references must be updated", text.contains("Amount := 1"))
    }

    fun testRenameDoesNotTouchStrings() {
        myFixture.configureByText(
            "T.pas",
            """
            program P;
            var
              Tot<caret>al: Integer;
            begin
              Total := 1;
              WriteLn('Total');
            end.
            """.trimIndent()
        )
        myFixture.renameElementAtCaret("Amount")
        assertTrue("the string literal must be untouched", myFixture.file.text.contains("'Total'"))
    }

    // ---------------------------------------------------------------- members from method bodies (1.21.0)

    private fun aFieldUsedByItsMethods() = """
        unit U;
        interface
        type
          TThing = class
          private
            FCo<caret>unt: Integer;
          public
            procedure Bump;
            procedure Reset;
          end;
        implementation
        procedure TThing.Bump;
        begin
          FCount := FCount + 1;
        end;
        procedure TThing.Reset;
        begin
          fcount := 0;
        end;
        end.
    """.trimIndent()

    fun testFindUsagesOfAFieldIncludesTheMethodBodies() {
        myFixture.configureByText("T.pas", aFieldUsedByItsMethods())
        val usages = myFixture.testFindUsages("T.pas")
        assertEquals("two in Bump, one in Reset: ${usages.map { it.element?.text }}", 3, usages.size)
    }

    fun testRenamingAFieldRenamesItsUsesInTheMethodBodies() {
        myFixture.configureByText("T.pas", aFieldUsedByItsMethods())
        myFixture.renameElementAtCaret("FTotal")
        val text = myFixture.file.text
        assertFalse(text, text.contains("FCount", ignoreCase = true))
        assertTrue(text, text.contains("FTotal := FTotal + 1;"))
        assertTrue(text, text.contains("FTotal := 0;"))
    }
}
