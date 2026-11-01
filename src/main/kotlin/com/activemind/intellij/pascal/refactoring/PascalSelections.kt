package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalExpr
import com.activemind.intellij.pascal.psi.PascalStatement
import com.activemind.intellij.pascal.psi.PascalStatementList
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.util.PsiTreeUtil

/**
 * What an editor selection covers, exactly: an expression, or whole statements of one list — never a
 * fragment of either. Shared by Introduce Variable and Extract Routine so the two agree on what a
 * selection means.
 */
internal object PascalSelections {

    /** The expression exactly covered by [range] (or the innermost one at an empty range). */
    fun expressionIn(file: PsiFile, range: TextRange): PascalExpr? {
        val start = file.findElementAt(range.startOffset) ?: return null
        return PsiTreeUtil.getParentOfType(start, PascalExpr::class.java, false)
            ?.let { candidate ->
                generateSequence(candidate) { PsiTreeUtil.getParentOfType(it, PascalExpr::class.java) }
                    .firstOrNull { it.textRange.contains(range) }
            }
            ?.takeIf { range.isEmpty || it.textRange == range }
    }

    /**
     * The consecutive statements of one `statementList` that [range] covers whole, or null.
     *
     * Leading and trailing whitespace is forgiven, and so are the `;` separators between and after the
     * statements, which belong to the list rather than to any statement. A range that starts or ends
     * inside a statement is a fragment and yields null.
     */
    fun statementsIn(file: PsiFile, range: TextRange): List<PascalStatement>? {
        val text = file.text
        var start = range.startOffset
        var end = range.endOffset
        while (start < end && text[start].isWhitespace()) start++
        while (end > start && text[end - 1].isWhitespace()) end--
        if (start >= end) return null

        val first = file.findElementAt(start) ?: return null
        val statement = generateSequence(PsiTreeUtil.getParentOfType(first, PascalStatement::class.java, false)) {
            PsiTreeUtil.getParentOfType(it, PascalStatement::class.java, true)
        }.firstOrNull { it.parent is PascalStatementList && it.textRange.startOffset == start } ?: return null

        val list = statement.parent as PascalStatementList
        val covered = list.statementList.filter { it.textRange.startOffset >= start && it.textRange.startOffset < end }
        if (covered.isEmpty() || covered.first() !== statement) return null
        if (covered.any { it.textRange.endOffset > end }) return null

        // Whatever the range covers besides the statements must be separators or whitespace.
        val lastEnd = covered.last().textRange.endOffset
        var cursor = lastEnd
        while (cursor < end) {
            val leaf = file.findElementAt(cursor) ?: return null
            if (leaf !is PsiWhiteSpace && leaf.node.elementType != PascalTypes.SEMI) return null
            cursor = leaf.textRange.endOffset
        }
        return covered
    }

    /** The `;` right after [statement], if any — it stays with the list when the statement is replaced. */
    fun separatorAfter(statement: PsiElement): PsiElement? {
        var sibling = statement.nextSibling
        while (sibling is PsiWhiteSpace) sibling = sibling.nextSibling
        return sibling?.takeIf { it.node.elementType == PascalTypes.SEMI }
    }
}
