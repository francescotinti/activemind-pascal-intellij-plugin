package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.resolve.PascalDeclaredNames
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.ProblemHighlightType
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor
import com.intellij.psi.util.PsiTreeUtil

/**
 * A local variable that is never mentioned (CLAUDE.md §17.1 point 6).
 *
 * Scoped to variables declared **inside a routine**: a unit-level variable may be read from anywhere that
 * imports the unit, and deciding it is unused would need a project-wide search that §12.5 rules out of an
 * on-the-fly inspection.
 *
 * Counting is deliberately generous — every identifier in the routine with the same name counts as a use,
 * including one that is really a member of something else. That over-counts, which errs toward silence:
 * the failure mode is a missed warning rather than a wrong one (§17.2).
 *
 * The whole check is skipped in a file containing `asm`, directives or a parse error: assembly is not
 * parsed, so its identifiers are invisible, and a variable used only there would be reported wrongly.
 */
class PascalUnusedLocalInspection : LocalInspectionTool() {

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor =
        object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) {
                val routine = element as? PascalRoutineDecl ?: return
                if (!PascalInspectionGuards.canReasonAbout(routine.containingFile)) return

                val declarations = PsiTreeUtil.findChildrenOfType(routine, PascalVarDecl::class.java)
                if (declarations.isEmpty()) return

                val mentioned = PsiTreeUtil.findChildrenOfType(routine, PsiElement::class.java)
                    .filter { it.node?.elementType == PascalTypes.IDENTIFIER }
                    .filterNot { isPartOfADeclarationName(it) }
                    .map { it.text.toPascalKey() }
                    .toSet()

                declarations.forEach { declaration ->
                    val unused = PascalDeclaredNames.of(declaration)
                        .filterNot { it.toPascalKey() in mentioned }
                    if (unused.size == PascalDeclaredNames.of(declaration).size && unused.isNotEmpty()) {
                        holder.registerProblem(
                            declaration.nameIdentifier ?: declaration,
                            PascalBundle.message("inspection.unusedLocal.message", unused.joinToString(", ")),
                            ProblemHighlightType.LIKE_UNUSED_SYMBOL,
                        )
                    }
                }
            }
        }

    /**
     * Whether an identifier is part of the declaration itself rather than a use of it.
     *
     * Without this every declaration would count as its own use and nothing would ever be reported.
     */
    private fun isPartOfADeclarationName(identifier: PsiElement): Boolean {
        val parentType = identifier.parent?.node?.elementType
        return parentType == PascalTypes.IDENTIFIER_LIST &&
            PsiTreeUtil.getParentOfType(identifier, PascalVarDecl::class.java) != null
    }
}
