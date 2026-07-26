package com.activemind.intellij.pascal.editor

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lang.ASTNode
import com.intellij.lang.folding.FoldingBuilderEx
import com.intellij.lang.folding.FoldingDescriptor
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Code folding. Nothing is collapsed by default (CLAUDE.md §10.5) — the user opens a file and
 * sees it whole.
 */
class PascalFoldingBuilder : FoldingBuilderEx(), DumbAware {

    override fun buildFoldRegions(root: PsiElement, document: Document, quick: Boolean): Array<FoldingDescriptor> {
        val descriptors = mutableListOf<FoldingDescriptor>()

        PsiTreeUtil.findChildrenOfAnyType(
            root,
            com.activemind.intellij.pascal.psi.PascalBlock::class.java,
            com.activemind.intellij.pascal.psi.PascalInterfaceSection::class.java,
            com.activemind.intellij.pascal.psi.PascalImplementationSection::class.java,
            com.activemind.intellij.pascal.psi.PascalClassType::class.java,
            com.activemind.intellij.pascal.psi.PascalRecordType::class.java,
            com.activemind.intellij.pascal.psi.PascalUsesClause::class.java,
        ).forEach { element ->
            addIfFoldable(descriptors, element.node, document)
        }

        // Multi-line comments fold as a unit; directives never do, so they stay visible.
        root.node.getChildren(null).forEach { child ->
            if (child.elementType == PascalTypes.BLOCK_COMMENT) addIfFoldable(descriptors, child, document)
        }

        return descriptors.toTypedArray()
    }

    private fun addIfFoldable(target: MutableList<FoldingDescriptor>, node: ASTNode, document: Document) {
        val range = node.textRange
        if (range.length < MIN_FOLD_LENGTH) return
        // Only fold what actually spans lines, otherwise the gutter fills with useless markers.
        if (document.getLineNumber(range.startOffset) == document.getLineNumber(range.endOffset)) return
        target += FoldingDescriptor(node, TextRange(range.startOffset, range.endOffset))
    }

    override fun getPlaceholderText(node: ASTNode): String = when (node.elementType) {
        PascalTypes.BLOCK_COMMENT -> "{...}"
        else -> "..."
    }

    override fun isCollapsedByDefault(node: ASTNode): Boolean = false

    private companion object {
        const val MIN_FOLD_LENGTH = 12
    }
}
