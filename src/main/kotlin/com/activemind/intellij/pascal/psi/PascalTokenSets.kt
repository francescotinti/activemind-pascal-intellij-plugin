package com.activemind.intellij.pascal.psi

import com.intellij.psi.tree.TokenSet

/**
 * Shared token groupings.
 *
 * Compiler directives are grouped with comments so the parser stays directive-agnostic in this
 * phase: they survive in the PSI as leaves but take no part in grammar rules
 * (docs/GRAMMAR-DESIGN.md decision 2).
 */
object PascalTokenSets {

    val COMMENTS: TokenSet = TokenSet.create(
        PascalTypes.LINE_COMMENT,
        PascalTypes.BLOCK_COMMENT,
        PascalTypes.COMPILER_DIRECTIVE,
        // A provably dead conditional branch, collapsed by PascalConditionalLexer (ADR-0002): one leaf the
        // parser steps over, with the text still in the tree.
        com.activemind.intellij.pascal.lexer.PascalInactiveCode.TOKEN,
    )

    /** `:=` and the C-style compound forms: what turns an expression statement into an assignment. */
    val ASSIGNMENT_OPERATORS: TokenSet = TokenSet.create(
        PascalTypes.ASSIGN, PascalTypes.PLUS_ASSIGN, PascalTypes.MINUS_ASSIGN, PascalTypes.STAR_ASSIGN, PascalTypes.SLASH_ASSIGN,
    )
    val STRINGS: TokenSet = TokenSet.create(
        PascalTypes.STRING_LITERAL,
        PascalTypes.CHAR_CODE_LITERAL,
    )

    val NUMBERS: TokenSet = TokenSet.create(
        PascalTypes.INTEGER_LITERAL,
        PascalTypes.REAL_LITERAL,
    )

    /** Every keyword token, used by the highlighter. */
    val KEYWORDS: TokenSet = TokenSet.create(
        PascalTypes.AND, PascalTypes.ARRAY, PascalTypes.AS, PascalTypes.ASM,
        PascalTypes.BEGIN, PascalTypes.CASE, PascalTypes.CLASS, PascalTypes.CONST,
        PascalTypes.CONSTRUCTOR, PascalTypes.CONSTREF, PascalTypes.DESTRUCTOR,
        PascalTypes.DISPINTERFACE, PascalTypes.DIV, PascalTypes.DO, PascalTypes.DOWNTO,
        PascalTypes.ELSE, PascalTypes.END, PascalTypes.EXCEPT, PascalTypes.EXPORTS,
        PascalTypes.FILE, PascalTypes.FINALIZATION, PascalTypes.FINALLY, PascalTypes.FOR,
        PascalTypes.FORWARD, PascalTypes.FUNCTION, PascalTypes.GENERIC, PascalTypes.GOTO,
        PascalTypes.IF, PascalTypes.IMPLEMENTATION, PascalTypes.IN, PascalTypes.INHERITED,
        PascalTypes.INITIALIZATION, PascalTypes.INLINE, PascalTypes.INTERFACE, PascalTypes.IS,
        PascalTypes.LABEL, PascalTypes.LIBRARY, PascalTypes.MOD, PascalTypes.NIL,
        PascalTypes.NOT, PascalTypes.OBJECT, PascalTypes.OF, PascalTypes.ON,
        PascalTypes.OPERATOR, PascalTypes.OR, PascalTypes.OUT, PascalTypes.PACKED,
        PascalTypes.PACKAGE, PascalTypes.PROCEDURE, PascalTypes.PROGRAM, PascalTypes.PROPERTY,
        PascalTypes.RAISE, PascalTypes.RECORD, PascalTypes.REPEAT, PascalTypes.RESOURCESTRING,
        PascalTypes.SET, PascalTypes.SHL, PascalTypes.SHR, PascalTypes.SPECIALIZE,
        PascalTypes.STRING, PascalTypes.THEN, PascalTypes.THREADVAR, PascalTypes.TO,
        PascalTypes.TRY, PascalTypes.TYPE, PascalTypes.UNIT, PascalTypes.UNTIL,
        PascalTypes.USES, PascalTypes.VAR, PascalTypes.WHILE, PascalTypes.WITH,
        PascalTypes.XOR,
    )

    val OPERATORS: TokenSet = TokenSet.create(
        PascalTypes.ASSIGN, PascalTypes.PLUS_ASSIGN, PascalTypes.MINUS_ASSIGN, PascalTypes.STAR_ASSIGN,
        PascalTypes.SLASH_ASSIGN, PascalTypes.PLUS, PascalTypes.MINUS, PascalTypes.STAR,
        PascalTypes.SLASH, PascalTypes.EQ, PascalTypes.NEQ, PascalTypes.LT,
        PascalTypes.GT, PascalTypes.LE, PascalTypes.GE, PascalTypes.AT,
        PascalTypes.CARET, PascalTypes.DOTDOT,
    )

    val PUNCTUATION: TokenSet = TokenSet.create(
        PascalTypes.DOT, PascalTypes.COMMA, PascalTypes.SEMI, PascalTypes.COLON,
        PascalTypes.LPAREN, PascalTypes.RPAREN, PascalTypes.LBRACKET, PascalTypes.RBRACKET,
    )
}
