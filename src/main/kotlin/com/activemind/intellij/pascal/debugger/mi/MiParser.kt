package com.activemind.intellij.pascal.debugger.mi

/**
 * Parses one line of GDB/MI output (1.37.0).
 *
 * Hand-written recursive descent, because the grammar is six productions and the platform bundles no MI
 * library. The dispatch on the first character is a regex; the value grammar is a cursor. Nothing here
 * throws: a malformed tail is returned as what was read plus a [MiValue.Const] of the rest, because a
 * parser that dies on an unexpected record would kill the whole session over a line it could have logged.
 *
 * One subtlety worth its own line: GDB prints an AnsiString as `0x491088 'Rex\000'` and MI then escapes
 * that backslash again, so after the c-string is unescaped the text still contains a *literal* `\000`.
 * That is the value cleaner's business (`PascalGdbValues`), not the parser's.
 */
object MiParser {

    private val RESULT = Regex("""^(\d*)\^(done|running|connected|error|exit)(?:,(.*))?$""", RegexOption.DOT_MATCHES_ALL)
    private val EXEC = Regex("""^(\d*)\*([a-z-]+)(?:,(.*))?$""", RegexOption.DOT_MATCHES_ALL)
    private val NOTIFY = Regex("""^=([a-z-]+)(?:,(.*))?$""", RegexOption.DOT_MATCHES_ALL)
    private val STATUS = Regex("""^\+([a-z-]+)(?:,(.*))?$""", RegexOption.DOT_MATCHES_ALL)
    private val STREAM = Regex("""^([~@&])"(.*)"$""", RegexOption.DOT_MATCHES_ALL)
    private val PROMPT = Regex("""^\(gdb\)\s*$""")

    fun parseLine(rawLine: String): MiRecord {
        val line = rawLine.trimEnd('\r', '\n')
        RESULT.matchEntire(line)?.let { m ->
            val resultClass = when (m.groupValues[2]) {
                "done" -> MiResultClass.DONE
                "running" -> MiResultClass.RUNNING
                "connected" -> MiResultClass.CONNECTED
                "error" -> MiResultClass.ERROR
                else -> MiResultClass.EXIT
            }
            return MiRecord.Result(token(m.groupValues[1]), resultClass, parseResults(m.groupValues[3]))
        }
        EXEC.matchEntire(line)?.let { m ->
            return MiRecord.ExecAsync(token(m.groupValues[1]), m.groupValues[2], parseResults(m.groupValues[3]))
        }
        NOTIFY.matchEntire(line)?.let { m ->
            return MiRecord.NotifyAsync(m.groupValues[1], parseResults(m.groupValues[2]))
        }
        STATUS.matchEntire(line)?.let { m ->
            return MiRecord.StatusAsync(m.groupValues[1], parseResults(m.groupValues[2]))
        }
        STREAM.matchEntire(line)?.let { m ->
            val kind = when (m.groupValues[1]) {
                "~" -> MiStreamKind.CONSOLE
                "@" -> MiStreamKind.TARGET
                else -> MiStreamKind.LOG
            }
            return MiRecord.Stream(kind, unescape(m.groupValues[2]))
        }
        if (PROMPT.matches(line)) return MiRecord.Prompt
        return MiRecord.Unparsed(line)
    }

    /** `a="1",b={…}` → tuple. An empty string is the empty tuple. */
    internal fun parseResults(text: String): MiValue.Tuple =
        if (text.isEmpty()) MiValue.Tuple.EMPTY else Cursor(text).results()

    internal fun parseValue(text: String): MiValue = Cursor(text).value()

    private fun token(digits: String): Int? = digits.takeIf { it.isNotEmpty() }?.toIntOrNull()

