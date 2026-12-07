package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.resolve.PascalUnitResolver
import com.intellij.execution.filters.Filter
import com.intellij.execution.filters.OpenFileHyperlinkInfo
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.search.FilenameIndex
import com.intellij.psi.search.GlobalSearchScope
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Makes the compiler diagnostics of a PasBuild build clickable.
 *
 * Thin on purpose: what a line means and which candidate wins are [PasBuildDiagnostics]'s. This class
 * asks the filename index for the candidates — one keyed lookup, no scan — and builds the hyperlink.
 */
class PasBuildConsoleFilter(
    private val project: Project,
    private val workingDirectory: Path?,
    private val roots: List<Path>,
) : Filter {

    override fun applyFilter(line: String, entireLength: Int): Filter.Result? {
        val located = PasBuildDiagnostics.parse(line) ?: return null
        val message = located.message
        val file = message.file?.let(::find) ?: message.unit?.let(::findUnit) ?: return null

        val hyperlink = OpenFileHyperlinkInfo(
            project,
            file,
            (message.line ?: 1) - 1,
            ((message.column ?: 1) - 1).coerceAtLeast(0),
        )
        // The link spans the words that say where, after PasBuild's own tag.
        val lineStart = entireLength - line.length
        return Filter.Result(lineStart + located.linkStart, lineStart + located.linkEnd, hyperlink)
    }

    /**
     * The file of a unit Blaise named: the unit index, a keyed lookup — and, for a program, which no unit
     * index holds, the resolver's own fallback on the file name.
     */
    private fun findUnit(name: String): VirtualFile? {
        if (DumbService.isDumb(project)) return null
        return ReadAction.computeBlocking<VirtualFile?, RuntimeException> {
            PascalUnitResolver.findUnit(project, name, GlobalSearchScope.projectScope(project))?.virtualFile
        }
    }

    private fun find(rawPath: String): VirtualFile? {
        val name = rawPath.replace('\\', '/').substringAfterLast('/')
        if (DumbService.isDumb(project)) return null
        return ReadAction.computeBlocking<VirtualFile?, RuntimeException> {
            val candidates = FilenameIndex.getVirtualFilesByName(name, GlobalSearchScope.projectScope(project))
            val byPath = candidates.associateBy { Paths.get(it.path).toAbsolutePath().normalize() }
            // A path with directories is tried as written first; fpc prints one for a source given so.
            val asWritten = workingDirectory?.resolve(rawPath)?.normalize()
            byPath[asWritten] ?: PasBuildDiagnostics.choose(byPath.keys.toList(), roots)?.let(byPath::get)
        }
    }
}
