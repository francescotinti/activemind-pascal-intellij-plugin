package com.activemind.intellij.pascal.toolchain

import com.google.gson.JsonObject
import com.google.gson.JsonParser
import java.nio.file.Path

/**
 * Reads what `blaise --diagnostics=json` prints: one object per line on stdout (ADR-0004). Platform-free.
 *
 * Measured on 0.16.2: `{"severity","kind","message","line","col"}` plus **either** `"file"` (a parse
 * error) **or** `"unit"` (everything found later — the unit's or the program's declared name, not a file),
 * or neither (`kind: unit`, a `uses` entry not found). The text form says the same in prose
 * (`Semantic error: … at line 6 col 20 in Hello`) and is not parsed: the JSON is asked for on every build.
 *
 * Another program's output: a line is bounded, parsed by a JSON parser, and a field of the wrong shape is
 * dropped rather than trusted.
 */
object BlaiseDiagnostics {

    const val MAX_LINE_LENGTH = 16 * 1024

    fun parse(line: String): PascalCompilerMessage? {
        val trimmed = line.trim()
        if (!trimmed.startsWith("{") || trimmed.length > MAX_LINE_LENGTH) return null
        val json = runCatching { JsonParser.parseString(trimmed) }.getOrNull()?.takeIf { it.isJsonObject }?.asJsonObject
            ?: return null
        val severity = json.string("severity")?.let(PascalSeverity::fromPrefix) ?: return null
        val text = json.string("message") ?: return null
        return PascalCompilerMessage(
            severity = severity,
            file = json.string("file"),
            line = json.int("line"),
            column = json.int("col"),
            message = text,
            rawLine = line,
            unit = json.string("unit"),
        )
    }

    /**
     * The same two diagnostics in the prose Blaise writes without `--diagnostics=json` — which is how a
     * build tool that runs it shows them (PasBuild 1.11.1, measured):
     * `Semantic error: Undeclared identifier 'M' at line 6 col 20 in Hello` names the unit or program,
     * `Parse error: Expected ')' but got ';' at line 3 col 12 in Parse.pas` names the file.
     */
    fun parseText(line: String): PascalCompilerMessage? {
        val match = PROSE.matchEntire(line.trim().takeIf { it.length <= MAX_LINE_LENGTH } ?: return null) ?: return null
        val (kind, text, lineNumber, column, where) = match.destructured
        val isFile = kind.equals("Parse", ignoreCase = true)
        return PascalCompilerMessage(
            severity = PascalSeverity.ERROR,
            file = where.trim().takeIf { isFile },
            line = lineNumber.toIntOrNull(),
            column = column.toIntOrNull(),
            message = text.trim(),
            rawLine = line,
            unit = where.trim().takeIf { !isFile },
        )
    }

    /** Greedy on the text, so that an ` at line ` inside the message does not end it early. */
    private val PROSE = Regex("""^(Semantic|Parse) error: (.+) at line (\d+) col (\d+) in (\S.*)$""")

    /**
     * The message as `file(line,col) Severity: text`, the shape Free Pascal writes and the console filter
     * reads. A unit [fileOfUnit] cannot place stays in the text, with its position: said, not clickable.
     */
    fun describe(message: PascalCompilerMessage, fileOfUnit: (String) -> Path?): String {
        val severity = message.severity.name.lowercase().replaceFirstChar(Char::uppercase)
        val file = message.file ?: message.unit?.let(fileOfUnit)?.toString()
        val line = message.line
        if (file != null && line != null) {
            val position = if (message.column != null) "$line,${message.column}" else "$line"
            return "$file($position) $severity: ${message.message}"
        }
        val where = listOfNotNull(
            message.unit ?: file,
            line?.let { "line $it" },
            message.column?.takeIf { line != null }?.let { "column $it" },
        )
        return "$severity: ${message.message}" + if (where.isEmpty()) "" else where.joinToString(", ", " (", ")")
    }

    private fun JsonObject.string(name: String): String? =
        get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isString }?.asString?.trim()?.takeIf { it.isNotEmpty() }

    private fun JsonObject.int(name: String): Int? {
        val number = get(name)?.takeIf { it.isJsonPrimitive && it.asJsonPrimitive.isNumber }?.asBigDecimal ?: return null
        return runCatching { number.intValueExact() }.getOrNull()?.takeIf { it > 0 }
    }
}
