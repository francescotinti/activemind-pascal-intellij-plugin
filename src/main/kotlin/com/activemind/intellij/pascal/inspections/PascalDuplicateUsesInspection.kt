package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalUsesClause
import com.activemind.intellij.pascal.psi.PascalUsesItem
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiWhiteSpace
import com.intellij.psi.util.PsiTreeUtil

/**
 * A unit listed twice in the same `uses` clause (CLAUDE.md §17.1 point 2).
 *
 * The highest-confidence check there is: it needs no resolution, only the text of the clause, so it cannot
 * produce a false positive from an incomplete symbol table. Comparison is case-insensitive because Pascal
 * is.
 *
 * Only *within* one clause. A unit appearing in both the interface and the implementation `uses` is a
 * different question — legal, occasionally deliberate — and is deliberately not flagged.
 */
class PascalDuplicateUsesInspection : LocalInspectionTool() {

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor =
        object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) {
                val clause = element as? PascalUsesClause ?: return
                val seen = mutableSetOf<String>()

                PsiTreeUtil.findChildrenOfType(clause, PascalUsesItem::class.java).forEach { item ->
                    val key = item.text.trim().substringBefore(' ').toPascalKey()
                    if (key.isEmpty()) return@forEach
                    if (!seen.add(key)) {
                        holder.registerProblem(
                            item,
                            PascalBundle.message("inspection.duplicateUses.message", item.text.trim()),
                            ProblemHighlightType.LIKE_UNUSED_SYMBOL,
                            PascalRemoveUsesItemFix(),
                        )
                    }
                }
            }
        }
}

/**
 * Deletes the item, and the separator that would otherwise be left dangling.
 *
 * Removing the item alone would leave `uses A, , B;` — syntactically broken code produced by a quick fix,
 * which is worse than the warning it resolved (§17.2: a fix must preserve semantics).
 */
class PascalRemoveUsesItemFix : LocalQuickFix {

    override fun getFamilyName(): String = PascalBundle.message("inspection.duplicateUses.fix")

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val item = descriptor.psiElement as? PascalUsesItem ?: return
        PascalUsesRemoval.removeItem(item)
    }
}

/** Removing an entry from a `uses` clause, shared by the quick fixes and by Optimize Imports. */
object PascalUsesRemoval {

    fun removeItem(item: PascalUsesItem) {
        val clause = PsiTreeUtil.getParentOfType(item, PascalUsesClause::class.java)

        // Prefer the comma BEFORE the item: removing the one after would swallow the separator that the
        // following item needs, and the last item in a list has no comma after it at all.
        val separator = previousComma(item) ?: nextComma(item)
        separator?.delete()
        item.delete()

        // A clause that has lost its last item is not an empty clause, it is `uses ;` — which does not
        // compile. The whole clause goes.
        if (clause != null && PsiTreeUtil.findChildrenOfType(clause, PascalUsesItem::class.java).isEmpty()) {
            clause.delete()
        }
    }

    private fun previousComma(item: PsiElement): PsiElement? =
        generateSequence(item.prevSibling) { it.prevSibling }
            .firstOrNull { it !is PsiWhiteSpace }
            ?.takeIf { it.text == "," }

    private fun nextComma(item: PsiElement): PsiElement? =
        generateSequence(item.nextSibling) { it.nextSibling }
            .firstOrNull { it !is PsiWhiteSpace }
            ?.takeIf { it.text == "," }
}