    /** Resolves the C escapes GDB uses in c-strings. Unknown escapes keep their character. */
    internal fun unescape(text: String): String {
        if (!text.contains('\\')) return text
        val out = StringBuilder(text.length)
        var i = 0
        while (i < text.length) {
            val c = text[i]
            if (c != '\\' || i + 1 >= text.length) {
                out.append(c); i++; continue
            }
            val next = text[i + 1]
            when {
                next == 'n' -> { out.append('\n'); i += 2 }
                next == 'r' -> { out.append('\r'); i += 2 }
                next == 't' -> { out.append('\t'); i += 2 }
                next == '"' -> { out.append('"'); i += 2 }
                next == '\\' -> { out.append('\\'); i += 2 }
                next in '0'..'7' -> {
                    var j = i + 1
                    var code = 0
                    while (j < text.length && j < i + 4 && text[j] in '0'..'7') {
                        code = code * 8 + (text[j] - '0'); j++
                    }
                    out.append(code.toChar()); i = j
                }
                else -> { out.append(next); i += 2 }
            }
        }
        return out.toString()
    }

    private class Cursor(private val text: String) {
        private var pos = 0

        private fun peek(): Char? = if (pos < text.length) text[pos] else null

        fun results(): MiValue.Tuple {
            val list = mutableListOf<MiResult>()
            while (pos < text.length) {
                val result = result() ?: break
                list.add(result)
                if (peek() == ',') pos++ else break
            }
            if (pos < text.length) {
                // Something the grammar did not expect: keep it rather than lose it.
                list.add(MiResult("", MiValue.Const(text.substring(pos))))
                pos = text.length
            }
            return MiValue.Tuple(list)
        }

        private fun result(): MiResult? {
            val name = variable()
            if (name.isEmpty()) return null
            if (peek() != '=') return MiResult(name, MiValue.Const(""))
            pos++
            return MiResult(name, value())
        }

        private fun variable(): String {
            val start = pos
            while (pos < text.length && (text[pos].isLetterOrDigit() || text[pos] == '-' || text[pos] == '_')) pos++
            return text.substring(start, pos)
        }

        fun value(): MiValue = when (peek()) {
            '"' -> cString()
            '{' -> tuple()
            '[' -> list()
            else -> bareConst()
        }

        private fun cString(): MiValue.Const {
            pos++ // opening quote
            val raw = StringBuilder()
            while (pos < text.length) {
                val c = text[pos]
                if (c == '\\' && pos + 1 < text.length) {
                    raw.append(c).append(text[pos + 1]); pos += 2; continue
                }
                if (c == '"') { pos++; return MiValue.Const(unescape(raw.toString())) }
                raw.append(c); pos++
            }
            return MiValue.Const(unescape(raw.toString())) // unterminated: take what there is
        }

        private fun tuple(): MiValue.Tuple {
            pos++ // {
            if (peek() == '}') { pos++; return MiValue.Tuple.EMPTY }
            val list = mutableListOf<MiResult>()
            while (pos < text.length) {
                val result = result() ?: break
                list.add(result)
                if (peek() == ',') { pos++; continue }
                break
            }
            if (peek() == '}') pos++
            return MiValue.Tuple(list)
        }

        private fun list(): MiValue.ListValue {
            pos++ // [
            if (peek() == ']') { pos++; return MiValue.ListValue.EMPTY }
            val values = mutableListOf<MiValue>()
            val results = mutableListOf<MiResult>()
            while (pos < text.length) {
                val mark = pos
                val name = variable()
                if (name.isNotEmpty() && peek() == '=') {
                    pos++
                    results.add(MiResult(name, value()))
                } else {
                    pos = mark
                    values.add(value())
                }
                if (peek() == ',') { pos++; continue }
                break
            }
            if (peek() == ']') pos++
            return MiValue.ListValue(values, results)
        }

        /** A value without quotes should not occur; read it up to the next separator so nothing is lost. */
        private fun bareConst(): MiValue.Const {
            val start = pos
            while (pos < text.length && text[pos] != ',' && text[pos] != '}' && text[pos] != ']') pos++
            return MiValue.Const(text.substring(start, pos))
        }
    }
}
