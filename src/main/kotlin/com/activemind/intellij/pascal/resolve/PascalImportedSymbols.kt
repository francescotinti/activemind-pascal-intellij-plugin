package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.directives.PascalInactiveRanges
import com.activemind.intellij.pascal.index.PascalConstantIndex
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.index.PascalDeclarationVisibility
import com.activemind.intellij.pascal.index.PascalRoutineIndex
import com.activemind.intellij.pascal.index.PascalTypeIndex
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalUsesClause
import com.activemind.intellij.pascal.psi.PascalUsesItem
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.stubs.StubIndexKey
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import com.intellij.psi.util.PsiTreeUtil

/**
 * Symbols a file can see through its `uses` clauses.
 *
 * Only the **interface** section of an imported unit is public: declarations in its `implementation`
 * are private to that unit and must never leak (CLAUDE.md §12.2). That rule is enforced twice over —
 * the stub records whether a declaration is interface-visible, and every query here filters on it.
 *
 * [resolve] is the hot path: it runs on every unresolved name during highlighting, so it is a keyed
 * index lookup restricted to the used units. [importedDeclarations] enumerates instead of looking up,
 * which no index can do cheaply, so it stays a PSI walk — but a cached one.
 */
object PascalImportedSymbols {

    /**
     * Resolves [name] against the units in scope.
     *
     * Answers from the stub indices, so the used unit is not parsed. Falls back to the walk in dumb
     * mode, where content-based indexes are unavailable by design (§11.6) — degrading to slower is
     * right; degrading to nothing would break navigation during every re-index.
     */
    fun resolve(context: PsiElement, name: String): PascalNamedElement? =
        PascalForwardDeclarations.preferComplete(resolveAll(context, name)).firstOrNull()

    /**
     * Every imported declaration named [name] — several only when they are routine overloads.
     *
     * Exists so that overload collection can look a name UP instead of enumerating everything and
     * filtering, which is what used to drag a full PSI walk onto the resolution path.
     */
    fun resolveAll(context: PsiElement, name: String): List<PascalNamedElement> {
        val file = context.hostFile() as? PascalFile ?: return emptyList()
        val key = name.toPascalKey()

        if (DumbService.isDumb(file.project)) return resolveByWalking(context, key)

        val importedFiles = usedUnitVirtualFiles(file)
        if (importedFiles.isEmpty()) return emptyList()

        val scope = GlobalSearchScope.filesScope(file.project, importedFiles)
        return INDEXES.flatMap { indexKey -> lookUp(indexKey, key, file, scope).toList() }
    }

    private fun lookUp(
        indexKey: StubIndexKey<String, PsiElement>,
        key: String,
        file: PascalFile,
        scope: GlobalSearchScope,
    ): Sequence<PascalNamedElement> =
        StubIndex.getElements(indexKey, key, file.project, scope, PsiElement::class.java)
            .asSequence()
            .filter { PascalDeclarationVisibility.isInterfaceVisible(it) }
            .filterIsInstance<PascalNamedElement>()

    /** The pre-index behaviour, kept for dumb mode only. */
    private fun resolveByWalking(context: PsiElement, key: String): List<PascalNamedElement> =
        importedDeclarations(context).filter { it.name?.toPascalKey() == key }.toList()

    /**
     * Every public declaration of every used unit.
     *
     * Enumeration, not lookup: completion needs the whole set, and a name-keyed index cannot produce it
     * without reading every key. So this remains a PSI walk — but each used unit is walked behind its
     * own cache (see [publicDeclarationsCached]), and only the short list of which units are used is
     * re-derived when the file being edited changes.
     */
    fun importedDeclarations(context: PsiElement): Sequence<PascalNamedElement> {
        // A debugger fragment imports what its host file imports, and the cache stays on the host (1.43.0).
        val file = context.hostFile() as? PascalFile ?: return emptySequence()
        return CachedValuesManager.getCachedValue(file) {
            CachedValueProvider.Result.create(
                usedUnitFiles(file).flatMap(::publicDeclarationsCached),
                PsiModificationTracker.MODIFICATION_COUNT,
                PascalDefinesSettings.getInstance(file.project).tracker,
            )
        }.asSequence()
    }

