package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalArgumentList
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalInheritedExpr
import com.activemind.intellij.pascal.psi.PascalInheritedStatement
import com.activemind.intellij.pascal.psi.PascalPostfixExpr
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.impl.PascalAncestorRefMixin
import com.activemind.intellij.pascal.types.PascalHeritageResolver
import com.activemind.intellij.pascal.types.PascalMembers
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeInference
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement

/**
 * What `inherited` names: the method of the **nearest ancestor** that declares it.
 *
 * The chain starts at the owner of the enclosing method ([PascalMethodOwners]) and goes to its base
 * class — never to the owner itself, which is what makes `inherited Foo` inside `TChild.Foo` reach
 * `TBase.Foo` and not recurse. `PascalMembers.membersOf` on the base class already lists the whole
 * chain nearest-first, so the first match by name is the right one; when that ancestor overloads the
 * name, the arity of the call narrows the set the way an ordinary call does.
 *
 * A bare `inherited;` names the method the enclosing one overrides: same name, same arity.
 */
object PascalInheritedResolution {

    /** The base class of the method enclosing [element], or null outside a method or without a base. */
    fun ancestorTypeOf(element: PsiElement): PascalType.Named? {
        val method = PascalMethodOwners.enclosingMethodOf(element) ?: return null
        val owner = PascalMethodOwners.ownerTypeOf(method) ?: return null
        val classType = owner.body as? PascalClassType ?: return null
        val base = PascalHeritageResolver.heritageOf(classType).baseClass ?: return null
        val declaration = (base as? PascalAncestorRefMixin)?.resolveTypeDeclaration()
            ?: base.reference?.resolve() as? PascalTypeDecl
            ?: return null
        return PascalTypeInference.namedTypeOf(declaration) as? PascalType.Named
    }

    /**
     * The ancestor routines an `inherited` at [element] may mean, nearest ancestor first.
     *
     * [name] is the written name, or null for a bare `inherited;` — then the enclosing method's own
     * name. Narrowed by the argument count when there is an argument list and more than one candidate.
     */
    fun candidates(element: PsiElement, name: String?): List<PascalRoutineDecl> {
        val key = (name ?: PascalMethodOwners.enclosingMethodOf(element)?.name)?.toPascalKey() ?: return emptyList()
        val ancestor = ancestorTypeOf(element) ?: return emptyList()

        // Nearest first, and per arity only the nearest: `TB.Go` overriding `TA.Go` hides it, exactly as
        // the compiler sees it. Without this a three-deep chain produced two equal candidates, and a
        // poly-variant reference with two results resolves to nothing.
        val routines = PascalMembers.membersOf(ancestor, element)
            .filterIsInstance<PascalRoutineDecl>()
            .filter { it.name?.toPascalKey() == key }
            .distinctBy { parameterCountOf(it) }
        if (routines.size <= 1) return routines

        val argumentCount = argumentCountOf(element, name != null) ?: return routines
        val matching = routines.filter { PascalOverloads.acceptsArgumentCount(it, argumentCount) }
        return matching.ifEmpty { routines }
    }

    /**
     * How many arguments the `inherited` call passes.
     *
     * In the statement form the list is a child of the node; in the expression form it is the first
     * `postfixOp` of the enclosing `postfixExpr`. A bare `inherited;` passes the enclosing method's
     * parameters unchanged, so its arity is the method's own.
     */
    private fun argumentCountOf(element: PsiElement, named: Boolean): Int? {
        if (!named) {
            val method = PascalMethodOwners.enclosingMethodOf(element) ?: return null
            return parameterCountOf(method)
        }
        val list: PascalArgumentList? = when (element) {
            is PascalInheritedStatement -> element.argumentList
            is PascalInheritedExpr -> (element.parent as? PascalPostfixExpr)
                ?.takeIf { it.expr === element }
                ?.argumentListList
                ?.firstOrNull()
            else -> null
        }
        return list?.exprList?.size ?: 0
    }

    /** Declared parameter names, `(A, B: Integer)` counting two — the same count `PascalRoutinePairs.arityOf` uses. */
    private fun parameterCountOf(routine: PascalRoutineDecl): Int =
        routine.routineHeading.parameterList?.parameterList.orEmpty().sumOf { parameter ->
            parameter.identifierList.node.getChildren(null).count { it.elementType == PascalTypes.IDENTIFIER }
        }
}
