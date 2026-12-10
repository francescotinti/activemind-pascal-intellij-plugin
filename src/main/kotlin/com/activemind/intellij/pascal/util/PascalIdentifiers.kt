package com.activemind.intellij.pascal.util

import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.toolchain.PascalCompilerDriver
import com.intellij.psi.PsiElement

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

    /**
     * [dialect] is the file's (ADR-0005): `with` is a name in Blaise and `sar` is not, and the six words
     * Blaise reserves while its lexer here keeps them identifiers ([BLAISE_RESERVED]) are refused there.
     */
    fun isValidIdentifier(name: String, dialect: PascalDialect = PascalDialect.FREE_PASCAL): Boolean {
        if (name.isEmpty()) return false
        if (dialect == PascalDialect.BLAISE && name.toPascalKey() in BLAISE_RESERVED) return false

        val lexer = PascalLexerAdapter(dialect)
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
    fun isReservedWord(name: String, dialect: PascalDialect = PascalDialect.FREE_PASCAL): Boolean {
        if (name.isEmpty()) return false
        if (dialect == PascalDialect.BLAISE && name.toPascalKey() in BLAISE_RESERVED) return true

        val lexer = PascalLexerAdapter(dialect)
        lexer.start(name)
        return lexer.tokenType != PascalTypes.IDENTIFIER && lexer.tokenEnd == name.length
    }

    /** The dialect [element]'s file is read in: its own compiler's when it has one (a page), else the project's. */
    fun dialectOf(element: PsiElement): PascalDialect {
        val file = element.containingFile
        if ((file as? PascalFile)?.ownCompiler != null) return PascalDialect.FREE_PASCAL
        return PascalCompilerDriver.forProject(element.project).dialect
    }

    fun isValidIdentifier(name: String, context: PsiElement): Boolean = isValidIdentifier(name, dialectOf(context))

    /**
     * Reserved in Blaise, identifiers to the lexer: the statements (`Exit`, `Break`, `Continue`) and the
     * directives (`virtual`, `override`, `external`) are parsed from identifiers. Measured on 0.16.2; the
     * parser's `declaredNameCheck` holds the same six.
     */
    private val BLAISE_RESERVED = setOf("exit", "break", "continue", "virtual", "override", "external")
}
