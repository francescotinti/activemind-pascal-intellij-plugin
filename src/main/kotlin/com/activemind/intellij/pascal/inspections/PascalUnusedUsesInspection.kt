package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalUsesClause
import com.activemind.intellij.pascal.psi.PascalUsesItem
import com.activemind.intellij.pascal.resolve.PascalDeclaredNames
import com.activemind.intellij.pascal.resolve.PascalImportedSymbols
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.project.DumbService
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiTreeUtil

/**
 * A unit imported and never used (CLAUDE.md §17.1 point 8).
 *
 * "Used" is decided by **name**, not by resolution, and that is deliberate. Resolution fails for all
 * sorts of reasons that have nothing to do with the import — an unindexed dependency, a construct the
 * parser does not yet cover — and every one of those failures would turn into a suggestion to delete an
 * import the compiler needs. Matching names over-approximates use, which errs the only safe way: a unit
 * that is genuinely unused but shares a name with something else is merely not reported.
 *
 * Three whole classes of false positive are excluded outright rather than argued about:
 *
 * - **a file containing any `{$I}`** is skipped entirely, because the names that justify the import may
 *   live in the fragment rather than in the file;
 * - **a unit exporting an operator** is never reported: `A + B` names nothing, so no name match could
 *   ever prove the import is used;
 * - **a unit whose source cannot be read** — unresolved, or still indexing — is not judged at all.
 *
 * What remains, and is not solvable by any of this, is a unit imported for the side effects of its
 * `initialization` section. That is why the severity is a weak warning rather than an error, and why the
 * fix is offered rather than applied: it is the same trade-off every IDE makes for an unused import.
 */
class PascalUnusedUsesInspection : LocalInspectionTool() {

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor =
        object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) {
                val clause = element as? PascalUsesClause ?: return
                val file = clause.containingFile as? PascalFile ?: return
                if (!PascalUnusedUses.canJudge(file)) return

                PsiTreeUtil.findChildrenOfType(clause, PascalUsesItem::class.java)
                    .filter { PascalUnusedUses.isUnused(it) }
                    .forEach { item ->
                        holder.registerProblem(
                            item,
                            PascalBundle.message("inspection.unusedUses.message", PascalUnusedUses.unitNameOf(item)),
                            ProblemHighlightType.LIKE_UNUSED_SYMBOL,
                            PascalRemoveUsesItemFix(),
                        )
                    }
            }
        }
}

/** The decision itself, shared with Optimize Imports so the two can never disagree. */
object PascalUnusedUses {

    /** Whether the question can be answered for this file at all. */
    fun canJudge(file: PsiFile): Boolean =
        !DumbService.isDumb(file.project) && !hasIncludes(file)

    /**
     * Whether nothing in the file names anything the imported unit exports.
     *
     * Returns false — "assume used" — for every case it cannot decide, which is what keeps a quick fix
     * from deleting an import on the strength of a failed lookup.
     */
    fun isUnused(item: PascalUsesItem): Boolean {
        val file = item.containingFile as? PascalFile ?: return false
        val unit = item.reference?.resolve() as? PascalFile ?: return false

        val declarations = PascalImportedSymbols.publicDeclarationsCached(unit)
        if (declarations.isEmpty()) return false
        if (declarations.any { it is PascalRoutineDecl && it.isOperator() }) return false

        val exported = declarations
            .flatMap(PascalDeclaredNames::of)
            .mapTo(mutableSetOf()) { it.toPascalKey() }

        return namesUsedIn(file).none { it in exported }
    }

    /**
     * Every identifier the file mentions outside its own `uses` clauses.
     *
     * The clauses are excluded because a unit's own name is not evidence that anything in it is used —
     * otherwise every import would justify itself.
     */
    private fun namesUsedIn(file: PascalFile): Set<String> =
        CachedValuesManager.getCachedValue(file) {
            val names = PsiTreeUtil.findChildrenOfType(file, PsiElement::class.java)
                .asSequence()
                .filter { it.node?.elementType == PascalTypes.IDENTIFIER }
                .filter { PsiTreeUtil.getParentOfType(it, PascalUsesClause::class.java) == null }
                .mapTo(mutableSetOf()) { it.text.toPascalKey() }
            CachedValueProvider.Result.create(names, file)
        }

    private fun hasIncludes(file: PsiFile): Boolean =
        PsiTreeUtil.findChildrenOfType(file, PsiElement::class.java).any { element ->
            element.node?.elementType == PascalTypes.COMPILER_DIRECTIVE &&
                com.activemind.intellij.pascal.index.PascalIncludeIndex.includedNameIn(element.text) != null
        }

    private fun PascalRoutineDecl.isOperator(): Boolean =
        routineHeading?.node?.findChildByType(PascalTypes.OPERATOR) != null

    /** The unit's name as written, without any `in 'path'` that follows it. */
    fun unitNameOf(item: PascalUsesItem): String = item.text.trim().substringBefore(' ').trim()
}
