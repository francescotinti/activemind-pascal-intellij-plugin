package com.activemind.intellij.pascal.toolchain

/**
 * Severity of a Free Pascal diagnostic (CLAUDE.md §0-bis point 6, §15.8).
 *
 * These five are the ones fpc actually emits with a `Word:` prefix, verified against 3.2.3. `INFO` and
 * `UNKNOWN` from the original sketch are deliberately absent: nothing produces them, and an unused
 * severity invites code that pretends to handle a case that cannot occur.
 */
enum class PascalSeverity {
    FATAL,
    ERROR,
    WARNING,
    NOTE,
    HINT,
    ;

    /** Whether a build carrying this diagnostic has failed. */
    val isFailure: Boolean get() = this == FATAL || this == ERROR

    companion object {
        private val BY_NAME = entries.associateBy { it.name.lowercase() }

        fun fromPrefix(word: String): PascalSeverity? = BY_NAME[word.lowercase()]
    }
}

/**
 * One diagnostic line.
 *
 * [file], [line] and [column] are all optional because fpc emits three different shapes — with
 * `(line,col)`, with `(line)` alone, and with no position at all (`Fatal: Compilation aborted`). A
 * message with no position is still worth showing; it simply is not navigable.
 *
 * [rawLine] is kept so the console can display exactly what the compiler said, rather than a
 * reconstruction that might differ.
 */
data class PascalCompilerMessage(
    val severity: PascalSeverity,
    val file: String?,
    val line: Int?,
    val column: Int?,
    val message: String,
    val rawLine: String,
    /**
     * The unit or program a compiler blamed when it named no file: Blaise does that for everything it
     * finds after parsing (ADR-0004). Free Pascal always names the file, so this stays null for it.
     */
    val unit: String? = null,
) {
    val isNavigable: Boolean get() = file != null && line != null
}
