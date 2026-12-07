package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.toolchain.PascalCompilerMessage
import com.activemind.intellij.pascal.toolchain.PascalCompilerOutputParser
import java.nio.file.Path

/**
 * A compiler diagnostic as PasBuild prints it, and which file it means (ADR-0004).
 *
 * Measured on PasBuild 1.11.1 with fpc 3.2.3: without `-v` a compiler line is prefixed —
 * `[ERROR] Helper.pas(8,17) Error: Identifier not found "Two"` — and with `-v` it is fpc's own line. In
 * both cases fpc names the file **without its directory**, so the path cannot be resolved against the
 * working directory the way `PascalConsoleFilter` does; it has to be looked up by name.
 */
object PasBuildDiagnostics {

    data class Located(val message: PascalCompilerMessage, /** Where the compiler's own text starts in the line. */ val offset: Int)

    private val PREFIX = Regex("""^\[(?:ERROR|WARNING|WARN|INFO|DEBUG)]\s+""")

    fun parse(line: String): Located? {
        val offset = PREFIX.find(line)?.range?.last?.plus(1) ?: 0
        val message = PascalCompilerOutputParser.parse(line.substring(offset).trimEnd('\n', '\r')) ?: return null
        return if (message.isNavigable) Located(message, offset) else null
    }

    /**
     * The one file a bare name means, or none: a candidate under the roots PasBuild compiles outranks one
     * elsewhere, and two equally good candidates are no answer at all — a link to the wrong file is worse
     * than no link.
     */
    fun choose(candidates: List<Path>, roots: List<Path>): Path? {
        val normalized = candidates.map { it.toAbsolutePath().normalize() }.distinct()
        val underRoots = normalized.filter { candidate -> roots.any { candidate.startsWith(it.toAbsolutePath().normalize()) } }
        return underRoots.singleOrNull() ?: normalized.singleOrNull()?.takeIf { underRoots.isEmpty() }
    }
}
