package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.resolve.hostFile
import com.activemind.intellij.pascal.psi.PascalHelperSuffix
import com.activemind.intellij.pascal.psi.PascalRecordType
import com.activemind.intellij.pascal.psi.PascalTypeHelperType
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.resolve.PascalImportedSymbols
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.CachedValueProvider
import com.intellij.psi.util.CachedValuesManager
import com.intellij.psi.util.PsiModificationTracker
import com.intellij.psi.util.PsiTreeUtil

/**
 * Class and record helpers: members grafted onto a type declared elsewhere.
 *
 * A helper is only in play where its declaration is visible, which bounds the search to the current
 * file plus the interface sections of the units in `uses` — never a project-wide scan (CLAUDE.md
 * §12.5). Candidates are cached per file and invalidated by any PSI change, because editing a used
 * unit can add or remove a helper.
 *
 * This object answers only "which helpers extend exactly this type". Walking up the inheritance
 * chain is [PascalMembers]' job, which already recurses through ancestors — that keeps the
 * precedence right, so a member declared on a derived class still wins over a helper attached to
 * its ancestor.
 */
object PascalHelpers {

    /**
     * A helper declaration reduced to what applicability needs.
     *
     * [extendedDeclaration] is the resolved target type; it stays null for a primitive such as
     * `Integer`, which has no declaration, and for a target that does not resolve.
     * [extendedNameKey] covers exactly those two cases and never overrides a resolved declaration:
     * matching by name where an identity is available would let a same-named type in another unit
     * capture the helper.
     */
    private data class Candidate(
        val extendedDeclaration: PascalTypeDecl?,
        val extendedNameKey: String,
        val body: PsiElement,
    )

    /**
     * The body of the helper that extends [target], as seen from [context] — or null if there is
     * none.
     *
     * At most ONE helper is ever in effect for a given type. Verified with fpc 3.2.3: declaring two
     * helpers for the same class makes only the last one usable, and a call into the earlier one
     * fails to compile. Merging them would make the IDE offer members the compiler rejects.
     */
    fun activeHelperBodyFor(target: PascalTypeDecl, context: PsiElement): PsiElement? {
        val name = target.name
        if (name != null) {
            indexedHelperBodies(name.toPascalKey(), context)?.let { bodies ->
                // The index matches by NAME, so confirm identity before accepting — a same-named type in
                // another unit must not capture the helper.
                return bodies.firstOrNull { body ->
                    val extended = helperSuffixOf(body)?.typeRef?.simpleType?.reference?.resolve()
                    extended == null || (extended as? PascalTypeDecl)?.isEquivalentTo(target) == true
                }
            }
        }
        return candidatesVisibleFrom(context)
            .lastOrNull { it.extendedDeclaration?.isEquivalentTo(target) == true }
            ?.body
    }

    /**
     * The active helper for a type with no declaration of its own — a primitive such as `Integer`,
     * where the name is the only available identity.
     */
    fun activeHelperBodyForBuiltin(name: String, context: PsiElement): PsiElement? {
        val key = name.toPascalKey()
        if (key.isEmpty()) return null
        indexedHelperBodies(key, context)?.let { return it.firstOrNull() }
        return candidatesVisibleFrom(context)
            .lastOrNull { it.extendedDeclaration == null && it.extendedNameKey == key }
            ?.body
    }

    /** True when this class/record body is itself a helper declaration. */
    fun isHelperBody(body: PsiElement): Boolean = helperSuffixOf(body) != null

    /**
     * Helpers extending [targetKey], found through the index rather than by enumeration.
     *
     * Scope is the current file plus the used units — a helper only applies where its declaration is
     * visible (§12.5) — and the ordering rule is preserved: a helper declared here outranks an imported
     * one, and among equals the last declared wins (verified against fpc 3.2.3: only the last helper for
     * a type is in effect).
     *
     * Returns null when the index cannot serve the query, so the caller falls back to the PSI walk.
     */
    private fun indexedHelperBodies(targetKey: String, context: PsiElement): List<PsiElement>? {
        val file = context.hostFile() as? PascalFile ?: return null
        val project = file.project
        if (com.intellij.openapi.project.DumbService.isDumb(project)) return null

        val ownFile = file.virtualFile ?: return null
        val visibleFiles = (listOf(ownFile) + PascalImportedSymbols.usedUnitFilesFor(file)).distinct()
        val scope = com.intellij.psi.search.GlobalSearchScope.filesScope(project, visibleFiles)

        val declarations = com.intellij.psi.stubs.StubIndex.getElements(
            com.activemind.intellij.pascal.index.PascalHelperIndex.KEY,
            targetKey,
            project,
            scope,
            PascalTypeDecl::class.java,
        ).toList()

        // Local beats imported; within a group the later declaration wins.
        val (local, imported) = declarations.partition { it.containingFile?.virtualFile == ownFile }
        val winner = local.lastOrNull() ?: imported.lastOrNull() ?: return emptyList()
        return listOfNotNull(bodyOf(winner))
    }

    private fun bodyOf(declaration: PascalTypeDecl): PsiElement? {
        val typeRef = declaration.typeRef ?: return null
        return typeRef.classType ?: typeRef.recordType ?: typeRef.typeHelperType
    }

    private fun candidatesVisibleFrom(context: PsiElement): List<Candidate> {
        val file = context.hostFile() as? PascalFile ?: return emptyList()
        return CachedValuesManager.getCachedValue(file) {
            CachedValueProvider.Result.create(
                collectCandidates(file),
                // A helper can appear or vanish in ANY file this one uses, so the coarse
                // project-wide modification count is the correct dependency here.
                PsiModificationTracker.MODIFICATION_COUNT,
            )
        }
    }

    /**
     * Candidates in order of INCREASING priority, so the closest helper is simply the last match.
     *
     * Imported units come first and the current file last: a helper declared here is closer in scope
     * than one arriving through `uses`. Within each group document order is preserved, which for the
     * `uses` clause means a later unit outranks an earlier one — the same precedence Pascal applies
     * to ordinary name conflicts.
     */
    private fun collectCandidates(file: PascalFile): List<Candidate> {
        val imported = PascalImportedSymbols.importedDeclarations(file).filterIsInstance<PascalTypeDecl>()
        val local = PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).asSequence()
        return (imported + local).mapNotNull(::candidateOf).toList()
    }

    private fun candidateOf(declaration: PascalTypeDecl): Candidate? {
        val typeRef = declaration.typeRef ?: return null
        val body: PsiElement = typeRef.classType ?: typeRef.recordType ?: typeRef.typeHelperType
            ?: return null
        val extended = helperSuffixOf(body)?.typeRef ?: return null

        val name = extended.text.trim().substringAfterLast('.')
        val target = extended.simpleType?.reference?.resolve() as? PascalTypeDecl
        return Candidate(target, name.toPascalKey(), body)
    }

    private fun helperSuffixOf(body: PsiElement): PascalHelperSuffix? = when (body) {
        is PascalClassType -> body.helperSuffix
        is PascalRecordType -> body.helperSuffix
        is PascalTypeHelperType -> body.helperSuffix
        else -> null
    }
}
