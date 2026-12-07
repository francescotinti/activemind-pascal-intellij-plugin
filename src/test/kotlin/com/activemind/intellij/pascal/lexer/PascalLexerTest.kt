package com.activemind.intellij.pascal.lexer

import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType
import junit.framework.TestCase

class PascalLexerTest : TestCase() {

    private fun tokenize(text: String, dialect: PascalDialect = PascalDialect.FREE_PASCAL): List<Pair<IElementType, String>> {
        val lexer = PascalLexerAdapter(dialect)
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

    private fun blaise(text: String) = tokenize(text, PascalDialect.BLAISE)

    private fun blaiseTypes(text: String) = blaise(text).map { it.first }.filter { it != TokenType.WHITE_SPACE }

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

    // --- Blaise's lexical forms (ADR-0005). Each was measured on Blaise 0.16.2. They exist only in the
    // Blaise dialect: every test below has its Free Pascal half, where the tokens are what they always were.

    /** `'''` directly followed by a line break opens a string that runs to the next `'''`, wherever it is. */
    fun testATripleQuoteAtTheEndOfALineOpensAMultiLineStringInBlaise() {
        val text = "'''\n    it's ''x'' here\n    ''' + 'in'"
        val tokens = blaise(text).filter { it.first != TokenType.WHITE_SPACE }

        assertEquals(listOf(PascalTypes.STRING_LITERAL, PascalTypes.PLUS, PascalTypes.STRING_LITERAL), tokens.map { it.first })
        assertEquals("'''\n    it's ''x'' here\n    '''", tokens[0].second)
        assertEquals(listOf(PascalTypes.STRING_LITERAL), blaiseTypes("'''\r\n  crlf\r\n  '''"))
    }

    /** For Free Pascal the same text is an unclosed string, then the next line as code — as before the rule. */
    fun testATripleQuoteAtTheEndOfALineIsAnUnclosedStringInFreePascal() {
        val tokens = tokenize("'''\n two ''';").filter { it.first != TokenType.WHITE_SPACE }

        assertEquals(listOf("'''", "two", "''';"), tokens.map { it.second })
        assertEquals(listOf(PascalTypes.STRING_LITERAL, PascalTypes.IDENTIFIER, PascalTypes.STRING_LITERAL), tokens.map { it.first })
    }

    /** What both compilers read the old way: three quotes that are NOT at the end of the line. */
    fun testThreeQuotesInsideALineAreAnEscapedQuoteInBothDialects() {
        for (dialect in PascalDialect.entries) {
            assertEquals(listOf("'''abc'''"), tokenize("'''abc'''", dialect).map { it.second })
            assertEquals(listOf("''''"), tokenize("''''", dialect).map { it.second })
            assertEquals(listOf("'abc'''"), tokenize("'abc'''", dialect).map { it.second })
            // Trailing blanks after the opener: Blaise does not open a multi-line string here (measured).
            assertEquals(PascalTypes.IDENTIFIER, tokenize("'''  \n two", dialect).last().first)
        }
    }

    fun testAnUnterminatedMultiLineStringIsOneTokenToTheEnd() {
        assertEquals(listOf("'''\n never closed;\n end."), blaise("'''\n never closed;\n end.").map { it.second })
    }

    fun testDigitsMayBeSeparatedByUnderscoresInBlaise() {
        assertEquals(listOf("1_000_000"), blaise("1_000_000").map { it.second })
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL), blaiseTypes("1_000_000"))
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL), blaiseTypes("\$FF_FF"))
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL), blaiseTypes("%1010_1010"))
        assertEquals(listOf(PascalTypes.REAL_LITERAL), blaiseTypes("1_0.5"))
        assertEquals(listOf(PascalTypes.REAL_LITERAL), blaiseTypes("1e1_0"))
        // An identifier may still start with an underscore, and a range is still a range.
        assertEquals(listOf(PascalTypes.IDENTIFIER), blaiseTypes("_000"))
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL, PascalTypes.DOTDOT, PascalTypes.INTEGER_LITERAL), blaiseTypes("1..2"))
    }

    /** For Free Pascal the number ends at the underscore and an identifier follows: fpc's own reading. */
    fun testAnUnderscoreEndsANumberInFreePascal() {
        fun split(text: String) = tokenize(text).map { it.first to it.second }

        assertEquals(listOf(PascalTypes.INTEGER_LITERAL to "1", PascalTypes.IDENTIFIER to "_000_000"), split("1_000_000"))
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL to "\$FF", PascalTypes.IDENTIFIER to "_FF"), split("\$FF_FF"))
        assertEquals(listOf(PascalTypes.INTEGER_LITERAL to "%1010", PascalTypes.IDENTIFIER to "_1010"), split("%1010_1010"))
        assertEquals(listOf(PascalTypes.REAL_LITERAL to "1.5", PascalTypes.IDENTIFIER to "_0"), split("1.5_0"))
        assertEquals(listOf(PascalTypes.REAL_LITERAL to "1e1", PascalTypes.IDENTIFIER to "_0"), split("1e1_0"))
        assertEquals(PascalTypes.INTEGER_LITERAL to "1", split("1_0.5").first())
        // And a number that has no underscore is the same token in both.
        for (text in listOf("42", "\$FE", "%101", "1.5e-3", "&17")) {
            assertEquals(text, tokenize(text), blaise(text))
        }
    }
}