    /**
     * A used unit's public declarations, cached **on that unit** rather than on the importer.
     *
     * The distinction decides whether the standard library is usable. The enclosing cache is keyed on
     * the project-wide modification count, so every keystroke in the file being edited invalidates it;
     * with `uses SysUtils, Classes` that meant re-walking the whole interface of the RTL — and, now that
     * includes are composed, of the fragments beneath it — between one character and the next. Keyed on
     * the unit itself, `SysUtils` is walked once and stays walked until `SysUtils` changes, which for a
     * file inside a read-only library is never.
     */
    fun publicDeclarationsCached(unit: PascalFile): List<PascalNamedElement> =
        CachedValuesManager.getCachedValue(unit) {
            val included = PascalIncludes.interfaceIncludesCached(unit)
            // Depend on the fragments too: editing one must be reflected in the unit that includes it —
            // and on the conditional configuration, which decides which declarations exist at all.
            val dependencies = (listOf<Any>(unit, PascalDefinesSettings.getInstance(unit.project).tracker) + included).toTypedArray()
            CachedValueProvider.Result.create(publicDeclarationsOf(unit, included), *dependencies)
        }

    /** Virtual files of the used units and their fragments, for callers that need to scope an index query. */
    fun usedUnitFilesFor(file: PascalFile): Collection<VirtualFile> = usedUnitVirtualFiles(file)

    /**
     * Virtual files of the used units **and of every fragment they include**, resolved through the
     * uses-item references.
     *
     * The fragments are not optional. A declaration's stub lives in the file that holds its text, and for
     * most of the RTL's public interface that file is an `.inc`: `IntToStr` is in `sysstrh.inc`, two
     * includes below `sysutils.pp`. A lookup scoped to the units' own files found none of them — completion,
     * which walks the composed PSI, offered `IntToStr` while Go to Declaration said it did not exist
     * (reported 2026-11-01). Only the fragments the unit's *interface* reaches: `sysstr.inc`, with the
     * bodies, hangs off the implementation and is not exported. The closure comes from text, through
     * `PascalIncludes`, and is cached per unit.
     */
    private fun usedUnitVirtualFiles(file: PascalFile): Collection<VirtualFile> =
        CachedValuesManager.getCachedValue(file) {
            val files = usedUnitFiles(file)
                .flatMap { unit -> listOf(unit) + PascalIncludes.interfaceIncludesCached(unit) }
                .mapNotNull { it.virtualFile }
                .distinct()
            CachedValueProvider.Result.create(
                files,
                PsiModificationTracker.MODIFICATION_COUNT,
                PascalDefinesSettings.getInstance(file.project).tracker,
            )
        }

    // Explicit units first, the implicit ones (`System`, `ObjPas`) after them: what a file names shadows what
    // the compiler slips in before its `uses` clause.
    private fun usedUnitFiles(file: PascalFile): List<PascalFile> =
        (usesItemsOf(file).mapNotNull { it.reference?.resolve() as? PascalFile } + PascalImplicitUnits.unitsFor(file))
            .filter { it != file }
            .distinct()

    private fun usesItemsOf(file: PascalFile): List<PascalUsesItem> =
        PsiTreeUtil.findChildrenOfType(file, PascalUsesClause::class.java)
            .flatMap { PsiTreeUtil.findChildrenOfType(it, PascalUsesItem::class.java) }

    /**
     * Declarations exported by a unit: its interface section, plus what that section includes.
     *
     * The include half is not an embellishment. `SysUtils` writes four routines of its own and reaches
     * the rest of its interface through `{$i}`; without composing them, importing it would offer almost
     * nothing (CLAUDE.md §20.5).
     */
    private fun publicDeclarationsOf(
        unit: PascalFile,
        included: List<com.intellij.psi.PsiFile>,
    ): List<PascalNamedElement> {
        val interfaceSection = PsiTreeUtil.findChildOfType(unit, PascalInterfaceSection::class.java)
        val own = interfaceSection
            ?.let { PsiTreeUtil.findChildrenOfType(it, PascalNamedElement::class.java) }
            ?.filterNot { declaration ->
                // Guard against a malformed tree where implementation nests under interface.
                PsiTreeUtil.getParentOfType(declaration, PascalImplementationSection::class.java) != null
            }
            .orEmpty()

        val fromIncludes = included.flatMap { fragment ->
            PsiTreeUtil.findChildrenOfType(fragment, PascalNamedElement::class.java)
                .filter { PascalDeclarationVisibility.isInterfaceVisible(it) }
        }

        // What a dead branch declares is not exported (§20.4); the stub path never saw it either.
        return (own + fromIncludes).filterNot { PascalInactiveRanges.isInactive(it) }
    }

    /**
     * Order matters: types first, then routines, then values.
     *
     * A name means at most one of these in well-formed Pascal, so the order only decides which wrong
     * answer would win in broken code — and a type is the most likely intent in the positions where
     * cross-unit resolution is asked.
     */
    @Suppress("UNCHECKED_CAST")
    private val INDEXES: List<StubIndexKey<String, PsiElement>> = listOf(
        PascalTypeIndex.KEY as StubIndexKey<String, PsiElement>,
        PascalRoutineIndex.KEY as StubIndexKey<String, PsiElement>,
        PascalConstantIndex.KEY,
    )
}
