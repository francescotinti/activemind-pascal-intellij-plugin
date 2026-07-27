package com.activemind.intellij.pascal.completion

import com.intellij.codeInsight.lookup.LookupElementPresentation
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * What a routine takes and gives back, shown in the popup (CLAUDE.md §13.2).
 *
 * The lookup used to say "routine", which answers a question nobody asks. Choosing between two routines
 * means knowing their parameters — and in Pascal, knowing whether one of them is `var` or `out`, since
 * that decides whether your own variable is written to.
 */
class PascalSignatureCompletionTest : BasePlatformTestCase() {

    private fun presentationOf(source: String, lookupString: String): LookupElementPresentation {
        myFixture.configureByText("T.pas", source)
        val elements = myFixture.completeBasic().orEmpty()
        val element = elements.firstOrNull { it.lookupString == lookupString }
        assertNotNull("$lookupString must be offered, got ${elements.map { it.lookupString }}", element)

        return LookupElementPresentation().also(element!!::renderElement)
    }

    fun testAFunctionShowsItsParametersAndReturnType() {
        val presentation = presentationOf(
            """
            program P;
            function Shorten(const Value: AnsiString; Limit: Integer): AnsiString;
            begin
            end;
            function ShortenAll: AnsiString;
            begin
            end;
            begin
              Shorte<caret>
            end.
            """.trimIndent(),
            "Shorten",
        )

        assertEquals("(const Value: AnsiString; Limit: Integer)", presentation.tailText)
        assertEquals("AnsiString", presentation.typeText)
    }

    /** `var` and `out` change what a call does to the caller's variables, so they must be visible. */
    fun testParameterModifiersAreShown() {
        val presentation = presentationOf(
            """
            program P;
            procedure Split(const Source: AnsiString; out Head: AnsiString; var Tail: AnsiString);
            begin
            end;
            procedure SplitAll;
            begin
            end;
            begin
              Spli<caret>
            end.
            """.trimIndent(),
            "Split",
        )

        assertEquals(
            "(const Source: AnsiString; out Head: AnsiString; var Tail: AnsiString)",
            presentation.tailText,
        )
    }

    /** A procedure has no result, so the type column says what it is instead. */
    fun testAProcedureShowsNoReturnType() {
        val presentation = presentationOf(
            """
            program P;
            procedure Announce(Times: Integer);
            begin
            end;
            procedure AnnounceAll;
            begin
            end;
            begin
              Announc<caret>
            end.
            """.trimIndent(),
            "Announce",
        )

        assertEquals("(Times: Integer)", presentation.tailText)
        assertEquals("routine", presentation.typeText)
    }

    fun testAParameterlessRoutineShowsEmptyParentheses() {
        val presentation = presentationOf(
            """
            program P;
            function Total: Integer;
            begin
            end;
            function TotalAll: Integer;
            begin
            end;
            begin
              Tota<caret>
            end.
            """.trimIndent(),
            "Total",
        )

        assertEquals("", presentation.tailText.orEmpty())
        assertEquals("Integer", presentation.typeText)
    }

    /** Default values are part of what the caller may omit. */
    fun testDefaultValuesAreShown() {
        val presentation = presentationOf(
            """
            program P;
            procedure Pad(Value: AnsiString; Width: Integer = 10);
            begin
            end;
            procedure PadAll;
            begin
            end;
            begin
              Pa<caret>
            end.
            """.trimIndent(),
            "Pad",
        )

        assertEquals("(Value: AnsiString; Width: Integer = 10)", presentation.tailText)
    }

    /** Members reached through a dot deserve the same treatment as free routines. */
    fun testAMethodShowsItsSignature() {
        val presentation = presentationOf(
            """
            program P;
            type
              TThing = class
                function Describe(Verbose: Boolean): AnsiString;
                function DescribeAll: AnsiString;
              end;
            var
              T: TThing;
            begin
              T.Describ<caret>
            end.
            """.trimIndent(),
            "Describe",
        )

        assertEquals("(Verbose: Boolean)", presentation.tailText)
        assertEquals("AnsiString", presentation.typeText)
    }
}
