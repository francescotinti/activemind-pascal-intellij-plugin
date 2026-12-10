package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.util.toPascalKey

/**
 * What a conditional directive is evaluated against: the symbols known to be defined, the symbols known
 * to be undefined, the numeric macros (`FPC_FULLVERSION` and friends), and how to read a symbol that is
 * in neither set.
 *
 * [strict] is the one decision of product in here. In a unit of the project the user's defines plus the
 * compiler's predefined symbols are the whole truth, and a symbol nobody mentioned is **undefined** —
 * exactly what `fpc` would conclude. In a library file or an include fragment a symbol the configuration
 * does not mention is **unknown**: the RTL tests symbols the compiler sets for itself and symbols other
 * includes define, and a fragment tests what its includer defined. Spending a dead-branch verdict on a
 * guess there would hide real declarations from the indices, which is worse than the over-inclusion the
 * verdict was meant to cure. The plugin greys and un-indexes only what it can prove.
 *
 * Two rules complement the sets, because some families are open-ended: a *prefix* that is always defined
 * (`FPC_HAS_` — the compiler's feature flags, all on for a desktop target) and *patterns* that are always
 * undefined unless listed (`VERx_y`, a version this compiler is not). Order of precedence: defined set,
 * defined prefixes, undefined set, undefined patterns, then [strict] decides.
 *
 * Immutable; the evaluator derives a changed configuration for each `{$DEFINE}` it honours. Symbols are
 * compared through [toPascalKey], never `equals` (§4.3 point 8).
 */
class PascalConditionalConfiguration private constructor(
    private val defined: Set<String>,
    private val undefined: Set<String>,
    private val numeric: Map<String, Long>,
    private val definedPrefixes: Set<String>,
    private val undefinedPatterns: List<Regex>,
    val strict: Boolean,
    /**
     * The compiler reads only `IFDEF`, `IFNDEF`, `ELSE`, `ENDIF`, `DEFINE` and `UNDEF`, in braces; any other
     * directive is not one — Blaise ([BlaiseDirectives], measured on 0.16.2).
     */
    val symbolConditionalsOnly: Boolean = false,
) {

    fun stateOf(symbol: String): PascalDefineState {
        val key = symbol.toPascalKey()
        return when {
            key in defined -> PascalDefineState.DEFINED
            definedPrefixes.any { key.startsWith(it) } -> PascalDefineState.DEFINED
            key in undefined -> PascalDefineState.UNDEFINED
            undefinedPatterns.any { it.matches(key) } -> PascalDefineState.UNDEFINED
            strict -> PascalDefineState.UNDEFINED
            else -> PascalDefineState.UNKNOWN
        }
    }

    /** The value of a numeric macro such as `FPC_FULLVERSION`, or null when the name is not one. */
    fun numericValueOf(name: String): Long? = numeric[name.toPascalKey()]

    fun withDefined(symbol: String): PascalConditionalConfiguration {
        val key = symbol.toPascalKey()
        return copy(defined = defined + key, undefined = undefined - key)
    }

    fun withUndefined(symbol: String): PascalConditionalConfiguration {
        val key = symbol.toPascalKey()
        return copy(defined = defined - key, undefined = undefined + key)
    }

    /**
     * Forgets what is known about [symbol]: what a `{$DEFINE}` under an undecidable condition does to it.
     * A symbol the prefix rule covers stays defined, because the rule is not about this file.
     */
    fun withUnknown(symbol: String): PascalConditionalConfiguration {
        val key = symbol.toPascalKey()
        return copy(defined = defined - key, undefined = undefined - key)
    }

    private fun copy(defined: Set<String> = this.defined, undefined: Set<String> = this.undefined) =
        PascalConditionalConfiguration(defined, undefined, numeric, definedPrefixes, undefinedPatterns, strict, symbolConditionalsOnly)

    override fun toString(): String =
        "PascalConditionalConfiguration(strict=$strict, defined=$defined, undefined=$undefined, numeric=$numeric, " +
            "definedPrefixes=$definedPrefixes, undefinedPatterns=${undefinedPatterns.map { it.pattern }})"

    companion object {
        fun of(
            defined: Set<String> = emptySet(),
            undefined: Set<String> = emptySet(),
            numeric: Map<String, Long> = emptyMap(),
            definedPrefixes: Set<String> = emptySet(),
            undefinedPatterns: List<Regex> = emptyList(),
            strict: Boolean,
            symbolConditionalsOnly: Boolean = false,
        ): PascalConditionalConfiguration {
            val definedKeys = defined.map { it.toPascalKey() }.toSet()
            return PascalConditionalConfiguration(
                definedKeys,
                undefined.map { it.toPascalKey() }.toSet() - definedKeys,
                numeric.mapKeys { it.key.toPascalKey() },
                definedPrefixes.map { it.toPascalKey() }.toSet(),
                undefinedPatterns,
                strict,
                symbolConditionalsOnly,
            )
        }

        /** A project unit: what is not defined is undefined. */
        fun strict(defines: Set<String>): PascalConditionalConfiguration = of(defined = defines, strict = true)

        /** A library file or a fragment: what is not mentioned is unknown. */
        fun lenient(defines: Set<String>): PascalConditionalConfiguration = of(defined = defines, strict = false)
    }
}
