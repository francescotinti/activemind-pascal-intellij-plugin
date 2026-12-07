package com.activemind.intellij.pascal.psp

import org.junit.Assert.assertEquals
import org.junit.Test

/** The page lexer on a stock JVM: every character belongs to exactly one token, block kinds are told apart. */
class PspLexerTest {

    private fun tokens(text: String, forParser: Boolean = false): List<String> {
        val lexer = PspLexer(forParser)
        lexer.start(text, 0, text.length, 0)
        val out = mutableListOf<String>()
        var end = 0
        while (lexer.tokenType != null) {
            assertEquals("gap before ${lexer.tokenType}", end, lexer.tokenStart)
            out += "${lexer.tokenType}:${text.substring(lexer.tokenStart, lexer.tokenEnd)}"
            end = lexer.tokenEnd
            lexer.advance()
        }
        assertEquals(text.length, end)
        return out
    }

    @Test
    fun theThreeKindsOfBlock() {
        assertEquals(
            listOf(
                "PSP_HTML:<p>", "PSP_EXPR_OPEN:<%=", "WHITE_SPACE: ", "Pascal:IDENTIFIER:I", "WHITE_SPACE: ", "PSP_EXPR_CLOSE:%>",
                "PSP_HTML:</p>", "PSP_DECL_OPEN:<%!", "var", "WHITE_SPACE: ", "Pascal:IDENTIFIER:X", "PSP_CLOSE:%>",
                "PSP_OPEN:<%", "PSP_CLOSE:%>",
            ),
            tokens("<p><%= I %></p><%!var X%><%%>").map { if (it.startsWith("Pascal:var:")) "var" else it },
        )
    }

    @Test
    fun forTheParserAnExpressionBlockEndsItsStatement() {
        assertEquals(listOf("PSP_EXPR_OPEN:<%=", "Pascal:IDENTIFIER:I", "Pascal:;:%>"), tokens("<%=I%>", forParser = true))
    }

    @Test
    fun anUnclosedBlockRunsToTheEnd() {
        assertEquals(listOf("PSP_HTML:a", "PSP_OPEN:<%", "WHITE_SPACE: ", "Pascal:IDENTIFIER:x"), tokens("a<% x"))
    }

    @Test
    fun restartingInsideABlockGivesTheSameTokens() {
        val text = "<b><%= A + 1 %></b>"
        val lexer = PspLexer(false)
        lexer.start(text, 0, text.length, 0)
        while (lexer.tokenStart < 7) lexer.advance()
        val state = lexer.state
        val expected = tokens(text).dropWhile { !it.startsWith("Pascal:IDENTIFIER") }
        val again = PspLexer(false)
        again.start(text, 7, text.length, state)
        val out = mutableListOf<String>()
        while (again.tokenType != null) { out += "${again.tokenType}:${text.substring(again.tokenStart, again.tokenEnd)}"; again.advance() }
        assertEquals(expected, out)
    }

    /** The translator looks for `%>` in the text, not in the tokens: a string does not hide it. */
    @Test
    fun theFirstPercentGreaterEndsTheBlockEvenInsideAString() {
        assertEquals("PSP_HTML: b'; %>", tokens("<% X := 'a %> b'; %>").last())
    }

    @Test
    fun forTheParserADeclarationBlockEndsWithAStopToken() {
        assertEquals("Pascal:implementation:%>", tokens("<%!var X: T;%>", forParser = true).last())
        assertEquals("PSP_CLOSE:%>", tokens("<%!var X: T;%>").last())
    }
}
