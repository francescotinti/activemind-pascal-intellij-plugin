package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager

/**
 * The inactive ranges of a file under the project's conditional configuration, cached on the file.
 *
 * Two dependencies: the file itself and the configuration's modification tracker, so that editing the
 * file or applying new defines recomputes the ranges and nothing else does. The annotator asks once per
 * highlighting pass; from 1.28.0 resolution asks once per declaration it enumerates, which is why
 * [isInactive] is a binary search over ranges that are sorted and disjoint by construction.
 *
 * An element counts as inactive only when its whole text range lies inside a dead range. One that
 * straddles an `{$ENDIF}` — a declaration half in each branch, a malformed file — is treated as active:
 * the conservative error, since showing or indexing a live declaration costs less than hiding one.
 */
object PascalInactiveRanges {

    fun of(file: PsiFile): List<PascalInactiveBranch> =
        CachedValuesManager.getCachedValue(file) {
            val settings = PascalDefinesSettings.getInstance(file.project)
            val ranges = PascalConditionalBranches.inactiveRangesIn(file.text, settings.configurationFor(file))
                .sortedBy { it.range.startOffset }
            CachedValueProvider.Result.create(ranges, file, settings.tracker)
        }

    fun isInactive(element: PsiElement): Boolean {
        val file = element.containingFile ?: return false
        val range = element.textRange ?: return false
        return covers(of(file), range)
    }

    /** Whether one of [ranges] (sorted, disjoint) contains [range] entirely. */
    fun covers(ranges: List<PascalInactiveBranch>, range: TextRange): Boolean {
        var low = 0
        var high = ranges.size - 1
        while (low <= high) {
            val middle = (low + high) ushr 1
            val candidate = ranges[middle].range
            when {
                candidate.endOffset <= range.startOffset -> low = middle + 1
                candidate.startOffset > range.startOffset -> high = middle - 1
                else -> return candidate.contains(range)
            }
        }
        return false
    }
}
