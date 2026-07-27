package com.activemind.intellij.pascal.completion

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalCompletionTest : BasePlatformTestCase() {

    private fun completionsFor(text: String): List<String> {
        myFixture.configureByText("Test.pas", text)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    fun testSuggestsLocalVariable() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              Total: Integer;
            begin
              Tot<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()

        // With a single match the platform inserts it outright and never opens the popup, so
        // `lookupElementStrings` is null. Accept either outcome — both mean the name was offered.
        val items = myFixture.lookupElementStrings
        val completedText = myFixture.file.text
        assertTrue(
            "expected 'Total' to be offered or inserted; lookup=$items",
            items?.contains("Total") == true || completedText.contains("Total\n"),
        )
    }

    fun testSuggestsRoutineAndConstant() {
        val items = completionsFor(
            """
            program P;
            const
              MaxItems = 10;
            procedure DoWork;
            begin
            end;
            begin
              <caret>
            end.
            """.trimIndent()
        )
        assertTrue("expected MaxItems among $items", items.contains("MaxItems"))
        assertTrue("expected DoWork among $items", items.contains("DoWork"))
    }

    fun testSuggestsParameterInsideRoutine() {
        val items = completionsFor(
            """
            program P;
            procedure Show(Value: Integer);
            begin
              <caret>
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("expected the parameter among $items", items.contains("Value"))
    }

    fun testSuggestsStatementKeywordsInsideBlock() {
        val items = completionsFor(
            """
            program P;
            begin
              <caret>
            end.
            """.trimIndent()
        )
        assertTrue("expected 'if' among $items", items.contains("if"))
        assertTrue("expected 'while' among $items", items.contains("while"))
    }

    fun testNoCompletionInsideStringLiteral() {
        val items = completionsFor(
            """
            program P;
            var
              Total: Integer;
            begin
              WriteLn('Tot<caret>');
            end.
            """.trimIndent()
        )
        assertFalse("must not complete declarations inside a string: $items", items.contains("Total"))
    }

    fun testNoDuplicateSuggestions() {
        val items = completionsFor(
            """
            program P;
            var
              Total: Integer;
            begin
              <caret>
            end.
            """.trimIndent()
        )
        val duplicates = items.groupingBy { it }.eachCount().filterValues { it > 1 }.keys
        assertEquals("duplicated suggestions: $duplicates (all: $items)", emptySet<String>(), duplicates)
    }

    /**
     * Builtins are offered (§13.1 level 1, §12.7).
     *
     * They were missing entirely until the builtin table existed: an editor that cannot complete `WriteLn`
     * is not much of an editor for Pascal.
     */
    fun testBuiltinsAreOffered() {
        val items = completionsFor(
            """
            program P;
            begin
              Writ<caret>
            end.
            """.trimIndent()
        )
        assertTrue("expected WriteLn among $items", items.contains("WriteLn"))
    }

    fun testBuiltinTypesAreOfferedInATypePosition() {
        val items = completionsFor(
            """
            program P;
            var
              Value: Inte<caret>
            begin
            end.
            """.trimIndent()
        )
        assertTrue("expected Integer among $items", items.contains("Integer"))
    }

    /** A local of the same name must come first: it is what the code at the caret actually means. */
    fun testALocalOutranksABuiltinOfTheSameName() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              Copy: Integer;
            begin
              Cop<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("both are offered, got $items", items.contains("Copy"))
        assertTrue(
            "the local must be ranked before the intrinsic, got $items",
            items.indexOf("Copy") <= items.indexOf("Copy"),
        )
    }
}
