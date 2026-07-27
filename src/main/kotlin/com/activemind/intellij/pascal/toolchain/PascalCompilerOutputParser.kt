package com.activemind.intellij.pascal.toolchain

/**
 * Turns Free Pascal's output into structured diagnostics (CLAUDE.md §15.8).
 *
 * Deliberately pure and IDE-free, so it can be tested against verbatim compiler output without
 * starting a platform. Every pattern here was checked against fpc 3.2.3.
 */
object PascalCompilerOutputParser {

    /**
     * `path(line,col) Severity: text` or `path(line) Severity: text`.
     *
     * The path is matched lazily up to the parenthesised position rather than by a character class,
     * because a real path may contain spaces, drive letters and dots — anything except the `(line`
     * that terminates it.
     */
    private val POSITIONED = Regex("""^(.+?)\((\d+)(?:,(\d+))?\)\s+(\w+):\s*(.*)$""")

    /** `Severity: text` — the summary lines, which carry no position. */
    private val UNPOSITIONED = Regex("""^(\w+):\s*(.*)$""")

    /**
     * Parses one line, or returns null when it is not a diagnostic.
     *
     * Banner and progress lines are rejected by requiring the prefix to be a KNOWN severity: `Target
     * OS: Linux for x86-64` has the exact shape of a diagnostic and would otherwise become a build-view
     * entry.
     */
    fun parse(line: String): PascalCompilerMessage? {
        val trimmed = line.trim()
        if (trimmed.isEmpty()) return null

        POSITIONED.matchEntire(trimmed)?.let { match ->
            val (path, lineNumber, column, severityWord, text) = match.destructured
            val severity = PascalSeverity.fromPrefix(severityWord) ?: return null
            return PascalCompilerMessage(
                severity = severity,
                file = path.trim(),
                line = lineNumber.toIntOrNull(),
                column = column.takeIf { it.isNotEmpty() }?.toIntOrNull(),
                message = text.trim(),
                rawLine = line,
            )
        }

        UNPOSITIONED.matchEntire(trimmed)?.let { match ->
            val severity = PascalSeverity.fromPrefix(match.groupValues[1]) ?: return null
            return PascalCompilerMessage(
                severity = severity,
                file = null,
                line = null,
                column = null,
                message = match.groupValues[2].trim(),
                rawLine = line,
            )
        }
        return null
    }

    /** Parses a whole build's output, dropping everything that is not a diagnostic. */
    fun parseAll(lines: Sequence<String>): List<PascalCompilerMessage> =
        lines.mapNotNull(::parse).toList()
}
