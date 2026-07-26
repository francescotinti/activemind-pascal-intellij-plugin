package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.index.PascalUnitIndex
import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex

/**
 * Finds the file that provides a unit named in a `uses` clause.
 *
 * The primary path is the stub index, keyed on the name written in `unit X;`. That is a keyed lookup
 * instead of a scan, and it is authoritative: the declaration says what the unit is called, whereas a
 * file name only usually agrees.
 *
 * The file-name path remains as a fallback for what the index cannot serve — a file that declares no
 * unit at all, and dumb mode, where content-based indexes are unavailable by design (CLAUDE.md §11.6).
 */
object PascalUnitResolver {

    fun findUnit(project: Project, unitName: String, scope: GlobalSearchScope): PascalFile? {
        val full = unitName.trim().toPascalKey()
        val manager = PsiManager.getInstance(project)

        if (!DumbService.isDumb(project)) {
            StubIndex.getInstance()
                .getContainingFilesIterator(PascalUnitIndex.KEY, full, project, scope)
                .asSequence()
                .mapNotNull { manager.findFile(it) as? PascalFile }
                .firstOrNull()
                ?.let { return it }
        }

        return findByFileName(project, full, scope, manager)
    }

    /**
     * Fallback: match the file name.
     *
     * A namespaced unit may be stored either under its full name (`models.person.pas`) or with the
     * namespace dropped, so both are accepted — the full name first, being the more specific match.
     */
    private fun findByFileName(
        project: Project,
        full: String,
        scope: GlobalSearchScope,
        manager: PsiManager,
    ): PascalFile? {
        val lastSegment = full.substringAfterLast('.')

        return FileTypeIndex.getFiles(PascalFileType, scope)
            .asSequence()
            .mapNotNull { file ->
                when (file.nameWithoutExtension.toPascalKey()) {
                    full -> 0 to file
                    lastSegment -> 1 to file
                    else -> null
                }
            }
            .sortedBy { it.first }
            .mapNotNull { manager.findFile(it.second) as? PascalFile }
            .firstOrNull()
    }

    /** Every unit name available in [scope], for completion of `uses` clauses. */
    fun availableUnitNames(project: Project, scope: GlobalSearchScope): List<String> {
        if (!DumbService.isDumb(project)) {
            StubIndex.getInstance().getAllKeys(PascalUnitIndex.KEY, project)
                .takeIf { it.isNotEmpty() }
                ?.let { return it.toList() }
        }
        return FileTypeIndex.getFiles(PascalFileType, scope)
            .map { it.nameWithoutExtension }
            .distinct()
    }
}
