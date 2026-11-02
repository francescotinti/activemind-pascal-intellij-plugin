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
 * Recognised: the right-hand side of an assignment, the initialiser of a variable declaration and, since
 * 1.35.0, an argument position — `Show(<caret>)` expects the type of `Show`'s first parameter. No overload
 * resolution is attempted against the half-typed argument list: every candidate is asked for its parameter at
 * that position, and the answer counts only when they all agree.
 */
object PascalExpectedType {

    fun at(position: PsiElement): PascalType? =
        fromAssignment(position) ?: fromVariableInitialiser(position) ?: fromArgument(position)

    /**
     * `Call(<caret>)`, `Call(1, <caret>)`, `Obj.Method(<caret>)` — the type of the parameter at the caret's position
     * (1.35.0). Positions count names, not groups: `A, B: Integer` is two positions of `Integer`, as the caller
     * counts them. The candidates are the same `PascalParameterInfoHandler` shows, qualified calls included; the
     * answer counts only when every candidate agrees on the type — overloads that disagree give null, and the
     * list keeps its ordinary order.
     */
    private fun fromArgument(position: PsiElement): PascalType? {
        val argumentList = PsiTreeUtil.getParentOfType(position, com.activemind.intellij.pascal.psi.PascalArgumentList::class.java)
            ?: return null
        val index = com.intellij.lang.parameterInfo.ParameterInfoUtils.getCurrentParameterIndex(
            argumentList.node,
            position.textOffset,
            PascalTypes.COMMA,
        )
        if (index < 0) return null
        val candidates = PascalParameterInfoHandler().candidateRoutines(argumentList)
        val types = candidates.mapNotNull { routine -> parameterTypeAt(routine, index) }
        if (types.isEmpty()) return null
        return if (types.map { it.presentableName }.toSet().size == 1) types.first().meaningful() else null
    }

    private fun parameterTypeAt(routine: com.activemind.intellij.pascal.psi.PascalRoutineDecl, index: Int): PascalType? {
        var position = 0
        for (parameter in routine.routineHeading?.parameterList?.parameterList.orEmpty()) {
            val names = parameter.identifierList?.node?.getChildren(null)?.count { it.elementType == PascalTypes.IDENTIFIER } ?: 1
            if (index < position + names) return parameter.typeRef?.let(PascalTypeInference::typeOfTypeRef)
            position += names
        }
        return null
    }

    /** `Target := <caret>` — the expected type is the target's. */
    private fun fromAssignment(position: PsiElement): PascalType? {
        val assignment = PsiTreeUtil.getParentOfType(position, PascalAssignmentOrCall::class.java)
            ?: return null
        val assign = assignment.node.findChildByType(com.activemind.intellij.pascal.psi.PascalTokenSets.ASSIGNMENT_OPERATORS) ?: return null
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
