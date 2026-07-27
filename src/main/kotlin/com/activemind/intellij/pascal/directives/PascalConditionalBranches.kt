package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil

/** A stretch of source that a conditional directive excludes, given the active defines. */
data class PascalInactiveBranch(val range: TextRange, val reason: String)

/**
 * Evaluates `{$IFDEF}` / `{$IFNDEF}` / `{$ELSE}` / `{$ENDIF}` over a file (CLAUDE.md §20.4 phase 2).
 *
 * **Nothing is removed from the PSI.** §20.4 is explicit that an inactive branch stays parsed and stays
 * editable; this only reports which ranges are inactive, so an annotator can grey them out. Removing them
 * would make the text un-editable and navigation inside them impossible, which is a worse trade than
 * showing code that will not compile in this configuration.
 *
 * `{$DEFINE}` and `{$UNDEF}` inside the file are honoured, in source order, on top of the project's
 * defines — that is what makes a unit that defines its own flags behave correctly.
 *
 * Expressions (`{$IF Defined(A) and Defined(B)}`) are **not** evaluated: that is §20.4 phase 3. An
 * unrecognised conditional leaves everything after it active, because showing code as live when it might
 * not be is the safer error — the alternative greys out code the user can actually reach.
 */
object PascalConditionalBranches {

    fun inactiveRangesIn(file: PsiFile, projectDefines: Set<String>): List<PascalInactiveBranch> {
        val directives = PsiTreeUtil.findChildrenOfType(file, PsiElement::class.java)
            .filter { it.node?.elementType == PascalTypes.COMPILER_DIRECTIVE }
            .sortedBy { it.textRange.startOffset }
        if (directives.isEmpty()) return emptyList()

        val defined = projectDefines.map { it.lowercase() }.toMutableSet()
        val inactive = mutableListOf<PascalInactiveBranch>()
        val stack = ArrayDeque<OpenConditional>()

        directives.forEach { element ->
            val directive = PascalDirective.parse(element.text) ?: return@forEach
            val symbol = directive.argument.trim().substringBefore(' ')

            when (directive.kind) {
                PascalDirectiveKind.DEFINE -> if (stack.none { it.suppressed }) defined += symbol.lowercase()
                PascalDirectiveKind.UNDEFINE -> if (stack.none { it.suppressed }) defined -= symbol.lowercase()

                PascalDirectiveKind.IF_DEFINED, PascalDirectiveKind.IF_NOT_DEFINED -> {
                    val holds = (symbol.lowercase() in defined) ==
                        (directive.kind == PascalDirectiveKind.IF_DEFINED)
                    stack.addLast(
                        OpenConditional(
                            branchStart = element.textRange.endOffset,
                            active = holds,
                            symbol = symbol,
                            // A nested conditional inside a dead branch is dead whatever it says.
                            suppressed = stack.any { it.suppressed || !it.active },
                        )
                    )
                    if (!holds) Unit
                }

                PascalDirectiveKind.ELSE_BRANCH -> {
                    val open = stack.removeLastOrNull() ?: return@forEach
                    if (!open.active && !open.suppressed) {
                        inactive += PascalInactiveBranch(
                            TextRange(open.branchStart, element.textRange.startOffset),
                            open.symbol,
                        )
                    }
                    stack.addLast(
                        open.copy(branchStart = element.textRange.endOffset, active = !open.active)
                    )
                }

                PascalDirectiveKind.END_IF -> {
                    val open = stack.removeLastOrNull() ?: return@forEach
                    if (!open.active && !open.suppressed) {
                        inactive += PascalInactiveBranch(
                            TextRange(open.branchStart, element.textRange.startOffset),
                            open.symbol,
                        )
                    }
                }

                else -> Unit
            }
        }
        return inactive.filterNot { it.range.isEmpty }
    }

    private data class OpenConditional(
        val branchStart: Int,
        val active: Boolean,
        val symbol: String,
        val suppressed: Boolean,
    )
}
