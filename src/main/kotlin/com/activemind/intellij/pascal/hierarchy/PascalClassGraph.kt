package com.activemind.intellij.pascal.hierarchy

import com.activemind.intellij.pascal.index.PascalAncestorIndex
import com.activemind.intellij.pascal.index.PascalTypeIndex
import com.activemind.intellij.pascal.inspections.PascalUnitProvider
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.impl.PascalAncestorRefMixin
import com.activemind.intellij.pascal.stubs.PascalDeclarationStub
import com.activemind.intellij.pascal.types.PascalHeritageResolver
import com.activemind.intellij.pascal.types.PascalTypeKind
import com.activemind.intellij.pascal.util.toPascalAncestorKey
import com.activemind.intellij.pascal.util.toPascalAncestorName
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.components.Service
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker

/** How one type is related to one of its ancestors. */
enum class PascalRelation {
    /** A class derives from a class. */
    EXTENDS,

    /** A class declares that it implements an interface. */
    IMPLEMENTS,

    /** An interface derives from another interface. */
    EXTENDS_INTERFACE,

    /**
     * The ancestor could not be proved to be either.
     *
     * Kept as its own relation rather than folded into [EXTENDS]: an unresolvable name is a fact about
     * the project — usually a missing `uses` — and drawing it as inheritance would assert something
     * that was never checked.
     */
    UNCLASSIFIED,
}

/**
 * A type as the graph refers to it, which is not always a declaration.
 *
 * An ancestor may name a type that is not in the project — `TObject`, `TStream` — or one that does not
 * exist at all. Those still belong in the graph, because the relation is real and the user needs to see
 * where the chain leaves their code. They arrive with [declaration] null and [inProject] false, and a
 * view renders them as named leaves rather than pretending they can be expanded.
 */
data class PascalClassRef(
    /** The name as written: the declaration's own casing, or the heritage mention's. */
    val name: String,
    /** The normalised key both a declaration and a heritage mention reduce to. */
    val key: String,
    /** The declaring unit, or null when the type is not in the project. */
    val unitName: String?,
    val kind: PascalTypeKind,
    val declaration: PascalTypeDecl?,
) {
    val inProject: Boolean get() = declaration != null

    /** `Unit.TType`, or the bare name when the unit is unknown. Stable enough to persist a diagram. */
    val fqn: String get() = unitName?.let { "$it.$name" } ?: name
}

/** One edge: [subtype] is related to [supertype] by [relation]. */
data class PascalClassEdge(
    val subtype: PascalClassRef,
    val supertype: PascalClassRef,
    val relation: PascalRelation,
)

/**
 * Which classes a project declares and how they are related.
 *
 * The only place the hierarchy is computed. Both views that need it — the native Type Hierarchy and the
 * UML class diagram — are adapters over this object, which is the only reason either is testable: a
 * `DiagramBuilder` cannot be built in a light test, and a hierarchy browser cannot be rendered in one,
 * so anything that decides something has to live where neither is required.
 *
 * **What this costs, stated honestly.** Three of the four operations answer from stubs and never load a
 * file's AST:
 *
 * - [classesOf] enumerates `PascalTypeIndex` keys and keeps those whose stub says `declaresBody`;
 * - [subtypesOf] is a single keyed lookup in `PascalAncestorIndex`;
 * - [refOf]'s name and unit come from stubs.
 *
 * [supertypesOf] is different and cannot be made otherwise today: telling `class(TParent, IFoo)` apart
 * requires knowing whether `TParent` is a class and `IFoo` an interface, and a type's **kind is not in
 * its stub** — `classType` is not a stubbed node, so the keyword is only in the AST. Rather than guess
 * from the `I` prefix, which is a convention and not a rule, this delegates to
 * `PascalHeritageResolver.heritageOf`, which resolves and refuses to classify what it cannot prove. The
 * AST loads are bounded by the number of *distinct ancestors* in play, not by the number of classes,
 * because ancestors repeat; and the result is cached until the next PSI change.
 *
 * Scope is `projectScope`, which excludes the RTL for free: `PascalLibraryRootsProvider` registers the
 * Free Pascal sources as a `SyntheticLibrary` precisely so that they are indexed without being part of
 * the project. So `TObject` is a named leaf, not an expandable node, without a line of filtering.
 */
