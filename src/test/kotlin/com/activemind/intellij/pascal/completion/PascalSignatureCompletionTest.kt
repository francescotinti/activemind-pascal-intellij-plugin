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

    private val thing = """
        program P;
        type
          TThing = class
            FCount: Int64;
            function Describe(Verbose: Boolean): AnsiString;
            function DescribeAll: AnsiString;
            property Count: Int64 read FCount;
          end;
        var
          T: TThing;
        begin
          T.<caret>
        end.
        """.trimIndent()

    private fun lookupFor(name: String): com.intellij.codeInsight.lookup.LookupElement {
        myFixture.configureByText("T.pas", thing)
        val elements = myFixture.completeBasic().orEmpty()
        return elements.firstOrNull { it.lookupString == name } ?: error("$name not offered: ${elements.map { it.lookupString }}")
    }

    /** The lookup carries its declaration (1.34.0): that is what the documentation card beside the popup reads. */
    fun testAMemberLookupCarriesItsDeclaration() {
        val element = lookupFor("Describe")
        assertTrue("psiElement is the method, got ${element.psiElement}", element.psiElement is com.activemind.intellij.pascal.psi.PascalRoutineDecl)
        assertEquals("Describe", (element.psiElement as com.activemind.intellij.pascal.psi.PascalRoutineDecl).name)
    }

    /** A field or property shows its declared type, not the word `field` (1.34.0). */
    fun testAFieldAndAPropertyShowTheirDeclaredType() {
        assertEquals("Int64", LookupElementPresentation().also(lookupFor("FCount")::renderElement).typeText)
        assertEquals("Int64", LookupElementPresentation().also(lookupFor("Count")::renderElement).typeText)
    }

    fun testMembersHaveIcons() {
        assertEquals(com.intellij.icons.AllIcons.Nodes.Method, LookupElementPresentation().also(lookupFor("Describe")::renderElement).icon)
        assertEquals(com.intellij.icons.AllIcons.Nodes.Field, LookupElementPresentation().also(lookupFor("FCount")::renderElement).icon)
        assertEquals(com.intellij.icons.AllIcons.Nodes.Property, LookupElementPresentation().also(lookupFor("Count")::renderElement).icon)
    }

    /** Choosing a method with parameters inserts `()` and leaves the caret inside; a parameterless one gets none. */
    fun testChoosingAMethodInsertsParenthesesOnlyWhenItTakesArguments() {
        val withArguments = lookupFor("Describe")
        myFixture.lookup.currentItem = withArguments
        myFixture.finishLookup(com.intellij.codeInsight.lookup.Lookup.NORMAL_SELECT_CHAR)
        assertTrue(myFixture.editor.document.text, myFixture.editor.document.text.contains("T.Describe()"))
        assertEquals("caret between the parentheses", myFixture.editor.document.text.indexOf("T.Describe(") + "T.Describe(".length, myFixture.editor.caretModel.offset)

        val without = lookupFor("DescribeAll")
        myFixture.lookup.currentItem = without
        myFixture.finishLookup(com.intellij.codeInsight.lookup.Lookup.NORMAL_SELECT_CHAR)
        assertTrue(myFixture.editor.document.text, myFixture.editor.document.text.contains("T.DescribeAll\n"))
    }

    /**
     * Choosing a method with parameters leaves the caret inside the parentheses, where Parameter Info is asked to
     * open (1.35.0). The request itself is a platform call with an alarm and a hint window, not observable in a
     * light test without `@TestOnly`/`@Internal` API; what is pinned is that the handler has an answer at the
     * caret the insertion left — the popup would show `Describe(Verbose: Boolean)`.
     */
    fun testParameterInfoHasAnAnswerWhereTheInsertionLeavesTheCaret() {
        val element = lookupFor("Describe")
        myFixture.lookup.currentItem = element
        myFixture.finishLookup(com.intellij.codeInsight.lookup.Lookup.NORMAL_SELECT_CHAR)
        val handler = PascalParameterInfoHandler()
        val context = com.intellij.testFramework.utils.parameterInfo.MockCreateParameterInfoContext(myFixture.editor, myFixture.file)
        assertNotNull("an argument list at the caret", handler.findElementForParameterInfo(context))
        val shown = context.itemsToShow.orEmpty().mapNotNull { (it as? com.activemind.intellij.pascal.psi.PascalRoutineDecl)?.name }
        assertEquals(listOf("Describe"), shown)
    }
}
