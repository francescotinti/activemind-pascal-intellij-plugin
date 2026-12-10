package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.openapi.editor.colors.CodeInsightColors
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile

/**
 * Greys out the branches a conditional directive excludes (CLAUDE.md §20.4).
 *
 * The code stays in the PSI and stays editable — §20.4 requires it. Only its appearance changes, which is
 * the whole point: the user must be able to see *and edit* the branch that this configuration does not
 * compile, and navigate inside it.
 *
 * Annotates once per file, on the file element, rather than per element: the ranges come from a single
 * left-to-right pass over the directives, and re-deriving them for every element in the file would be
 * quadratic. The ranges come from `PascalInactiveRanges`, cached on the file and on the configuration's
 * tracker, under the project's full configuration: the compiler's predefined symbols for the target, the
 * user's defines, and the strict or lenient reading the file's place dictates. The message says *why* the
 * branch is dead — which symbol, in which state — because "X is not defined" under an `{$IFNDEF X}` branch
 * was the opposite of the truth.
 */
class PascalInactiveBranchAnnotator : Annotator {

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        val file = element as? PsiFile ?: return

        PascalInactiveRanges.of(file).forEach { branch ->
            holder.newAnnotation(HighlightSeverity.INFORMATION, messageFor(branch.reason))
                .range(branch.range)
                .textAttributes(CodeInsightColors.NOT_USED_ELEMENT_ATTRIBUTES)
                .create()
        }
    }

    private fun messageFor(reason: PascalInactiveReason): String = when (reason) {
        is PascalInactiveReason.SymbolUndefined -> PascalBundle.message("directive.inactive.undefined", reason.symbol)
        is PascalInactiveReason.SymbolDefined -> PascalBundle.message("directive.inactive.defined", reason.symbol)
        is PascalInactiveReason.ConditionFalse -> PascalBundle.message("directive.inactive.false", reason.expression)
        PascalInactiveReason.EarlierBranchTaken -> PascalBundle.message("directive.inactive.taken")
        PascalInactiveReason.ElseWithoutOpener -> PascalBundle.message("directive.inactive.orphan")
    }
}
