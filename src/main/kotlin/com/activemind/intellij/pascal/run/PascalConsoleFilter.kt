package com.activemind.intellij.pascal.run

import com.activemind.intellij.pascal.toolchain.PascalCompilerDriver
import com.activemind.intellij.pascal.toolchain.PascalCompilerOutputParser
import com.intellij.execution.filters.Filter
import com.intellij.execution.filters.OpenFileHyperlinkInfo
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import java.nio.file.InvalidPathException
import java.nio.file.Path

/**
 * Makes compiler diagnostics clickable in the console (CLAUDE.md §15.8, §15.11).
 *
 * Reuses [PascalCompilerOutputParser], so the console and any future build-view integration agree on
 * what a diagnostic is. A relative path is resolved against the working directory, because that is what
 * fpc prints for a source it was given relatively.
 */
class PascalConsoleFilter(
    private val project: Project,
    private val workingDirectory: Path?,
) : Filter {

    override fun applyFilter(line: String, entireLength: Int): Filter.Result? {
        val message = PascalCompilerDriver.forProject(project).parseDiagnostic(line) ?: return null
        if (!message.isNavigable) return null

        val file = resolve(message.file ?: return null) ?: return null
        val virtualFile = LocalFileSystem.getInstance().findFileByNioFile(file) ?: return null

        // fpc counts from 1; the platform's hyperlink expects 0-based coordinates.
        val hyperlink = OpenFileHyperlinkInfo(
            project,
            virtualFile,
            (message.line ?: 1) - 1,
            ((message.column ?: 1) - 1).coerceAtLeast(0),
        )

        // The link spans the `path(line,col)` prefix only, so the message text stays selectable.
        val prefixEnd = line.indexOf(')', line.indexOf('(') + 1).takeIf { it > 0 }?.plus(1)
            ?: return null
        val lineStart = entireLength - line.length
        return Filter.Result(lineStart, lineStart + prefixEnd, hyperlink)
    }

    private fun resolve(rawPath: String): Path? = try {
        val path = Path.of(rawPath)
        when {
            path.isAbsolute -> path
            workingDirectory != null -> workingDirectory.resolve(path).normalize()
            else -> null
        }
    } catch (_: InvalidPathException) {
        // A diagnostic that mentions something which is not a path at all is not navigable; that is
        // not an error worth reporting to the user.
        null
    }
}
