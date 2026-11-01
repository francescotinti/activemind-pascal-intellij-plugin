package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.intellij.codeInsight.template.postfix.templates.LanguagePostfixTemplate
import com.intellij.codeInsight.template.postfix.templates.PostfixLiveTemplate
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Postfix completion: `Done.if` → `if Done then`.
 *
 * Expansion is driven the way a user drives it — the key typed, then Tab — and the result is pinned
 * byte for byte, indentation included, because the whole value of a template is that the text it
 * leaves needs no fixing.
 *
 * Whether a key is **offered** is checked through the engine's own applicability test, the same call
 * the completion popup makes. It is not checked through `completeBasic()`: the platform adds postfix
 * items to the popup only when completion opened automatically while typing, never on an explicit
 * Ctrl+Space with default settings, so an explicit completion in a test sees none and proves nothing.
 */
class PascalPostfixTemplateTest : BasePlatformTestCase() {

    // ---------------------------------------------------------------- what the expansion writes

    fun testIfWrapsTheStatementAndIndentsTheBody() {
        val result = expand(program("  Done.if<caret>"))
        assertEquals(program("  if Done then\n    "), result)
        assertEquals("caret on the body line", result.indexOf("then\n    ") + "then\n    ".length, myFixture.editor.caretModel.offset)
    }

    fun testIfBeforeAnotherStatementKeepsThatStatement() {
        val result = expand(program("  Done.if<caret>\n  WriteLn('x');"))
        assertEquals(program("  if Done then\n    \n  WriteLn('x');"), result)
    }

    fun testIfnNegatesInParentheses() {
        assertEquals(program("  if not (Done) then\n    "), expand(program("  Done.ifn<caret>")))
    }

    fun testWhile() {
        assertEquals(program("  while Done do\n    "), expand(program("  Done.while<caret>")))
    }

    fun testNilAndNotNilOnAClassInstance() {
        assertEquals(
            classProgram("  if Obj = nil then\n    "),
            expand(classProgram("  Obj.nil<caret>")),
        )
        assertEquals(
            classProgram("  if Obj <> nil then\n    "),
            expand(classProgram("  Obj.notnil<caret>")),
        )
    }

    fun testForOnAnIntegerCountsFromZero() {
        assertEquals(
            withVar("Count: Integer", "  for I := 0 to Count - 1 do\n    "),
            expand(withVar("Count: Integer", "  Count.for<caret>")),
        )
    }

    fun testForOnAnArrayRunsLowToHigh() {
        assertEquals(
            withVar("Items: array of Integer", "  for I := Low(Items) to High(Items) do\n    "),
            expand(withVar("Items: array of Integer", "  Items.for<caret>")),
        )
    }

    fun testWithOnARecord() {
        val text = """
            program P;
            type TPoint = record X, Y: Integer; end;
            var Pt: TPoint;
            begin
            %s
            end.
        """.trimIndent()
        assertEquals(text.format("  with Pt do\n    "), expand(text.format("  Pt.with<caret>")))
    }

    fun testTheWholeStatementExpressionIsWrapped() {
        assertEquals(
            withVar("A, B: Integer", "  if A + B then\n    "),
            expand(withVar("A, B: Integer", "  A + B.if<caret>")),
        )
    }

    fun testADeeperIndentationIsKept() {
        val text = "program P;\nvar Done: Boolean;\nbegin\n  if True then\n  begin\n%s\n  end;\nend."
        assertEquals(text.format("    if Done then\n      "), expand(text.format("    Done.if<caret>")))
    }

    // ---------------------------------------------------------------- what is offered, and where

    fun testIfIsOfferedInStatementPosition() {
        assertTrue(offered(program("  Done.if<caret>"), ".if"))
        assertTrue(offered(program("  Done.while<caret>"), ".while"))
    }

    fun testForIsNotOfferedOnAStringOrAnUnknown() {
        assertFalse("string", offered(withVar("S: string", "  S.for<caret>"), ".for"))
        assertFalse("unresolved, so unknown", offered(program("  Mystery.for<caret>"), ".for"))
    }

    fun testNilIsNotOfferedOnAnInteger() {
        assertFalse(offered(withVar("N: Integer", "  N.nil<caret>"), ".nil"))
        assertTrue("the type-free keys still are", offered(withVar("N: Integer", "  N.if<caret>"), ".if"))
    }

    fun testNothingIsOfferedOnTheRightOfAnAssignment() {
        assertFalse(offered(withVar("X, Done: Boolean", "  X := Done.if<caret>"), ".if"))
        assertEquals("and Tab changes nothing", withVar("X, Done: Boolean", "  X := Done.if"), expand(null))
    }

    fun testNothingIsOfferedInAUsesClauseACommentOrAString() {
        assertFalse("uses", offered("unit U;\ninterface\nuses SysUtils.if<caret>;\nimplementation\nend.", ".if"))

        assertFalse("comment", offered(program("  // Done.if<caret>"), ".if"))
        assertEquals(program("  // Done.if"), expand(null))

        assertFalse("string", offered(program("  WriteLn('Done.if<caret>');"), ".if"))
        assertEquals(program("  WriteLn('Done.if');"), expand(null))
    }

    fun testTheProviderIsRegisteredForPascal() {
        val providers = LanguagePostfixTemplate.LANG_EP.allForLanguage(PascalLanguage)
        assertEquals(1, providers.size)
        assertEquals(
            setOf(".if", ".ifn", ".nil", ".notnil", ".for", ".while", ".with"),
            providers.single().templates.map { it.key }.toSet(),
        )
    }

    // ---------------------------------------------------------------- helpers

    private fun program(body: String): String =
        "program P;\nvar Done: Boolean;\nbegin\n$body\nend."

    private fun withVar(declaration: String, body: String): String =
        "program P;\nvar $declaration;\nbegin\n$body\nend."

    private fun classProgram(body: String): String =
        "program P;\ntype TFoo = class end;\nvar Obj: TFoo;\nbegin\n$body\nend."

    /** Types the key is already there; Tab is what expands it. */
    private fun expand(text: String?): String {
        if (text != null) myFixture.configureByText("P.pas", text)
        myFixture.performEditorAction("ExpandLiveTemplateByTab")
        return myFixture.file.text
    }

    /**
     * The engine's own question: would [key], typed where the caret is in [text], expand?
     *
     * The key must really be in the text: the engine removes `key.length` characters before the caret
     * to build the file it tests, so asking about `.while` where `.if` was typed tests a different file.
     */
    private fun offered(text: String, key: String): Boolean {
        check(text.contains("$key<caret>")) { "the key must precede the caret" }
        myFixture.configureByText("O.pas", text)
        val provider = LanguagePostfixTemplate.LANG_EP.forLanguage(PascalLanguage)
        return PostfixLiveTemplate.isApplicableTemplate(provider, key, myFixture.file, myFixture.editor)
    }
}
