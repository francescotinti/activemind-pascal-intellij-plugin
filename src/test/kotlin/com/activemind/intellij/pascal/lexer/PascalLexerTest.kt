package com.activemind.intellij.pascal.lexer

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import junit.framework.TestCase

class PascalLexerTest : TestCase() {

    private fun tokenize(text: String): List<Pair<IElementType, String>> {
        val lexer = PascalLexerAdapter()
        lexer.start(text)
        val result = mutableListOf<Pair<IElementType, String>>()
        var guard = 0
        while (lexer.tokenType != null) {
            result += lexer.tokenType!! to lexer.tokenText
            lexer.advance()
            check(guard++ < 100_000) { "lexer made no progress — possible zero-length loop" }
        }
        return result
    }

    private fun types(text: String) = tokenize(text).map { it.first }.filter { it != TokenType.WHITE_SPACE }

    fun testKeywordsAreCaseInsensitive() {
        assertEquals(listOf(PascalTypes.BEGIN), types("begin"))
        assertEquals(listOf(PascalTypes.BEGIN), types("BEGIN"))
        assertEquals(listOf(PascalTypes.BEGIN), types("BeGiN"))
    }

    fun testIdentifierIsNotAKeyword() {
        assertEquals(listOf(PascalTypes.IDENTIFIER), types("beginning"))
    }

    fun testDirectivesAreDistinctFromComments() {
        assertEquals(listOf(PascalTypes.COMPILER_DIRECTIVE), types("{\$mode objfpc}"))
        assertEquals(listOf(PascalTypes.BLOCK_COMMENT), types("{ a normal comment }"))
        assertEquals(listOf(PascalTypes.COMPILER_DIRECTIVE), types("(*\$H+*)"))
        assertEquals(listOf(PascalTypes.BLOCK_COMMENT), types("(* old style *)"))
        assertEquals(listOf(PascalTypes.LINE_COMMENT), types("// to end of line"))
    }

    fun testUnterminatedConstructsStillProduceOneToken() {
        assertEquals(listOf(PascalTypes.BLOCK_COMMENT), types("{ never closed"))
        assertEquals(listOf(PascalTypes.COMPILER_DIRECTIVE), types("{\$ifdef X"))
        assertEquals(listOf(PascalTypes.STRING_LITERAL), types("'unterminated"))
    }

    fun testStringWithDoubledApostrophe() {
        val tokens = tokenize("'it''s'")
        assertEquals(1, tokens.size)
        assertEquals(PascalTypes.STRING_LITERAL, tokens[0].first)
        assertEquals("'it''s'", tokens[0].second)
    }

    fun testNumberLiterals() {
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL), types("42"))
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL), types("\$FF"))
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL), types("%1010"))
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL), types("&777"))
        assertEquals(listOf(PascalTypes.REAL_LITERAL), types("3.14"))
        assertEquals(listOf(PascalTypes.REAL_LITERAL), types("1.0e-5"))
        assertEquals(listOf(PascalTypes.CHAR_CODE_LITERAL), types("#13"))
    }

    fun testOffsetsAreContiguousAndMonotonic() {
        val text = "program X; begin WriteLn('hi'); end."
        val lexer = PascalLexerAdapter()
        lexer.start(text)
        var expected = 0
        while (lexer.tokenType != null) {
            assertEquals("token must start where the previous ended", expected, lexer.tokenStart)
            assertTrue("token must consume input", lexer.tokenEnd > lexer.tokenStart)
            expected = lexer.tokenEnd
            lexer.advance()
        }
        assertEquals("lexer must cover the whole input", text.length, expected)
    }

    /** Deterministic robustness sweep: no exception, no stall, full coverage (CLAUDE.md §8.7). */
    fun testDoesNotCrashOnArbitraryInput() {
        val alphabet = "abz09{}()*'\"#$%&^@.,;:=<>[]+-/\n\t "
        val random = java.util.Random(20260726L)
        repeat(300) {
            val length = random.nextInt(60)
            val input = buildString { repeat(length) { append(alphabet[random.nextInt(alphabet.length)]) } }
            val tokens = tokenize(input)
            assertEquals("must cover whole input", input.length, tokens.sumOf { it.second.length })
        }
    }
}
