package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalParameterList
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * The two halves of a routine: its declaration and its implementation (CLAUDE.md §20.6).
 *
 * A unit declares a routine in its `interface` and defines it in its `implementation`; a class declares
 * a method in its body and defines it as `TPerson.Describe`. The halves are separate declarations, not
 * references to one another, so anything that changes one must find the other — a rename that reaches
 * only the half under the caret leaves a unit that no longer compiles.
 *
 * Pairing is by name, **arity** and owning type. §20.6 forbids pairing by name alone: overloads share a
 * name, and dragging the wrong one along would be worse than dragging nothing.
 */
object PascalRoutinePairs {

    /** The other half (or halves, in pathological files) of [routine], within its own file. */
    fun counterpartsOf(routine: PascalRoutineDecl): List<PascalRoutineDecl> {
        val file = routine.containingFile ?: return emptyList()
        val signature = signatureOf(routine)

        return PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java)
            .filter { it != routine }
            .filter { signatureOf(it) == signature }
            .filter { inOppositeSection(routine, it) }
    }

    /**
     * Name, arity and owning type — everything that distinguishes one routine from another for this
     * purpose, and nothing that does not.
     */
    fun signatureOf(routine: PascalRoutineDecl): String =
        "${ownerOf(routine)?.toPascalKey().orEmpty()}#${routine.name?.toPascalKey().orEmpty()}/${arityOf(routine)}"

    /**
     * The type a routine belongs to: the qualifier of `TPerson.Describe`, or the type whose body holds
     * the declaration. Null for a plain unit-level routine.
     */
    fun ownerOf(routine: PascalRoutineDecl): String? {
        qualifierOf(routine)?.let { return it }

        val type = PsiTreeUtil.getParentOfType(routine, PascalClassType::class.java) ?: return null
        return PsiTreeUtil.getParentOfType(type, PascalTypeDecl::class.java)?.name
    }

    private fun qualifierOf(routine: PascalRoutineDecl): String? {
        val qualified = routine.node.findChildByType(PascalTypes.ROUTINE_HEADING)
            ?.findChildByType(PascalTypes.QUALIFIED_NAME)
            ?: return null
        val identifiers = qualified.getChildren(null).filter { it.elementType == PascalTypes.IDENTIFIER }
        return if (identifiers.size < 2) null else identifiers.first().text
    }

    /**
     * Declared parameter **names**, not parameter groups: `(A, B: Integer)` is arity 2.
     *
     * Counted inside the identifier lists only — counting every identifier under the parameter list also
     * counts the type names, which made every one-parameter routine match every two-parameter one.
     */
    fun arityOf(routine: PascalRoutineDecl): Int {
        val parameters = PsiTreeUtil.findChildOfType(routine, PascalParameterList::class.java) ?: return 0
        return PsiTreeUtil.findChildrenOfType(parameters, PascalParameter::class.java).sumOf { parameter ->
            parameter.node.findChildByType(PascalTypes.IDENTIFIER_LIST)
                ?.getChildren(null)
                ?.count { it.elementType == PascalTypes.IDENTIFIER }
                ?: 0
        }
    }

    /** One half must be in the interface and the other in the implementation, or they are not a pair. */
    private fun inOppositeSection(one: PascalRoutineDecl, other: PascalRoutineDecl): Boolean =
        sectionOf(one) != null && sectionOf(other) != null && sectionOf(one) != sectionOf(other)

    private fun sectionOf(routine: PascalRoutineDecl): PsiElement? =
        PsiTreeUtil.getParentOfType(routine, PascalInterfaceSection::class.java)
            ?: PsiTreeUtil.getParentOfType(routine, PascalImplementationSection::class.java)
}
