package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.toolchain.BlaiseDiagnostics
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
 *
 * With Blaise 0.16.2 the line is Blaise's prose, `[ERROR]   Semantic error: … at line 4 col 34 in Main`,
 * which names a unit or program rather than a file: that is looked up as a unit.
 */
object PasBuildDiagnostics {

    /**
     * @param offset where the compiler's own text starts in the line, after PasBuild's tag.
     * @param linkStart,linkEnd the words of the line that say *where*: fpc's `File.pas(8,17)`, Blaise's
     *   `line 4 col 34 in Main`.
     */
    data class Located(val message: PascalCompilerMessage, val offset: Int, val linkStart: Int, val linkEnd: Int)

    private val PREFIX = Regex("""^\[(?:ERROR|WARNING|WARN|INFO|DEBUG)]\s+""")

    fun parse(line: String): Located? {
        val offset = PREFIX.find(line)?.range?.last?.plus(1) ?: 0
        val text = line.substring(offset).trimEnd('\n', '\r')

        PascalCompilerOutputParser.parse(text)?.takeIf { it.isNavigable }?.let { message ->
            val open = line.indexOf('(', offset)
            val close = line.indexOf(')', open + 1).takeIf { open >= 0 && it > 0 } ?: return null
            return Located(message, offset, offset, close + 1)
        }
        // Blaise, run by PasBuild, writes prose and may name a unit instead of a file (ADR-0004).
        BlaiseDiagnostics.parseText(text)?.let { message ->
            val start = line.lastIndexOf(" at line ").takeIf { it >= offset } ?: return null
            return Located(message, offset, start + " at ".length, offset + text.trimEnd().length)
        }
        return null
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
