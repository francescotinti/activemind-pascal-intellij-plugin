package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.codeInspection.LocalInspectionTool
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.codeInspection.ProblemsHolder
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementVisitor

/**
 * `unit X;` whose name does not match its file name (CLAUDE.md §17.1 point 3).
 *
 * Free Pascal requires the two to agree — a mismatch is a hard compile error, not a matter of taste — so
 * the check needs no resolution and cannot be a false positive on well-formed code.
 *
 * A namespaced unit may legitimately be stored either as `models.person.pas` or as `person.pas`, so both
 * are accepted; only a genuine disagreement is reported.
 */
class PascalUnitNameMismatchInspection : LocalInspectionTool() {

    override fun buildVisitor(holder: ProblemsHolder, isOnTheFly: Boolean): PsiElementVisitor =
        object : PsiElementVisitor() {
            override fun visitElement(element: PsiElement) {
                val header = element as? PascalUnitHeader ?: return
                val declared = header.name?.trim().orEmpty()
                if (declared.isEmpty()) return

                val fileName = header.containingFile?.virtualFile?.nameWithoutExtension
                    ?: header.containingFile?.name?.substringBeforeLast('.')
                    ?: return

                val declaredKey = declared.toPascalKey()
                val fileKey = fileName.toPascalKey()
                if (declaredKey == fileKey || declaredKey.substringAfterLast('.') == fileKey) return

                holder.registerProblem(
                    header,
                    PascalBundle.message("inspection.unitNameMismatch.message", declared, fileName),
                    PascalRenameUnitToMatchFileFix(fileName),
                )
            }
        }
}

/**
 * Renames the unit declaration to match the file.
 *
 * This direction only. Renaming the *file* to match the declaration would touch every `uses` clause that
 * refers to it, which is a refactoring and needs a preview — §17.3 lists that as a separate fix. Editing
 * the declaration is local, reversible and cannot break another file.
 */
class PascalRenameUnitToMatchFileFix(private val fileName: String) : LocalQuickFix {

    override fun getFamilyName(): String = PascalBundle.message("inspection.unitNameMismatch.fix")

    override fun getName(): String =
        PascalBundle.message("inspection.unitNameMismatch.fixTo", fileName)

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val header = descriptor.psiElement as? PascalUnitHeader ?: return
        header.setName(fileName)
    }
}
