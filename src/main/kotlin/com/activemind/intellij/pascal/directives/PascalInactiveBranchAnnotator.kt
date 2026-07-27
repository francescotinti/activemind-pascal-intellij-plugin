package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile

/**
 * Greys out the branches a conditional directive excludes (CLAUDE.md §20.4 phase 2).
 *
 * The code stays in the PSI and stays editable — §20.4 requires it. Only its appearance changes, which is
 * the whole point: the user must be able to see *and edit* the branch that this configuration does not
 * compile, and navigate inside it.
 *
 * Annotates once per file, on the file element, rather than per element: the ranges come from a single
 * left-to-right pass over the directives, and re-deriving them for every element in the file would be
 * quadratic.
 */
class PascalInactiveBranchAnnotator : Annotator {

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        val file = element as? PsiFile ?: return
        val defines = PascalDefinesSettings.getInstance(file.project).activeDefines()

        PascalConditionalBranches.inactiveRangesIn(file, defines).forEach { branch ->
            holder.newAnnotation(
                HighlightSeverity.INFORMATION,
                PascalBundle.message("directive.inactiveBranch", branch.reason),
            )
                .range(branch.range)
                .textAttributes(com.intellij.openapi.editor.colors.CodeInsightColors.NOT_USED_ELEMENT_ATTRIBUTES)
                .create()
        }
    }
}