@Service(Service.Level.PROJECT)
class PascalClassGraph(private val project: Project) {

    /**
     * Every type in the project that declares a body, class-like or not.
     *
     * Records and helpers are included here and filtered by the caller. Excluding them would need each
     * type's kind, i.e. its AST, which would turn a stub-only enumeration into a parse of the whole
     * project — exactly what this method exists to avoid.
     */
    fun declaredTypes(): List<PascalTypeDecl> = CachedValuesManager.getManager(project).getCachedValue(project) {
        CachedValueProvider.Result.create(
            computeDeclaredTypes(),
            PsiModificationTracker.MODIFICATION_COUNT,
        )
    }

    /** The classes and interfaces of the project: the nodes a hierarchy view shows. */
    fun classesOf(): List<PascalTypeDecl> = declaredTypes().filter { isClassLike(it) }

    /**
     * The ancestors of [declaration], classified.
     *
     * Returns one edge per ancestor mention, in the order written, so a view can draw `class(TBase,
     * IStore)` as one inheritance and one realization without re-reading the clause.
     */
    fun supertypesOf(declaration: PascalTypeDecl): List<PascalClassEdge> {
        val classType = declaration.typeRef?.classType ?: return emptyList()
        val subtype = refOf(declaration)
        val heritage = PascalHeritageResolver.heritageOf(classType)
        val subtypeIsInterface = PascalHeritageResolver.kindOf(classType) == PascalTypeKind.INTERFACE

        fun edge(ancestor: com.activemind.intellij.pascal.psi.PascalAncestorRef, relation: PascalRelation) =
            PascalClassEdge(subtype, refOfAncestor(ancestor), relation)

        return buildList {
            heritage.baseClass?.let { add(edge(it, PascalRelation.EXTENDS)) }
            heritage.interfaces.forEach {
                add(edge(it, if (subtypeIsInterface) PascalRelation.EXTENDS_INTERFACE else PascalRelation.IMPLEMENTS))
            }
            heritage.unclassified.forEach { add(edge(it, PascalRelation.UNCLASSIFIED)) }
        }
    }

    /**
     * The types in the project that name [declaration] as an ancestor.
     *
     * A keyed lookup, which is the whole reason `PascalAncestorIndex` exists. Because base classes and
     * interfaces share the index's key space, this answers "who derives from this class?" and "who
     * implements this interface?" with the same call — the second being the direction that did not
     * exist before.
     */
    fun subtypesOf(declaration: PascalTypeDecl): List<PascalTypeDecl> {
        val name = declaration.name ?: return emptyList()
        if (DumbService.isDumb(project)) return emptyList()

        return StubIndex.getElements(
            PascalAncestorIndex.KEY,
            name.toPascalKey(),
            project,
            projectScope(),
            PascalTypeDecl::class.java,
        ).filter { it != declaration }
            .distinct()
            .sortedBy { it.name?.toPascalKey() }
    }

    /** All edges among [declarations], with ancestors outside the set dropped. */
    fun edgesAmong(declarations: Collection<PascalTypeDecl>): List<PascalClassEdge> {
        val present = declarations.mapNotNull { it.name?.toPascalKey() }.toSet()
        return declarations.flatMap { supertypesOf(it) }.filter { it.supertype.key in present }
    }

    fun refOf(declaration: PascalTypeDecl): PascalClassRef {
        val name = declaration.name.orEmpty()
        return PascalClassRef(
            name = name,
            key = name.toPascalKey(),
            unitName = PascalUnitProvider.declaringUnitName(declaration),
            kind = PascalHeritageResolver.kindOfDeclaration(declaration),
            declaration = declaration,
        )
    }

    /**
     * `Unit.TType` for [declaration]: what a saved diagram stores and reopens by.
     *
     * Deliberately **not** `refOf(declaration).fqn`, although that would read better. A `PascalClassRef`
     * carries the type's kind, the kind is only in the AST, and an identity that parsed a file would
     * mean saving a diagram of a hundred nodes parsed a hundred files — for two strings that are both
     * in the stubs already.
     */
    fun fqnOf(declaration: PascalTypeDecl): String {
        val name = declaration.name.orEmpty()
        return PascalUnitProvider.declaringUnitName(declaration)?.let { "$it.$name" } ?: name
    }

