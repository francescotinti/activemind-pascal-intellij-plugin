package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.psi.PascalAssignmentOrCall
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * The type a position is expected to produce (CLAUDE.md §13.1 level 5).
 *
 * Only the shapes where the answer is unambiguous. Type-aware completion is a *ranking* input, not a
 * filter: guessing wrong must cost the user a worse ordering, never a missing candidate — which is why
 * this returns null freely rather than reaching for a plausible answer.
 *
 * Recognised today: the right-hand side of an assignment, and the initialiser of a variable declaration.
 * A parameter position needs overload resolution against a partially typed argument list, which is a
 * different problem and is deliberately not attempted here.
 */
object PascalExpectedType {

    fun at(position: PsiElement): PascalType? =
        fromAssignment(position) ?: fromVariableInitialiser(position)

    /** `Target := <caret>` — the expected type is the target's. */
    private fun fromAssignment(position: PsiElement): PascalType? {
        val assignment = PsiTreeUtil.getParentOfType(position, PascalAssignmentOrCall::class.java)
            ?: return null
        val assign = assignment.node.findChildByType(PascalTypes.ASSIGN) ?: return null
        // Only when the caret is genuinely to the RIGHT of `:=`; on the left the target is being written.
        if (position.textOffset <= assign.startOffset) return null

        val targetName = assignment.node.getChildren(null)
            .takeWhile { it != assign }
            .lastOrNull { it.elementType != com.intellij.psi.TokenType.WHITE_SPACE }
            ?.psi
            ?.let { target ->
                target.node.getChildren(null)
                    .lastOrNull { it.elementType == PascalTypes.IDENTIFIER }
                    ?.text
                    ?: target.text.takeIf { it.isNotBlank() }
            }
            ?: return null

        val declaration = PascalScopes.resolve(position, targetName.trim()) ?: return null
        return PascalTypeInference.typeOfDeclaration(declaration as PsiElement).meaningful()
    }

    /** `var X: TSomething = <caret>` — the expected type is the declared one. */
    private fun fromVariableInitialiser(position: PsiElement): PascalType? {
        val declaration = PsiTreeUtil.getParentOfType(position, PascalVarDecl::class.java) ?: return null
        val equals = declaration.node.findChildByType(PascalTypes.EQ) ?: return null
        if (position.textOffset <= equals.startOffset) return null
        return declaration.typeRef?.let(PascalTypeInference::typeOfTypeRef).meaningful()
    }

    /** Unknown and Error carry no information, and ranking by them would be ranking by noise. */
    private fun PascalType?.meaningful(): PascalType? =
        this?.takeUnless { it is PascalType.Unknown || it is PascalType.Error }
}
