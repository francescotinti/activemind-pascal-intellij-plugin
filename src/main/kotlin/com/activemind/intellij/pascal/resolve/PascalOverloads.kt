package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalArgumentList
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Candidate collection and overload filtering (CLAUDE.md §12.6, initial phase).
 *
 * The rule that governs everything here: **never pick one arbitrarily**. Filtering narrows the set
 * where the language makes the choice obvious (arity), and otherwise the whole set is returned so
 * navigation can offer it. A single wrong target is worse than several honest ones.
 *
 * Shared by reference resolution and Parameter Info so the two cannot disagree.
 */
object PascalOverloads {

    /**
     * Declarations named [name] that the call site might target, innermost first.
     *
     * **Only routines form an overload set.** A variable, constant or type with the same name is
     * *shadowed*, not overloaded: the innermost declaration wins and the outer ones are invisible.
     * Returning them all would turn ordinary shadowing into a false ambiguity.
     */
    fun candidates(origin: PsiElement, name: String): List<PascalNamedElement> {
        val key = name.toPascalKey()
        val local = PascalScopes.visibleDeclarations(origin).filter { it.name?.toPascalKey() == key }
        // Looked UP by name, not enumerated and filtered: enumeration walks the PSI of every used
        // unit, which put a full parse back on the resolution path.
        val imported = PascalImportedSymbols.resolveAll(origin, name)
        val all = PascalForwardDeclarations.preferComplete((local + imported).distinct().toList())

        val innermost = all.firstOrNull() ?: return emptyList()
        if (innermost !is PascalRoutineDecl) return listOf(innermost) // shadowing, not overloading

        return all.filterIsInstance<PascalRoutineDecl>()
    }

    /**
     * Narrows [candidates] using the call site, when possible.
     *
     * Only routines participate in arity filtering; a non-routine of the same name (a variable, a
     * type) is left untouched, because Pascal allows a name to denote different kinds of thing.
     */
    fun filterByCallSite(candidates: List<PascalNamedElement>, reference: PsiElement): List<PascalNamedElement> {
        if (candidates.size <= 1) return candidates

        val argumentCount = argumentCountAt(reference) ?: return candidates
        val routines = candidates.filterIsInstance<PascalRoutineDecl>()
        if (routines.size != candidates.size) return candidates // mixed kinds: do not narrow

        val accepting = routines.filter { acceptsArgumentCount(it, argumentCount) }
        return accepting.ifEmpty { candidates } // no match: show everything rather than nothing
    }

    /** Number of arguments in the call the reference belongs to, or null if it is not a call. */
    private fun argumentCountAt(reference: PsiElement): Int? {
        val argumentList = callArgumentListOf(reference) ?: return null
        return argumentList.exprList.size
    }

    private fun callArgumentListOf(reference: PsiElement): PascalArgumentList? {
        // In `Foo(1, 2)` the reference is the identifier; the argument list is its next sibling
        // within the flat postfixExpr.
        val parent = reference.parent ?: return null
        PsiTreeUtil.getChildOfType(parent, PascalArgumentList::class.java)?.let { return it }
        return PsiTreeUtil.getChildOfType(parent.parent, PascalArgumentList::class.java)
    }

    /**
     * Whether [routine] can be called with [argumentCount] arguments.
     *
     * Arity counts declared IDENTIFIERS, not parameter nodes: `A, B: Integer` is two parameters in
     * one node. Parameters with a default value make the minimum smaller than the maximum.
     */
    fun acceptsArgumentCount(routine: PascalRoutineDecl, argumentCount: Int): Boolean {
        val parameters = routine.routineHeading?.parameterList?.parameterList.orEmpty()
        var maximum = 0
        var minimum = 0
        parameters.forEach { parameter ->
            val names = parameter.identifierList?.node
                ?.getChildren(null)
                ?.count { it.elementType == PascalTypes.IDENTIFIER }
                ?: 1
            maximum += names
            if (parameter.expr == null) minimum += names // no default → mandatory
        }
        return argumentCount in minimum..maximum
    }
}
