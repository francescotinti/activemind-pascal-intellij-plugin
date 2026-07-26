package com.activemind.intellij.pascal.editor

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.codeInsight.highlighting.PairedBraceMatcherAdapter
import com.intellij.openapi.editor.highlighter.HighlighterIterator
import com.intellij.openapi.fileTypes.FileType
import com.intellij.psi.tree.IElementType

/**
 * Brace matching that understands which keyword an `end` actually closes.
 *
 * `PairedBraceMatcher` maps a token to exactly ONE opposite, which is why the previous version
 * could only register `begin`/`end` and `repeat`/`until`. `NontrivialBraceMatcher` — implemented by
 * the adapter this class extends — allows a one-to-many mapping, so `end` can be paired with every
 * keyword that opens a block (CLAUDE.md §10.4).
 *
 * `asm` is intentionally absent: the token is lexed but no grammar rule uses it, so `asm … end`
 * does not parse at all today (recorded in docs/GRAMMAR-COVERAGE.md). Pairing it would suggest
 * support that does not exist.
 */
class PascalContextualBraceMatcher : PairedBraceMatcherAdapter(PascalBraceMatcher(), PascalLanguage) {

    /**
     * Without this the new openers are invisible: the inherited implementation only knows the
     * pairs of the delegate matcher and returns -1 for `case`, `class`, `record`, `object` and
     * `try`, so the matching machinery skips them entirely. They must share `begin`'s group so
     * they can pair with the same `end`.
     */
    override fun getBraceTokenGroupId(type: IElementType): Int =
        if (type in END_OPENERS) super.getBraceTokenGroupId(PascalTypes.BEGIN)
        else super.getBraceTokenGroupId(type)

    override fun isLBraceToken(iterator: HighlighterIterator, chars: CharSequence, fileType: FileType): Boolean =
        iterator.tokenType in END_OPENERS || super.isLBraceToken(iterator, chars, fileType)

    override fun getOppositeBraceTokenTypes(type: IElementType): List<IElementType> = when (type) {
        PascalTypes.END -> END_OPENERS
        in END_OPENERS -> listOf(PascalTypes.END)
        PascalTypes.UNTIL -> listOf(PascalTypes.REPEAT)
        PascalTypes.REPEAT -> listOf(PascalTypes.UNTIL)
        else -> super.getOppositeBraceTokenTypes(type)
    }

    override fun isPairBraces(type1: IElementType, type2: IElementType): Boolean {
        if (type1 == PascalTypes.END && type2 in END_OPENERS) return true
        if (type2 == PascalTypes.END && type1 in END_OPENERS) return true
        return super.isPairBraces(type1, type2)
    }

    /**
     * Stops the scan at a boundary the matcher must not cross.
     *
     * Without this, searching backwards from an `end` would keep going past the enclosing
     * construct and pair with something far away in a broken file.
     */
    override fun shouldStopMatch(forward: Boolean, brace: IElementType, iterator: HighlighterIterator): Boolean {
        if (brace != PascalTypes.END) return false
        // `interface` doubles as a section keyword and a class kind; a section boundary is a hard
        // stop, so an `end` never matches across it.
        return iterator.tokenType == PascalTypes.IMPLEMENTATION
    }

    private companion object {
        /** Every keyword whose block is terminated by `end`. */
        val END_OPENERS = listOf(
            PascalTypes.BEGIN,
            PascalTypes.CASE,
            PascalTypes.CLASS,
            PascalTypes.RECORD,
            PascalTypes.OBJECT,
            PascalTypes.TRY,
        )
    }
}
