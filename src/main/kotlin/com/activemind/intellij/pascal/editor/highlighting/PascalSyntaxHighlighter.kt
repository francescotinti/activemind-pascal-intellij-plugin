package com.activemind.intellij.pascal.editor.highlighting

import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lexer.Lexer
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.HighlighterColors
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.psi.TokenType
import com.intellij.psi.tree.IElementType

/**
 * Maps tokens to colour keys. Colours are never hard-coded: every key inherits from
 * [DefaultLanguageHighlighterColors] so it follows the user's theme (CLAUDE.md §8.6).
 */
class PascalSyntaxHighlighter(
    private val dialect: PascalDialect = PascalDialect.FREE_PASCAL,
) : SyntaxHighlighterBase() {

    override fun getHighlightingLexer(): Lexer = PascalLexerAdapter(dialect)

    override fun getTokenHighlights(tokenType: IElementType): Array<TextAttributesKey> = when {
        PascalTokenSets.KEYWORDS.contains(tokenType) -> KEYWORD_KEYS
        PascalTokenSets.NUMBERS.contains(tokenType) -> NUMBER_KEYS
        PascalTokenSets.STRINGS.contains(tokenType) -> STRING_KEYS
        PascalTokenSets.OPERATORS.contains(tokenType) -> OPERATOR_KEYS
        PascalTokenSets.PUNCTUATION.contains(tokenType) -> PUNCTUATION_KEYS
        tokenType == PascalTypes.LINE_COMMENT -> LINE_COMMENT_KEYS
        tokenType == PascalTypes.BLOCK_COMMENT -> BLOCK_COMMENT_KEYS
        tokenType == PascalTypes.COMPILER_DIRECTIVE || tokenType == PascalTypes.EMBED_DIRECTIVE -> DIRECTIVE_KEYS
        tokenType == PascalTypes.IDENTIFIER -> IDENTIFIER_KEYS
        tokenType == TokenType.BAD_CHARACTER -> BAD_CHARACTER_KEYS
        else -> EMPTY_KEYS
    }

    companion object {
        val KEYWORD: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_KEYWORD", DefaultLanguageHighlighterColors.KEYWORD)

        /**
         * The **style** of a keyword, kept apart from its colour so the two can come from different
         * places (§8.6 forbids hard-coded colours).
         *
         * A key contributed through `additionalTextAttributes` *replaces* what it inherits rather than
         * adding to it: stating a font type alone left keywords bold and colourless. The platform merges
         * the keys a token maps to, so a second key carrying nothing but the font type adds bold on top
         * of whatever colour the current scheme gives keywords — including one the user chose.
         *
         * It has no fallback on purpose: with one, it would contribute that fallback's colour too.
         */
        val KEYWORD_STYLE: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_KEYWORD_STYLE")
        val IDENTIFIER: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_IDENTIFIER", DefaultLanguageHighlighterColors.IDENTIFIER)
        val NUMBER: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_NUMBER", DefaultLanguageHighlighterColors.NUMBER)
        val STRING: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_STRING", DefaultLanguageHighlighterColors.STRING)
        val LINE_COMMENT: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_LINE_COMMENT", DefaultLanguageHighlighterColors.LINE_COMMENT)
        val BLOCK_COMMENT: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_BLOCK_COMMENT", DefaultLanguageHighlighterColors.BLOCK_COMMENT)
        val COMPILER_DIRECTIVE: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_COMPILER_DIRECTIVE", DefaultLanguageHighlighterColors.METADATA)
        val OPERATOR: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_OPERATOR", DefaultLanguageHighlighterColors.OPERATION_SIGN)
        val PUNCTUATION: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_PUNCTUATION", DefaultLanguageHighlighterColors.SEMICOLON)
        val BAD_CHARACTER: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PASCAL_BAD_CHARACTER", HighlighterColors.BAD_CHARACTER)

        // Both keys apply to a keyword and the platform merges them. They carry disjoint attributes —
        // one a colour, the other a font type — so they cannot compete and the order is not
        // load-bearing; swapping them changes nothing, which was checked rather than assumed.
        private val KEYWORD_KEYS = arrayOf(KEYWORD, KEYWORD_STYLE)
        private val IDENTIFIER_KEYS = arrayOf(IDENTIFIER)
        private val NUMBER_KEYS = arrayOf(NUMBER)
        private val STRING_KEYS = arrayOf(STRING)
        private val LINE_COMMENT_KEYS = arrayOf(LINE_COMMENT)
        private val BLOCK_COMMENT_KEYS = arrayOf(BLOCK_COMMENT)
        private val DIRECTIVE_KEYS = arrayOf(COMPILER_DIRECTIVE)
        private val OPERATOR_KEYS = arrayOf(OPERATOR)
        private val PUNCTUATION_KEYS = arrayOf(PUNCTUATION)
        private val BAD_CHARACTER_KEYS = arrayOf(BAD_CHARACTER)
        private val EMPTY_KEYS = emptyArray<TextAttributesKey>()
    }
}
