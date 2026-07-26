package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.impl.PascalAncestorRefMixin
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Members of a class or record type, including inherited ones.
 *
 * Inheritance is followed through the ancestor list of the class body. Depth is bounded so a
 * cyclic hierarchy in broken code cannot hang the IDE.
 */
object PascalMembers {

    fun membersOf(type: PascalType): List<PascalNamedElement> = when (type) {
        is PascalType.Named -> type.body?.let { collectMembers(it, mutableSetOf()) } ?: emptyList()
        // `p^.Field` — dereferencing a pointer exposes the target's members.
        is PascalType.Pointer -> membersOf(type.target)
        else -> emptyList()
    }

    /**
     * Members of [type] that are legitimately visible from [accessSite].
     *
     * Inside the declaring type everything is visible; from outside only public/published members
     * are. Without this filter the IDE would happily offer — and navigate to — private fields,
     * which is worse than offering nothing because it suggests code that will not compile.
     */
    fun accessibleMembersOf(type: PascalType, accessSite: PsiElement): List<PascalNamedElement> {
        val declaringBody = (type as? PascalType.Named)?.body
        val insideDeclaringType = declaringBody != null &&
            PsiTreeUtil.isAncestor(declaringBody, accessSite, false)

        if (insideDeclaringType) return membersOf(type)

        return membersOf(type).filter { member ->
            PascalVisibility.of(member as PsiElement).isAccessibleFromOutside
        }
    }

    fun findMember(type: PascalType, name: String): PascalNamedElement? {
        val key = name.toPascalKey()
        return membersOf(type).firstOrNull { it.name?.toPascalKey() == key }
    }

    /** Like [findMember] but honouring visibility from [accessSite]. */
    fun findAccessibleMember(type: PascalType, name: String, accessSite: PsiElement): PascalNamedElement? {
        val key = name.toPascalKey()
        return accessibleMembersOf(type, accessSite).firstOrNull { it.name?.toPascalKey() == key }
    }

    private fun collectMembers(
        body: PsiElement,
        visited: MutableSet<String>,
        depth: Int = 0,
    ): List<PascalNamedElement> {
        if (depth > MAX_INHERITANCE_DEPTH) return emptyList()

        val members = mutableListOf<PascalNamedElement>()

        body.children.forEach { child ->
            when (child) {
                is PascalFieldDecl, is PascalRoutineDecl, is PascalPropertyDecl ->
                    members += child as PascalNamedElement
                else -> if (child.isTransparentMemberWrapper()) {
                    members += collectMembers(child, visited, depth)
                }
            }
        }

        members += inheritedMembers(body, visited, depth)
        return members
    }

    /**
     * Members contributed by ancestors.
     *
     * A class inherits from its BASE CLASS only. The interfaces it lists are contracts: their
     * members are not inherited, and offering them would suggest methods the class may never have
     * implemented. An interface, by contrast, does inherit from its parent interfaces.
     */
    private fun inheritedMembers(
        body: PsiElement,
        visited: MutableSet<String>,
        depth: Int,
    ): List<PascalNamedElement> {
        val classType = body as? PascalClassType ?: return emptyList()
        val heritage = PascalHeritageResolver.heritageOf(classType)

        val contributors = when (PascalHeritageResolver.kindOf(classType)) {
            PascalTypeKind.INTERFACE -> heritage.interfaces
            else -> listOfNotNull(heritage.baseClass)
        }

        val inherited = mutableListOf<PascalNamedElement>()
        contributors.forEach { ancestor ->
            val key = ancestor.text.toPascalKey()
            if (!visited.add(key)) return@forEach // already walked: cyclic or diamond

            val declaration = (ancestor as? PascalAncestorRefMixin)?.resolveTypeDeclaration()
                ?: resolveTypeByName(ancestor, ancestor.text)
                ?: return@forEach

            val parentType = PascalTypeInference.namedTypeOf(declaration)
            (parentType as? PascalType.Named)?.body?.let { parentBody ->
                inherited += collectMembers(parentBody, visited, depth + 1)
            }
        }
        return inherited
    }

    /** Fallback lookup for an ancestor name that carries no usable reference. */
    private fun resolveTypeByName(context: PsiElement, name: String): PascalTypeDecl? {
        val key = name.substringAfterLast('.').toPascalKey()
        val file = context.containingFile ?: return null
        return PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java)
            .firstOrNull { it.name?.toPascalKey() == key }
    }

    private fun PsiElement.isTransparentMemberWrapper(): Boolean {
        val type = node?.elementType ?: return false
        return type == PascalTypes.MEMBER_DECL || type == PascalTypes.VISIBILITY_SECTION
    }

    private const val MAX_INHERITANCE_DEPTH = 20
}
