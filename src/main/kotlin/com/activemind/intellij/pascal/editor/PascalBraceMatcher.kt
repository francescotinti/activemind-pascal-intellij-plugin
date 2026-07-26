package com.activemind.intellij.pascal.editor

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lang.BracePair
import com.intellij.lang.PairedBraceMatcher
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IElementType

/**
 * Brace matching for Object Pascal.
 *
 * Scope note (CLAUDE.md §10.4): only pairs with an unambiguous closing token are registered.
 * `end` closes `begin`, but also `case`, `class`, `record`, `object`, `try` and `asm`; a
 * token-level matcher cannot tell those apart, and registering them all would highlight the
 * wrong opener. Those pairs need context-aware matching and are deliberately left out rather
 * than matched incorrectly.
 */
class PascalBraceMatcher : PairedBraceMatcher {

    override fun getPairs(): Array<BracePair> = PAIRS

    override fun isPairedBracesAllowedBeforeType(lbraceType: IElementType, contextType: IElementType?): Boolean = true

    override fun getCodeConstructStart(file: PsiFile?, openingBraceOffset: Int): Int = openingBraceOffset

    companion object {
        private val PAIRS = arrayOf(
            BracePair(PascalTypes.LPAREN, PascalTypes.RPAREN, false),
            BracePair(PascalTypes.LBRACKET, PascalTypes.RBRACKET, false),
            BracePair(PascalTypes.BEGIN, PascalTypes.END, true),
            BracePair(PascalTypes.REPEAT, PascalTypes.UNTIL, true),
        )
    }
}
