package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiManager
import com.intellij.psi.search.FileTypeIndex
import com.intellij.psi.search.GlobalSearchScope

/**
 * Finds the file that provides a unit named in a `uses` clause.
 *
 * Uses the platform's file-type index rather than walking the filesystem, so ordinary lookups
 * never scan the project (CLAUDE.md §12.5). Matching is case-insensitive, which also covers
 * `unit1.pas` vs `Unit1.pas` on case-sensitive filesystems.
 */
object PascalUnitResolver {

    fun findUnit(project: Project, unitName: String, scope: GlobalSearchScope): PascalFile? {
        // A namespaced unit is stored under its FULL name (`unit Models.Person;` in
        // `models.person.pas`), so reducing the request to its last segment before comparing made
        // every dotted unit unresolvable. Both forms are accepted: the full name first, because it is
        // the more specific match, then the last segment for a unit whose file drops the namespace.
        val full = unitName.trim().toPascalKey()
        val lastSegment = full.substringAfterLast('.')
        val manager = PsiManager.getInstance(project)

        val candidates = FileTypeIndex.getFiles(PascalFileType, scope)
            .asSequence()
            .mapNotNull { file ->
                when (file.nameWithoutExtension.toPascalKey()) {
                    full -> 0 to file
                    lastSegment -> 1 to file
                    else -> null
                }
            }
            .sortedBy { it.first }

        return candidates.mapNotNull { manager.findFile(it.second) as? PascalFile }.firstOrNull()
    }

    /** Every unit name available in [scope], for completion of `uses` clauses. */
    fun availableUnitNames(project: Project, scope: GlobalSearchScope): List<String> =
        FileTypeIndex.getFiles(PascalFileType, scope).map { it.nameWithoutExtension }.distinct()
}
