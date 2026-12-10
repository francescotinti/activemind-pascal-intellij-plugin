package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.resolve.PascalImplicitUnits
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.impl.PascalAncestorRefMixin
import com.activemind.intellij.pascal.stubs.PascalDeclarationStub
import com.activemind.intellij.pascal.util.toPascalKey
import com.activemind.intellij.pascal.directives.PascalInactiveRanges
import com.intellij.psi.StubBasedPsiElement
import com.activemind.intellij.pascal.resolve.hostElement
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
            membersFromStub(type, context)
                ?: (type.body ?: liveBodyOf(type))?.let { collectMembers(it, mutableSetOf(), context) }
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
        // From a debugger fragment the access site is its context in the real file (1.43.0): stopped inside
        // a method, the private fields are visible — GDB reads them regardless.
        val insideDeclaringType = declaringBody != null &&
            PsiTreeUtil.isAncestor(declaringBody, accessSite.hostElement(), false)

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

    /**
     * The body of a [PascalType.Named] that was computed from a stub, read from the declaration now that
     * the AST is there (1.38.0).
     *
     * `namedTypeOf` answers from the stub with `body = null` when the file is not loaded. The moment it is
     * — the first PSI walk, the user opening the file — `membersFromStub` stops answering (no stub on a
     * loaded element) and a `Named` held across that moment would have no members at all: the debugger's
     * expression rewriter asked twice for the same type and got five members, then none. Reading the
     * typeRef here costs no parse the stub path did not already decline to avoid.
     */
    private fun liveBodyOf(type: PascalType.Named): PsiElement? {
        val typeRef = (type.declaration as? PascalTypeDecl)?.typeRef ?: return null
        return typeRef.classType ?: typeRef.recordType
    }

    /**
     * Members read straight from the type's stub, or null when that cannot answer.
     *
     * The enabling fact is that `classType` is not stubbed, so a type's field, property and method stubs
     * are DIRECT children of its `typeDecl` stub — the whole member list is available without loading
     * the body.
     *
     * Two conditions must hold, or this returns null and the PSI path takes over:
     *  - the declaration is stub-backed, i.e. its file has not been parsed (an open file has no stub, and
     *    walking its PSI costs nothing since the AST is already there);
     *  - the type declares no ancestors. Inherited members need the ancestor resolved, which needs its
     *    declaration, and the stub deliberately stores only names — resolving during stub building is
     *    forbidden by §11.5.
     *
     * Helper members are still added on top: a helper can be declared in the current file, which is
     * parsed anyway.
     */
    private fun membersFromStub(type: PascalType.Named, context: PsiElement): List<PascalNamedElement>? {
        val declaration = type.declaration as? PascalTypeDecl ?: return null
        val stub = (declaration as? StubBasedPsiElement<*>)?.stub as? PascalDeclarationStub<*> ?: return null
        if (stub.ancestorNames.isNotEmpty()) return null

        val declared = stub.childrenStubs.mapNotNull { it.psi as? PascalNamedElement }
        // A class with no ancestor clause still descends from TObject; the stub knows it is a class (`kind`),
        // so the implicit members come in without loading the body — a record gets none.
        val implicit = if (stub.kind == PascalTypeKind.CLASS) implicitAncestorMembers(declaration, context, mutableSetOf(), 0) else emptyList()
        return helperMembersOf(helpersOnDeclaration(type, context)) + declared + implicit
    }

    /**
     * The members of the implicit `TObject` for a class that names no base class (1.32.0): FPC's rule, and the
     * only way `.Free`, `.Create` or `.ClassName` resolve on a plain `class … end`. `TObject` comes from the
     * scope of [context] — through the implicit `System` unit in practice — and never contributes to itself.
     */
    private fun implicitAncestorMembers(
        owner: PascalTypeDecl?,
        context: PsiElement?,
        visited: MutableSet<String>,
        depth: Int,
    ): List<PascalNamedElement> {
        if (owner?.name?.toPascalKey() == TOBJECT) return emptyList()
        // A class the server registers with Pascal Script has no ancestor at all (`psp/PspServerApi`).
        if ((owner?.containingFile as? com.activemind.intellij.pascal.psi.PascalFile)?.hasImplicitUnits == false) return emptyList()
        if (!visited.add(TOBJECT) || depth > MAX_INHERITANCE_DEPTH) return emptyList()
        val project = (context ?: owner)?.project ?: return emptyList()
        val declaration = PascalImplicitUnits.implicitTObject(project) ?: return emptyList()
        if (declaration == owner) return emptyList()
        // Through membersOf, not the body: TObject's own declaration may be stub-backed, with no body loaded.
        return membersOf(PascalTypeInference.namedTypeOf(declaration), context ?: declaration)
    }

    /** The underlying generic of a specialization, or the type itself. */
    fun PascalType.erased(): PascalType = if (this is PascalType.Specialized) generic else this

    /** Members written directly in a class/record body, ignoring inheritance and helpers. */
    fun declaredMembersOf(body: PsiElement): List<PascalNamedElement> {
        val members = mutableListOf<PascalNamedElement>()
        body.children.forEach { child ->
            // Same rule as the stub builder, so the PSI path and `membersFromStub` agree (§20.4).
            if (PascalInactiveRanges.isInactive(child)) return@forEach
            when (child) {
                // A nested constant or type (`TFPList.DefaultCapacity`, `TFPList.TDirection`) is a member too:
                // its stub sits under the class's typeDecl stub, so `membersFromStub` already says so.
                is PascalFieldDecl, is PascalRoutineDecl, is PascalPropertyDecl, is PascalConstDecl, is PascalTypeDecl ->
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

        val kind = PascalHeritageResolver.kindOf(classType)
        val contributors = when (kind) {
            PascalTypeKind.INTERFACE -> heritage.interfaces
            else -> listOfNotNull(heritage.baseClass)
        }

        val inherited = mutableListOf<PascalNamedElement>()
        // No base class named (interfaces only, or nothing at all): a class descends from TObject.
        if (kind == PascalTypeKind.CLASS && heritage.baseClass == null && heritage.unclassified.isEmpty()) {
            val owner = PsiTreeUtil.getParentOfType(classType, PascalTypeDecl::class.java)
            inherited += implicitAncestorMembers(owner, context ?: classType, visited, depth)
        }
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
        // A variant part and its branches wrap fields the way memberDecl does, and a nested `type`/`const`
        // section wraps declarations: all are see-through, their contents are members.
        return type == PascalTypes.MEMBER_DECL || type == PascalTypes.VISIBILITY_SECTION ||
            type == PascalTypes.VARIANT_PART || type == PascalTypes.VARIANT_BRANCH ||
            type == PascalTypes.TYPE_SECTION || type == PascalTypes.CONST_SECTION
    }

    private const val MAX_INHERITANCE_DEPTH = 20
    private const val TOBJECT = "tobject"
}
