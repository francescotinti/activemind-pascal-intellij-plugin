package com.activemind.intellij.pascal.debugger.gdb

/**
 * What GDB says about fpc's variables, made presentable (1.37.0).
 *
 * Pure text rules, measured on GDB 18.1 reading `fpc -g -gw3` DWARF 3 (`docs/HISTORY.md`, 1.37.0):
 *
 * - an `ANSISTRING` prints as `0x491088 'Rex\000'` — the heap address, the text and the terminator, which
 *   GDB shows because fpc's strings are zero-terminated under the hood; `0x0` is the empty string;
 * - a `SHORTSTRING` prints as `'short'`;
 * - the locals list carries names the compiler made up: `$highVALUES` for an open array's bound, `$result`,
 *   and an upper-cased alias of the function's own name next to `RESULT` (`SUM` in `Sum`);
 * - `Self` is called `this` in the DWARF, and some names arrive upper-cased (`RESULT`, `I`).
 *
 * Nothing here is platform code: the presentation classes are chosen by the caller from [Kind].
 */
object PascalGdbValues {

    sealed interface Kind {
        data class Str(val text: String) : Kind
        data class Number(val text: String) : Kind

        /** Everything else, shown as GDB prints it, with the type beside it when known. */
        data class Plain(val text: String, val type: String?) : Kind
    }

    private val ADDRESSED_STRING = Regex("""^0x[0-9a-fA-F]+ '(.*)'$""", RegexOption.DOT_MATCHES_ALL)
    private val QUOTED_STRING = Regex("""^'(.*)'$""", RegexOption.DOT_MATCHES_ALL)
    private val TRAILING_TERMINATORS = Regex("""(\\000)+$""")
    private val NUMBER = Regex("""^-?\d+(\.\d+)?([eE][-+]?\d+)?$""")
    private val STRING_TYPES = setOf("ANSISTRING", "SHORTSTRING", "UNICODESTRING", "WIDESTRING")

    /** Drops the compiler's synthesised names; keeps everything the user wrote. */
    fun visibleVariables(variables: List<GdbVariable>, frameFunction: String?): List<GdbVariable> {
        val hasResult = variables.any { it.name.equals("RESULT", ignoreCase = true) }
        val functionAlias = frameFunction?.takeIf { hasResult }
        return variables.filter { variable ->
            !variable.name.startsWith("$") &&
                !(functionAlias != null && variable.name.equals(functionAlias, ignoreCase = true))
        }
    }

    fun displayName(name: String): String = when {
        name == "this" -> "Self"
        name.equals("RESULT", ignoreCase = true) -> "Result"
        else -> name
    }

    /** The text of a string value, or null when [raw] is not one. */
    fun cleanString(raw: String): String? {
        if (raw == "0x0") return ""
        ADDRESSED_STRING.matchEntire(raw)?.let { return it.groupValues[1].replace(TRAILING_TERMINATORS, "") }
        QUOTED_STRING.matchEntire(raw)?.let { return it.groupValues[1] }
        return null
    }

    fun classify(type: String?, raw: String): Kind {
        val isStringType = type?.uppercase() in STRING_TYPES
        if (isStringType || ADDRESSED_STRING.matches(raw)) {
            cleanString(raw)?.let { return Kind.Str(it) }
        }
        if (NUMBER.matches(raw)) return Kind.Number(raw)
        return Kind.Plain(raw, type)
    }
}
