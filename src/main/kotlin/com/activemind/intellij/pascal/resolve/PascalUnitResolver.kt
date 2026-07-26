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
        val wanted = unitName.substringAfterLast('.').toPascalKey()
        val manager = PsiManager.getInstance(project)

        return FileTypeIndex.getFiles(PascalFileType, scope)
            .asSequence()
            .filter { it.nameWithoutExtension.toPascalKey() == wanted }
            .mapNotNull { manager.findFile(it) as? PascalFile }
            .firstOrNull()
    }

    /** Every unit name available in [scope], for completion of `uses` clauses. */
    fun availableUnitNames(project: Project, scope: GlobalSearchScope): List<String> =
        FileTypeIndex.getFiles(PascalFileType, scope).map { it.nameWithoutExtension }.distinct()
}
