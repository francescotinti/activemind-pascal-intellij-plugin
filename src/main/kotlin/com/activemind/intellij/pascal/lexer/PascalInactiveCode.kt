package com.activemind.intellij.pascal.lexer

import com.activemind.intellij.pascal.psi.PascalTokenType

/**
 * The token a provably inactive conditional branch becomes for the parser (ADR-0002).
 *
 * Emitted by [PascalConditionalLexer] in place of every token between the directive that opens a dead
 * branch and the one that closes it; grouped with the comments, so the parser skips it and the PSI keeps the
 * text as one leaf. Not in the grammar: the JFlex lexer never produces it, and no rule may mention it.
 */
object PascalInactiveCode {
    val TOKEN: PascalTokenType = PascalTokenType("INACTIVE_CODE")
}
