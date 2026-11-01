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
 * Immutable; the evaluator derives a changed configuration for each `{$DEFINE}` it honours. Symbols are
 * compared through [toPascalKey], never `equals` (§4.3 point 8).
 */
class PascalConditionalConfiguration private constructor(
    private val defined: Set<String>,
    private val undefined: Set<String>,
    private val numeric: Map<String, Long>,
    val strict: Boolean,
) {

    fun stateOf(symbol: String): PascalDefineState {
        val key = symbol.toPascalKey()
        return when {
            key in defined -> PascalDefineState.DEFINED
            key in undefined -> PascalDefineState.UNDEFINED
            strict -> PascalDefineState.UNDEFINED
            else -> PascalDefineState.UNKNOWN
        }
    }

    /** The value of a numeric macro such as `FPC_FULLVERSION`, or null when the name is not one. */
    fun numericValueOf(name: String): Long? = numeric[name.toPascalKey()]

    fun withDefined(symbol: String): PascalConditionalConfiguration {
        val key = symbol.toPascalKey()
        return PascalConditionalConfiguration(defined + key, undefined - key, numeric, strict)
    }

    fun withUndefined(symbol: String): PascalConditionalConfiguration {
        val key = symbol.toPascalKey()
        return PascalConditionalConfiguration(defined - key, undefined + key, numeric, strict)
    }

    /** Forgets what is known about [symbol]: what a `{$DEFINE}` under an undecidable condition does to it. */
    fun withUnknown(symbol: String): PascalConditionalConfiguration {
        val key = symbol.toPascalKey()
        return PascalConditionalConfiguration(defined - key, undefined - key, numeric, strict)
    }

    override fun toString(): String =
        "PascalConditionalConfiguration(strict=$strict, defined=$defined, undefined=$undefined, numeric=$numeric)"

    companion object {
        fun of(
            defined: Set<String> = emptySet(),
            undefined: Set<String> = emptySet(),
            numeric: Map<String, Long> = emptyMap(),
            strict: Boolean,
        ): PascalConditionalConfiguration {
            val definedKeys = defined.map { it.toPascalKey() }.toSet()
            return PascalConditionalConfiguration(
                definedKeys,
                undefined.map { it.toPascalKey() }.toSet() - definedKeys,
                numeric.mapKeys { it.key.toPascalKey() },
                strict,
            )
        }

        /** A project unit: what is not defined is undefined. */
        fun strict(defines: Set<String>): PascalConditionalConfiguration = of(defined = defines, strict = true)

        /** A library file or a fragment: what is not mentioned is unknown. */
        fun lenient(defines: Set<String>): PascalConditionalConfiguration = of(defined = defines, strict = false)
    }
}
