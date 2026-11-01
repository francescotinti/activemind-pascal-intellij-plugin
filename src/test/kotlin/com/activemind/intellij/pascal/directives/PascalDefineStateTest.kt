package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.directives.PascalDefineState.DEFINED
import com.activemind.intellij.pascal.directives.PascalDefineState.UNDEFINED
import com.activemind.intellij.pascal.directives.PascalDefineState.UNKNOWN
import org.junit.Assert.assertEquals
import org.junit.Test

/** Kleene's strong three-valued logic, which is what lets a library file keep both branches of what it cannot decide. */
class PascalDefineStateTest {

    @Test
    fun notSwapsTheKnownValuesAndKeepsUnknown() {
        assertEquals(UNDEFINED, !DEFINED)
        assertEquals(DEFINED, !UNDEFINED)
        assertEquals(UNKNOWN, !UNKNOWN)
    }

    @Test
    fun andIsFalseWhenEitherSideIsFalse() {
        assertEquals(DEFINED, DEFINED and DEFINED)
        assertEquals(UNDEFINED, DEFINED and UNDEFINED)
        assertEquals(UNDEFINED, UNKNOWN and UNDEFINED)
        assertEquals(UNKNOWN, UNKNOWN and DEFINED)
        assertEquals(UNKNOWN, UNKNOWN and UNKNOWN)
    }

    @Test
    fun orIsTrueWhenEitherSideIsTrue() {
        assertEquals(DEFINED, UNKNOWN or DEFINED)
        assertEquals(DEFINED, UNDEFINED or DEFINED)
        assertEquals(UNDEFINED, UNDEFINED or UNDEFINED)
        assertEquals(UNKNOWN, UNKNOWN or UNDEFINED)
        assertEquals(UNKNOWN, UNKNOWN or UNKNOWN)
    }

    @Test
    fun xorIsUnknownWheneverASideIsUnknown() {
        assertEquals(DEFINED, DEFINED xor UNDEFINED)
        assertEquals(UNDEFINED, DEFINED xor DEFINED)
        assertEquals(UNKNOWN, DEFINED xor UNKNOWN)
        assertEquals(UNKNOWN, UNKNOWN xor UNDEFINED)
    }

    @Test
    fun ofBoolean() {
        assertEquals(DEFINED, PascalDefineState.of(true))
        assertEquals(UNDEFINED, PascalDefineState.of(false))
    }
}
