package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.impl.PascalAncestorRefMixin
import com.activemind.intellij.pascal.types.PascalHeritageResolver
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Links a class member to the interface member it implements.
 *
 * Matching requires the same name, the same kind and the same arity — never the name alone
 * (CLAUDE.md §20.6). Arity counts declared IDENTIFIERS, because `A, B: Integer` is two parameters
 * inside a single parameter node.
 */
object PascalImplementationMapping {

    /** Interface members that [member] appears to implement. Empty when it implements none. */
    fun interfaceMembersImplementedBy(member: PascalNamedElement): List<PascalNamedElement> {
        val classType = PsiTreeUtil.getParentOfType(member as PsiElement, PascalClassType::class.java)
            ?: return emptyList()
        if (PascalHeritageResolver.kindOf(classType) == com.activemind.intellij.pascal.types.PascalTypeKind.INTERFACE) {
            return emptyList() // an interface member implements nothing
        }

        val key = member.name?.toPascalKey() ?: return emptyList()
        return PascalHeritageResolver.heritageOf(classType).interfaces
            .mapNotNull { (it as? PascalAncestorRefMixin)?.resolveTypeDeclaration() }
            .flatMap { membersOfInterface(it) }
            .filter { it.name?.toPascalKey() == key && matches(member, it) }
    }

    private fun membersOfInterface(declaration: PascalTypeDecl): List<PascalNamedElement> {
        val body = (PascalTypeInference.namedTypeOf(declaration) as? PascalType.Named)?.body
            ?: return emptyList()
        return PsiTreeUtil.findChildrenOfType(body, PascalNamedElement::class.java).toList()
    }

    /** Same kind and same arity. Anything less would couple by name alone. */
    private fun matches(implementation: PascalNamedElement, contract: PascalNamedElement): Boolean {
        if (kindOf(implementation) != kindOf(contract)) return false
        return arityOf(implementation) == arityOf(contract)
    }

    private fun kindOf(element: PascalNamedElement): String = when (element) {
        is PascalRoutineDecl -> "routine"
        is PascalPropertyDecl -> "property"
        else -> "other"
    }

    private fun arityOf(element: PascalNamedElement): Int {
        val routine = element as? PascalRoutineDecl ?: return -1
        return routine.routineHeading?.parameterList?.parameterList
            ?.sumOf { parameter ->
                // One parameter node can declare several names: `A, B: Integer` is arity 2.
                parameter.identifierList?.node
                    ?.getChildren(null)
                    ?.count { it.elementType == PascalTypes.IDENTIFIER }
                    ?: 1
            } ?: 0
    }
}
