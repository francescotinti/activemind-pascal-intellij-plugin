package com.activemind.intellij.pascal.lazarus

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope

/**
 * The Lazarus project files in this IDE project, and what they say (CLAUDE.md §16.6).
 *
 * Discovery goes through the filename index rather than walking directories: §4.3 and §18.2 rule out
 * scanning for anything that happens on demand, and a source tree with a `lib/` full of build output is
 * exactly where a walk gets expensive.
 *
 * Reading is not cached here. The parse is milliseconds, it happens when someone opens the import dialog,
 * and a cache would have to be invalidated on every change to the file — which is precisely when a stale
 * answer would be worst, since the point of the import is to follow a project someone else is editing.
 */
@Service(Service.Level.PROJECT)
class LazarusProjectService(private val project: Project) {

    fun findProjectFiles(): List<VirtualFile> =
        FilenameIndex.getAllFilesByExt(project, "lpi", GlobalSearchScope.projectScope(project))
            .sortedBy { it.path }

    fun read(file: VirtualFile): LazarusProject? =
        runCatching { LazarusProjectReader.read(VfsUtilCore.loadText(file)) }.getOrNull()

    companion object {
        fun getInstance(project: Project): LazarusProjectService = project.service()
    }
}