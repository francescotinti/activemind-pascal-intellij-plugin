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
 * Members of a class or record type, including inherited and helper-contributed ones.
 *
 * Order is significant, because lookup takes the first match: at every level of the hierarchy the
 * helpers attached to that level come first, then the members declared there, then what it inherits.
 * That is what makes a helper hide a same-named member of the type it extends while a member of a
 * derived class still wins over a helper on its ancestor.
 *
 * Depth is bounded so a cyclic hierarchy in broken code cannot hang the IDE.
 */
object PascalMembers {

    /**
     * [context] is the site the members are being looked up from. It decides which helpers are
     * visible — a helper only applies where its declaring unit is in scope — and is therefore
     * required rather than optional: a caller without a context would silently lose helper members.
     */
    fun membersOf(type: PascalType, context: PsiElement): List<PascalNamedElement> = when (type) {
        is PascalType.Named ->
            type.body?.let { collectMembers(it, mutableSetOf(), context) }
                ?: helperMembersOf(helpersOnDeclaration(type, context))

        // A specialization shares the generic's member declarations; only their TYPES differ, and
        // that difference is applied where a member's type is computed, not here.
        is PascalType.Specialized -> membersOf(type.generic, context)

        // `p^.Field` — dereferencing a pointer exposes the target's members.
        is PascalType.Pointer -> membersOf(type.target, context)

        // A primitive has no members of its own, but `record helper for Integer` can give it some.
        is PascalType.Primitive ->
            helperMembersOf(listOfNotNull(PascalHelpers.activeHelperBodyForBuiltin(type.name, context)))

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
        val declaringBody = (type.erased() as? PascalType.Named)?.body
        val insideDeclaringType = declaringBody != null &&
            PsiTreeUtil.isAncestor(declaringBody, accessSite, false)

        if (insideDeclaringType) return membersOf(type, accessSite)

        return membersOf(type, accessSite).filter { member ->
            PascalVisibility.of(member as PsiElement).isAccessibleFromOutside
        }
    }

    fun findMember(type: PascalType, name: String, context: PsiElement): PascalNamedElement? {
        val key = name.toPascalKey()
        return membersOf(type, context).firstOrNull { it.name?.toPascalKey() == key }
    }

    /** Like [findMember] but honouring visibility from [accessSite]. */
    fun findAccessibleMember(type: PascalType, name: String, accessSite: PsiElement): PascalNamedElement? {
        val key = name.toPascalKey()
        return accessibleMembersOf(type, accessSite).firstOrNull { it.name?.toPascalKey() == key }
    }

    /** The underlying generic of a specialization, or the type itself. */
    fun PascalType.erased(): PascalType = if (this is PascalType.Specialized) generic else this

    /** Members written directly in a class/record body, ignoring inheritance and helpers. */
    fun declaredMembersOf(body: PsiElement): List<PascalNamedElement> {
        val members = mutableListOf<PascalNamedElement>()
        body.children.forEach { child ->
            when (child) {
                is PascalFieldDecl, is PascalRoutineDecl, is PascalPropertyDecl ->
                    members += child as PascalNamedElement
                else -> if (child.isTransparentMemberWrapper()) members += declaredMembersOf(child)
            }
        }
        return members
    }

    private fun collectMembers(
        body: PsiElement,
        visited: MutableSet<String>,
        context: PsiElement?,
        depth: Int = 0,
    ): List<PascalNamedElement> {
        if (depth > MAX_INHERITANCE_DEPTH) return emptyList()

        val members = mutableListOf<PascalNamedElement>()
        members += helperMembersOf(helpersOnBody(body, context))
        members += declaredMembersOf(body)
        members += inheritedMembers(body, visited, context, depth)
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
        context: PsiElement?,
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
                inherited += collectMembers(parentBody, visited, context, depth + 1)
            }
        }
        return inherited
    }

    /** Helper bodies attached to the type that owns [body]. */
    private fun helpersOnBody(body: PsiElement, context: PsiElement?): List<PsiElement> {
        if (context == null) return emptyList()
        // A helper's own body attracts no helpers; returning early also keeps the recursion below
        // from re-entering helper discovery.
        if (PascalHelpers.isHelperBody(body)) return emptyList()
        val owner = PsiTreeUtil.getParentOfType(body, PascalTypeDecl::class.java) ?: return emptyList()
        return listOfNotNull(PascalHelpers.activeHelperBodyFor(owner, context))
    }

    private fun helpersOnDeclaration(type: PascalType.Named, context: PsiElement): List<PsiElement> {
        val declaration = type.declaration as? PascalTypeDecl ?: return emptyList()
        return listOfNotNull(PascalHelpers.activeHelperBodyFor(declaration, context))
    }

    /**
     * Members of the given helper bodies.
     *
     * The context is deliberately NOT passed on when descending into a helper body, so helper
     * discovery cannot recurse into itself. The helper's own ancestors are still followed, which is
     * what makes `class helper(TBaseHelper) for TBar` contribute the base helper's members too.
     */
    private fun helperMembersOf(bodies: List<PsiElement>): List<PascalNamedElement> =
        bodies.flatMap { collectMembers(it, mutableSetOf(), null) }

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
