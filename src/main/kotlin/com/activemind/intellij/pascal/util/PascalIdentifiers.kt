package com.activemind.intellij.pascal.util

import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.psi.PascalTypes

/**
 * Whether a string may be used as a Pascal identifier (CLAUDE.md §14.3).
 *
 * **The lexer decides.** Rather than keeping a second copy of the rules — a character-class check here
 * and a reserved-word list there — the candidate is lexed, and it is an identifier exactly when the lexer
 * says so and consumes all of it. That makes divergence impossible by construction: `docs/GRAMMAR-DESIGN.md`
 * decision 1 puts the keyword table in the lexer, and a rename validator that disagreed with it would
 * accept names the parser then refuses to read back.
 *
 * It also gets the awkward cases right for free: `&begin` is a legal name, because the escape exists
 * precisely to let a reserved word be used as one, while `begin` is not.
 */
object PascalIdentifiers {

    fun isValidIdentifier(name: String): Boolean {
        if (name.isEmpty()) return false

        val lexer = PascalLexerAdapter()
        lexer.start(name)
        // One token, of type IDENTIFIER, covering the whole string: anything else — a keyword, a number,
        // two tokens, a stray character — is not a name.
        return lexer.tokenType == PascalTypes.IDENTIFIER && lexer.tokenEnd == name.length
    }

    /**
     * Whether the name is refused *because* it is a reserved word.
     *
     * Used only to word the message: telling someone that `begin` "is not a valid identifier" invites
     * them to try `Begin`, which fails the same way since Pascal is case-insensitive.
     */
    fun isReservedWord(name: String): Boolean {
        if (name.isEmpty()) return false

        val lexer = PascalLexerAdapter()
        lexer.start(name)
        return lexer.tokenType != PascalTypes.IDENTIFIER && lexer.tokenEnd == name.length
    }
}
