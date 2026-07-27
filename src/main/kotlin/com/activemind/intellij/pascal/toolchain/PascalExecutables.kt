package com.activemind.intellij.pascal.toolchain

import com.intellij.util.EnvironmentUtil
import java.io.File
import java.nio.file.Files
import java.nio.file.Path

/**
 * Finding a toolchain executable on `PATH` (CLAUDE.md §15.3).
 *
 * One implementation, because two would drift: the new-project wizard and the lazbuild run configuration
 * ask the same question about different programs.
 *
 * The environment comes from the platform's [EnvironmentUtil] rather than `System.getenv`: on macOS a
 * GUI-launched IDE inherits a stripped environment, and the platform's copy reflects the login shell.
 */
object PascalExecutables {

    fun findOnPath(name: String): Path? {
        val path = EnvironmentUtil.getValue("PATH") ?: return null
        val candidates = if (isWindows) listOf("$name.exe", "$name.bat", name) else listOf(name)

        return path.split(File.pathSeparatorChar)
            .asSequence()
            .filter { it.isNotBlank() }
            .flatMap { directory -> candidates.map { runCatching { Path.of(directory, it) }.getOrNull() } }
            .filterNotNull()
            .firstOrNull { Files.isExecutable(it) }
    }

    private val isWindows: Boolean
        get() = System.getProperty("os.name").orEmpty().startsWith("Windows")
}
