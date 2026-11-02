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

    /** The shape of a value as `-var-create` describes it: what expands, what is a leaf (1.39.0). */
    enum class Shape { SCALAR, STRING, NIL_OBJECT, OBJECT, RECORD, ARRAY, SET }

    private val ARRAY_TYPE = Regex("""^array \[.*$""")
    /** `String[N]` without `{$H+}`: a `CHAR` array to GDB, text to the user. */
    private val CHAR_ARRAY_TYPE = Regex("""^array \[.*\] of (CHAR|ANSICHAR|WIDECHAR)$""", RegexOption.IGNORE_CASE)
    private val COUNT_VALUE = Regex("""^\[\d+\]$""")
    private val POINTER_VALUE = Regex("""^0x[0-9a-fA-F]+$""")

    fun shapeOf(info: GdbValueInfo): Shape {
        val type = info.type.orEmpty()
        val value = info.value.orEmpty()
        return when {
            type.uppercase() in STRING_TYPES || CHAR_ARRAY_TYPE.matches(type) -> Shape.STRING
            POINTER_VALUE.matches(value) && info.numChildren > 0 -> if (value == "0x0") Shape.NIL_OBJECT else Shape.OBJECT
            ARRAY_TYPE.matches(type) || (COUNT_VALUE.matches(value) && info.numChildren > 0) -> Shape.ARRAY
            value == "{...}" -> Shape.RECORD
            value.startsWith("[") && info.numChildren == 0 -> Shape.SET
            info.numChildren > 0 -> Shape.RECORD
            else -> Shape.SCALAR
        }
    }

    /** What to print for a value of [shape]; [evaluated] is `-data-evaluate-expression`'s text when it was asked. */
    fun summary(shape: Shape, info: GdbValueInfo, evaluated: String?): Kind = when (shape) {
        Shape.NIL_OBJECT -> Kind.Plain("nil", info.type)
        Shape.OBJECT -> Kind.Plain("${info.type ?: "object"} @ ${info.value}", info.type)
        Shape.RECORD, Shape.ARRAY -> Kind.Plain(evaluated ?: info.value ?: "", info.type)
        // A ShortString is `{...}` to a variable object and `'text'` to -data-evaluate-expression: the
        // evaluated text wins whenever the variable object's value is not a string literal (1.39.1).
        Shape.STRING -> Kind.Str(
            cleanString(info.value.orEmpty())
                ?: evaluated?.let { cleanString(it) ?: it }
                ?: info.value.orEmpty(),
        )
        Shape.SET, Shape.SCALAR -> classify(info.type, info.value.orEmpty())
    }

    fun expands(shape: Shape): Boolean = shape == Shape.OBJECT || shape == Shape.RECORD || shape == Shape.ARRAY

    /** Whether showing [info] needs `-data-evaluate-expression` besides what `-var-create` said. */
    fun needsEvaluation(shape: Shape, info: GdbValueInfo): Boolean = when (shape) {
        Shape.RECORD, Shape.ARRAY -> true
        Shape.STRING -> cleanString(info.value.orEmpty()) == null
        else -> false
    }

    /** A value that can be shown as it arrived, without asking GDB anything more. */
    fun isSettledLeaf(info: GdbValueInfo): Boolean {
        if (info.value == null) return false
        val shape = shapeOf(info)
        return !expands(shape) && !needsEvaluation(shape, info)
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
