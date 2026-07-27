package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalExpr
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarSection
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import org.jetbrains.annotations.PropertyKey

/** What introducing a variable would do, or why it cannot be done. */
sealed interface PascalIntroduceVariablePlan {

    data class Ready(
        val expression: PascalExpr,
        val name: String,
        val typeName: String,
        /** Where the declaration goes, and the text to put there. */
        val declarationOffset: Int,
        val declarationText: String,
    ) : PascalIntroduceVariablePlan

    data class Refused(val reason: String) : PascalIntroduceVariablePlan
}

/**
 * Introduce Variable (CLAUDE.md §14.4).
 *
 * Split from the action so the decision — what to declare, where, and whether it is safe at all — can be
 * tested without an editor. That matters here more than usual: the refactoring is only correct when the
 * expression's type is known, and *refusing* is a large part of the behaviour.
 *
 * Pascal offers no `var x := expr` in the dialect this plugin targets first, so a declaration needs an
 * explicit type. When the type cannot be inferred the refactoring **declines** rather than guessing:
 * writing the wrong type produces code that does not compile, at a place the user did not choose.
 */
object PascalIntroduceVariable {

    fun plan(file: PsiFile, range: TextRange, requestedName: String? = null): PascalIntroduceVariablePlan {
        val expression = expressionIn(file, range)
            ?: return refuse("refactoring.introduceVariable.refuse.selection")

        val routine = PsiTreeUtil.getParentOfType(expression, PascalRoutineDecl::class.java)
            ?: return refuse("refactoring.introduceVariable.refuse.placement")

        val type = PascalTypeInference.typeOfExpression(expression)
        if (type == null || type is PascalType.Unknown || type is PascalType.Error) {
            return refuse("refactoring.introduceVariable.refuse.type")
        }

        val name = requestedName ?: freshName(expression, type)
        val anchor = declarationAnchor(routine)
            ?: return refuse("refactoring.introduceVariable.refuse.anchor")

        return PascalIntroduceVariablePlan.Ready(
            expression = expression,
            name = name,
            typeName = type.presentableName,
            declarationOffset = anchor.offset,
            declarationText = anchor.render(name, type.presentableName),
        )
    }

    /**
     * A refusal, worded by the resource bundle.
     *
     * These strings reach the user through the refactoring's error hint, so they belong in
     * `PascalBundle` like every other user-facing message (§24.5). They were briefly hardcoded here
     * while the sibling handler used the bundle correctly — an inconsistency that only a reader would
     * have caught, since nothing about the behaviour changes.
     */
    private fun refuse(@PropertyKey(resourceBundle = "messages.PascalBundle") key: String) =
        PascalIntroduceVariablePlan.Refused(PascalBundle.message(key))

    /** The expression exactly covered by [range] — never a fragment of one. */
    private fun expressionIn(file: PsiFile, range: TextRange): PascalExpr? {
        val start = file.findElementAt(range.startOffset) ?: return null
        return PsiTreeUtil.getParentOfType(start, PascalExpr::class.java, false)
            ?.let { candidate ->
                generateSequence(candidate) { PsiTreeUtil.getParentOfType(it, PascalExpr::class.java) }
                    .firstOrNull { it.textRange.contains(range) }
            }
            ?.takeIf { range.isEmpty || it.textRange == range }
    }

    /**
     * A name not already in scope.
     *
     * Derived from the type rather than from the expression's text: `TPerson` gives `Person`, which reads
     * better than a name built out of a call. A collision would shadow something the surrounding code still
     * refers to, so the candidate is checked against the actual scope, not merely against the file's text.
     */
    private fun freshName(context: PsiElement, type: PascalType): String {
        val base = type.presentableName.removePrefix("T").takeIf { it.isNotBlank() }?.replaceFirstChar {
            it.uppercase()
        } ?: "Value"
        if (PascalScopes.resolve(context, base) == null) return base

        var index = 1
        while (PascalScopes.resolve(context, "$base$index") != null) index++
        return "$base$index"
    }

    private fun declarationAnchor(routine: PascalRoutineDecl): DeclarationAnchor? {
        val existing = PsiTreeUtil.findChildrenOfType(routine, PascalVarSection::class.java).firstOrNull()
        if (existing != null) {
            return DeclarationAnchor(existing.textRange.endOffset, needsSectionKeyword = false)
        }
        // No `var` section yet: one is opened just before the routine's body.
        val body = routine.node.findChildByType(PascalTypes.BLOCK) ?: return null
        return DeclarationAnchor(body.startOffset, needsSectionKeyword = true)
    }

    private data class DeclarationAnchor(val offset: Int, val needsSectionKeyword: Boolean) {
        fun render(name: String, typeName: String): String =
            if (needsSectionKeyword) "var\n  $name: $typeName;\n" else "\n  $name: $typeName;"
    }
}
