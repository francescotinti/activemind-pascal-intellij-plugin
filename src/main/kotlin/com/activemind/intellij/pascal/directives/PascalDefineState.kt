package com.activemind.intellij.pascal.directives

/**
 * Whether a conditional symbol is defined, in three values (CLAUDE.md §20.4 phase 3).
 *
 * The third value is the whole point. A file of the FPC RTL tests symbols the compiler sets internally
 * (`FPC_SYSTEM_HAS_MOVE`, `SYSTEMINLINE`, …) and symbols another include defined before it; a fragment
 * tests what its includer defined. The plugin cannot know those, and the two honest answers are not
 * "false" but "unknown" — which must then propagate through `and`, `or` and `not` the way Kleene's strong
 * logic does, so that `defined(MYSTERY) or defined(LINUX)` is still provably true on Linux and
 * `defined(MYSTERY) and not defined(LINUX)` is still provably false.
 */
enum class PascalDefineState {
    DEFINED,
    UNDEFINED,
    UNKNOWN,
    ;

    operator fun not(): PascalDefineState = when (this) {
        DEFINED -> UNDEFINED
        UNDEFINED -> DEFINED
        UNKNOWN -> UNKNOWN
    }

    /** False if either side is false, even when the other is unknown. */
    infix fun and(other: PascalDefineState): PascalDefineState = when {
        this == UNDEFINED || other == UNDEFINED -> UNDEFINED
        this == UNKNOWN || other == UNKNOWN -> UNKNOWN
        else -> DEFINED
    }

    /** True if either side is true, even when the other is unknown. */
    infix fun or(other: PascalDefineState): PascalDefineState = when {
        this == DEFINED || other == DEFINED -> DEFINED
        this == UNKNOWN || other == UNKNOWN -> UNKNOWN
        else -> UNDEFINED
    }

    /** Unknown as soon as a side is unknown: there is no absorbing value for exclusive-or. */
    infix fun xor(other: PascalDefineState): PascalDefineState = when {
        this == UNKNOWN || other == UNKNOWN -> UNKNOWN
        this != other -> DEFINED
        else -> UNDEFINED
    }

    companion object {
        fun of(value: Boolean): PascalDefineState = if (value) DEFINED else UNDEFINED
    }
}
