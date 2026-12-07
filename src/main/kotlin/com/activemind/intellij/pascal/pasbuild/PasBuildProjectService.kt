package com.activemind.intellij.pascal.pasbuild

import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import java.nio.file.Path
import java.nio.file.Paths

/**
 * The PasBuild projects in this IDE project, and what they say (ADR-0004).
 *
 * Discovery asks the filename index for `project.xml` and keeps the files that read as PasBuild's; the
 * modules are then followed by declared path. Nothing walks a directory (CLAUDE.md §0.1). Nothing is
 * cached, for the reason `LazarusProjectService` gives: the parse is milliseconds and a stale answer
 * would be worst exactly when somebody is editing the file.
 */
@Service(Service.Level.PROJECT)
class PasBuildProjectService(private val project: Project) {

    /**
     * The root files: PasBuild project files that no other one lists as a module. Needs smart mode and a
     * read action, like every index query.
     */
    fun findRootFiles(): List<VirtualFile> {
        val candidates = FilenameIndex
            .getVirtualFilesByName(PasBuildProject.FILE_NAME, GlobalSearchScope.projectScope(project))
            .sortedBy { it.path }
        val reactors = candidates.mapNotNull { file -> reactor(file)?.let { file to it } }
        val nested = reactors.flatMap { (_, reactor) -> reactor.modules.drop(1).map { it.projectFile } }.toSet()
        return reactors.map { it.first }.filterNot { pathOf(it) in nested }
    }

    /** The reactor rooted at [rootFile], read through the file's own file system. */
    fun reactor(rootFile: VirtualFile): PasBuildReactor? =
        runCatching {
            PasBuildReactorReader.read(pathOf(rootFile)) { path ->
                rootFile.fileSystem.findFileByPath(path.toString().replace('\\', '/'))
                    ?.takeUnless { it.isDirectory }
                    ?.let(VfsUtilCore::loadText)
            }
        }.getOrNull()

    /**
     * What the reactor's files say right now, reduced to a comparison key: when it differs from the one
     * recorded by the import, the project changed and a reload is due.
     */
    fun fingerprintOf(rootFile: VirtualFile): String? = reactor(rootFile)?.let(::fingerprintOf)

    private fun pathOf(file: VirtualFile): Path = Paths.get(file.path).toAbsolutePath().normalize()

    companion object {
        /** The comparison key of a reactor already read: the parsed model of every file, not its text. */
        fun fingerprintOf(reactor: PasBuildReactor): String =
            reactor.modules.joinToString("|") { "${it.projectFile}#${it.project.hashCode()}" }.hashCode().toString(16)

        fun getInstance(project: Project): PasBuildProjectService = project.service()
    }
}