    /**
     * The declaration a [fqn] from [fqnOf] names, or null.
     *
     * The unit half is a filter, not a lookup key: two units may declare the same type name, and a
     * saved diagram that reopened on the wrong one would show a hierarchy that belongs to someone else.
     * A bare name without a unit still resolves, so an FQN written before a unit header existed is not
     * a dead reference.
     */
    fun declarationFor(fqn: String): PascalTypeDecl? {
        if (DumbService.isDumb(project)) return null
        val typeName = fqn.substringAfterLast('.')
        val unitName = fqn.substringBeforeLast('.', "").takeIf { it.isNotEmpty() }

        val candidates = StubIndex.getElements(
            PascalTypeIndex.KEY,
            typeName.toPascalKey(),
            project,
            projectScope(),
            PascalTypeDecl::class.java,
        )
        if (unitName == null) return candidates.firstOrNull()
        return candidates.firstOrNull {
            PascalUnitProvider.declaringUnitName(it)?.toPascalKey() == unitName.toPascalKey()
        } ?: candidates.firstOrNull()
    }

    /** A plain `class` or `interface` with a body: not a record, not an `object`, not a helper. */
    fun isClassLike(declaration: PascalTypeDecl): Boolean {
        val classType = declaration.typeRef?.classType ?: return false
        if (classType.helperSuffix != null) return false
        return when (PascalHeritageResolver.kindOf(classType)) {
            PascalTypeKind.CLASS, PascalTypeKind.INTERFACE -> true
            else -> false
        }
    }

    /**
     * The keys are materialised **before** anything is looked up, and that is not a style choice.
     *
     * Querying inside a `processAllKeys` callback throws `Nesting processElements call under other stub
     * index operation can lead to a deadlock` — the enumerator is still being iterated under its own
     * read lock when the nested query asks for one. The streaming form is right for Go to Symbol, where
     * the platform drives the two phases itself; here both phases are ours, so they have to be
     * separated by hand. `PascalLibraryCompletion` already uses `getAllKeys` for the same reason.
     */
    private fun computeDeclaredTypes(): List<PascalTypeDecl> {
        if (DumbService.isDumb(project)) return emptyList()
        val scope = projectScope()
        val keys = StubIndex.getInstance().getAllKeys(PascalTypeIndex.KEY, project)

        return keys
            .flatMap { key ->
                StubIndex.getElements(PascalTypeIndex.KEY, key, project, scope, PascalTypeDecl::class.java)
            }
            .filter { declaresBody(it) }
            .distinct()
            .sortedBy { it.name?.toPascalKey() }
    }

    /** Read from the stub, so enumerating the project does not parse it. */
    private fun declaresBody(declaration: PascalTypeDecl): Boolean {
        val stub = (declaration as? StubBasedPsiElement<*>)?.stub as? PascalDeclarationStub<*>
            ?: return declaration.typeRef?.classType != null || declaration.typeRef?.recordType != null
        return stub.declaresBody
    }

    private fun refOfAncestor(ancestor: com.activemind.intellij.pascal.psi.PascalAncestorRef): PascalClassRef {
        val resolved = (ancestor as? PascalAncestorRefMixin)?.resolveTypeDeclaration()
        if (resolved != null && resolved.containingFile?.virtualFile?.let(projectScope()::contains) == true) {
            return refOf(resolved)
        }
        // Written form, reduced through the same funnel as the index key: `specialize TList<Integer>`
        // is shown as `TList`, which is the type the relation actually points at. Drawing a node under
        // a name that differs from the key it was filed under is how a view starts disagreeing with
        // its own index.
        val written = ancestor.text.trim()
        return PascalClassRef(
            name = resolved?.name ?: written.toPascalAncestorName(),
            key = written.toPascalAncestorKey(),
            unitName = resolved?.let { PascalUnitProvider.declaringUnitName(it) },
            kind = resolved?.let { PascalHeritageResolver.kindOfDeclaration(it) } ?: PascalTypeKind.UNKNOWN,
            declaration = null,
        )
    }

    private fun projectScope(): GlobalSearchScope = GlobalSearchScope.projectScope(project)

    companion object {
        fun getInstance(project: Project): PascalClassGraph = project.getService(PascalClassGraph::class.java)
    }
}
