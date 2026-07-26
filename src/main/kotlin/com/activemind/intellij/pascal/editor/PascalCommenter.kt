package com.activemind.intellij.pascal.editor

import com.intellij.lang.CodeDocumentationAwareCommenter
import com.intellij.psi.PsiComment
import com.intellij.psi.tree.IElementType
import com.activemind.intellij.pascal.psi.PascalTypes

/**
 * Comment/uncomment support.
 *
 * Block comments use `{ }`; `(* *)` is the accepted alternative but is not generated, so a
 * toggle never rewrites one style into the other. Compiler directives are a distinct token and
 * are therefore never treated as ordinary comments (CLAUDE.md §10.3).
 */
class PascalCommenter : CodeDocumentationAwareCommenter {

    override fun getLineCommentPrefix(): String = "//"

    override fun getBlockCommentPrefix(): String = "{"

    override fun getBlockCommentSuffix(): String = "}"

    override fun getCommentedBlockCommentPrefix(): String? = null

    override fun getCommentedBlockCommentSuffix(): String? = null

    override fun getLineCommentTokenType(): IElementType = PascalTypes.LINE_COMMENT

    override fun getBlockCommentTokenType(): IElementType = PascalTypes.BLOCK_COMMENT

    // Documentation comments are a later milestone; nothing is claimed here.
    override fun getDocumentationCommentTokenType(): IElementType? = null

    override fun getDocumentationCommentPrefix(): String? = null

    override fun getDocumentationCommentLinePrefix(): String? = null

    override fun getDocumentationCommentSuffix(): String? = null

    override fun isDocumentationComment(element: PsiComment?): Boolean = false
}
