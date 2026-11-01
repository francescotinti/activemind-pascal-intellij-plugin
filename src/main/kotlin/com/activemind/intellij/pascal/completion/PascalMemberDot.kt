package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil

/**
 * Whether the `.` just typed before [offset] starts a member access (1.34.0).
 *
 * The condition the typed handler gives the auto-popup: a dot right after a receiver — an identifier, a `)`
 * (`F().`), a `]` (`Items[0].`) or a `^` (`P^.`) — and nothing else. Inside a comment or a string the leaf at
 * the caret is not a `DOT` token; in `0..3` it is the `DOTDOT` token; in `3.` or `end.` the leaf before the dot is
 * a literal or a keyword. Evaluated after the document is committed, so the PSI is current.
 */
object PascalMemberDot {

    private val RECEIVER_ENDS = setOf(PascalTypes.IDENTIFIER, PascalTypes.RPAREN, PascalTypes.RBRACKET, PascalTypes.CARET)

    fun isMemberDot(file: PsiFile, offset: Int): Boolean {
        if (offset <= 0) return false
        val dot = file.findElementAt(offset - 1) ?: return false
        if (dot.node?.elementType != PascalTypes.DOT) return false
        val receiverEnd = PsiTreeUtil.prevVisibleLeaf(dot) ?: return false
        return receiverEnd.node?.elementType in RECEIVER_ENDS
    }
}
