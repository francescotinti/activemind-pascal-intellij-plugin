package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalRoutineHeading
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.util.PsiTreeUtil

/**
 * Generates the missing body of a declared routine (CLAUDE.md §14.4 "Implement Methods", §17.3).
 *
 * The heading is **copied verbatim** from the declaration rather than reconstructed from its parts. A
 * reconstruction has to re-emit parameter modifiers, default values, calling conventions and generic
 * parameters, and any of them lost in translation produces a body whose signature silently differs from
 * the declaration — which Free Pascal rejects with an error pointing at the wrong line.
 *
 * The body is a bare `begin end`, never a guess at what the routine should do.
 */
class PascalImplementRoutineFix : LocalQuickFix {

    override fun getFamilyName(): String = PascalBundle.message("inspection.missingImplementation.fix")

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val declaration = PsiTreeUtil.getParentOfType(descriptor.psiElement, PascalRoutineDecl::class.java)
            ?: return
        val file = declaration.containingFile as? PascalFile ?: return
        val implementation = PsiTreeUtil.findChildOfType(file, PascalImplementationSection::class.java)
            ?: return
        val heading = PsiTreeUtil.findChildOfType(declaration, PascalRoutineHeading::class.java)?.text?.trim()
            ?: return

        // `file.fileDocument`, not `PsiDocumentManager.getDocument(file)`: the latter returns null for the
        // non-physical copy the platform builds to render the intention preview, so the fix used to run
        // perfectly when invoked and show nothing when previewed (§17.2 requires the preview).
        val document = file.fileDocument

        document.insertString(insertionOffset(implementation), "\n\n$heading;\nbegin\nend;\n")
        PsiDocumentManager.getInstance(project).commitDocument(document)
    }

    /**
     * Where the new routine goes: at the end of the implementation section.
     *
     * A **document** edit rather than a PSI insertion. Adding the generated `routineDecl` as a PSI child
     * produced a tree that did not match a re-parse of the same text, and the platform's stub-tree
     * consistency check rejected it — a real inconsistency, not a test artefact, since a stub tree that
     * disagrees with the file is exactly what corrupts navigation later.
     *
     * Inserting text and re-parsing sidesteps the question: the tree is whatever the parser makes of the
     * final text, which is by definition consistent. This is generation, not renaming, so the objection in
     * Appendix E to string surgery does not apply — nothing existing is being rewritten.
     */
    private fun insertionOffset(implementation: PascalImplementationSection): Int {
        val lastDeclaration = PsiTreeUtil.findChildrenOfType(implementation, PascalRoutineDecl::class.java)
            .lastOrNull()
        return lastDeclaration?.textRange?.endOffset ?: implementation.textRange.endOffset
    }
}
