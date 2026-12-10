package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalAssignmentOrCall
import com.activemind.intellij.pascal.psi.PascalExpr
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalLambdaExpr
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineType
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypeRef
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.psi.PsiElement

/**
 * The type of a lambda's parameter written without one — `U := B -> B.Count` (Blaise, ADR-0005).
 *
 * It is the type the routine type on the other side gives the parameter in that position: the lambda is
 * assigned to a variable, a field, a property or a parameter, or initialises a variable, whose declared type
 * is (an alias of) `reference to function(B: TBox): …`. Anything else — a lambda passed as an argument, a
 * count that does not match — is [PascalType.Unknown]: no member is offered rather than a wrong one.
 *
 * One element may declare several names (`(N, S) -> …` is one parameter with two names) and has one type: when
 * the positions it covers do not agree, that is Unknown too.
 */
object PascalLambdaParameters {

    fun typeOf(parameter: PascalParameter): PascalType {
        val lambda = parameter.parent as? PascalLambdaExpr ?: return PascalType.Unknown
        val expected = expectedRoutineType(lambda)?.parameterList?.parameterList.orEmpty()
            .flatMap { declared -> List(namesIn(declared)) { declared.typeRef } }
        val own = lambda.parameterList
        val counts = own.map(::namesIn)
        if (expected.isEmpty() || counts.sum() != expected.size) return PascalType.Unknown

        val index = own.indexOf(parameter)
        val start = counts.take(index).sum()
        return expected.subList(start, start + counts[index])
            .map { it?.let(PascalTypeInference::typeOfTypeRef) ?: PascalType.Unknown }
            .distinct()
            .singleOrNull() ?: PascalType.Unknown
    }

    private fun namesIn(parameter: PascalParameter): Int =
        parameter.identifierList.node.getChildren(null).count { it.elementType == PascalTypes.IDENTIFIER }

    /** The routine type the lambda is being given to, read from the declaration on the other side. */
    private fun expectedRoutineType(lambda: PascalLambdaExpr): PascalRoutineType? {
        // Brackets and the other expression wrappers around the lambda: nodes with the lambda's own text.
        var value: PsiElement = lambda
        while (value.parent is PascalExpr && value.parent.textMatches(value)) value = value.parent

        val declared: PascalTypeRef? = when (val holder = value.parent) {
            is PascalVarDecl -> holder.typeRef
            is PascalAssignmentOrCall -> holder.exprList.takeIf { it.size == 2 && it[1] === value }?.let { typeRefOfTarget(it[0]) }
            else -> null
        }
        return declared?.let { routineTypeOf(it, 0) }
    }

    private fun typeRefOfTarget(target: PascalExpr): PascalTypeRef? {
        val name = generateSequence(target.lastChild) { it.lastChild }.lastOrNull()
            ?.takeIf { it.node.elementType == PascalTypes.IDENTIFIER } ?: return null
        return when (val declaration = target.containingFile.findReferenceAt(name.textOffset)?.resolve()) {
            is PascalVarDecl -> declaration.typeRef
            is PascalFieldDecl -> declaration.typeRef
            is PascalPropertyDecl -> declaration.typeRef
            is PascalParameter -> declaration.typeRef
            else -> null
        }
    }

    private fun routineTypeOf(typeRef: PascalTypeRef, depth: Int): PascalRoutineType? {
        typeRef.routineType?.let { return it }
        if (depth > MAX_ALIAS_DEPTH) return null
        val alias = typeRef.simpleType?.reference?.resolve() as? PascalTypeDecl ?: return null
        return alias.typeRef?.let { routineTypeOf(it, depth + 1) }
    }

    private const val MAX_ALIAS_DEPTH = 8
}
