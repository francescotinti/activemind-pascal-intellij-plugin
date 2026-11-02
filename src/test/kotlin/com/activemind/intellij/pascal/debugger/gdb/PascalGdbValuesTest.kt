package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Every raw value here was printed by GDB 18.1 for an `fpc -g -gw3 -O-` program (1.37.0). */
class PascalGdbValuesTest {

    @Test
    fun anAnsiStringLosesItsAddressAndTerminator() {
        assertEquals("Rex", PascalGdbValues.cleanString("""0x491088 'Rex\000'"""))
        assertEquals("tick 100000000", PascalGdbValues.cleanString("""0x7ffff7f97218 'tick 100000000\000'"""))
        assertEquals("", PascalGdbValues.cleanString("0x0"))
    }

    @Test
    fun aShortStringIsJustUnquoted() {
        assertEquals("short", PascalGdbValues.cleanString("'short'"))
    }

    @Test
    fun anythingElseIsNotAString() {
        assertNull(PascalGdbValues.cleanString("20"))
        assertNull(PascalGdbValues.cleanString("{X = 3, Y = 4}"))
        assertNull(PascalGdbValues.cleanString("0x7ffff7fef140"))
    }

    @Test
    fun classificationByTypeAndShape() {
        assertEquals(Kind.Str("Rex"), PascalGdbValues.classify("ANSISTRING", """0x491088 'Rex\000'"""))
        assertEquals(Kind.Str(""), PascalGdbValues.classify("ANSISTRING", "0x0"))
        assertEquals(Kind.Str("short"), PascalGdbValues.classify("SHORTSTRING", "'short'"))
        assertEquals(Kind.Number("20"), PascalGdbValues.classify("LONGINT", "20"))
        assertEquals(Kind.Number("1.5"), PascalGdbValues.classify("DOUBLE", "1.5"))
        assertEquals(Kind.Number("-3"), PascalGdbValues.classify("INT64", "-3"))
        assertEquals(Kind.Plain("true", "BOOLEAN"), PascalGdbValues.classify("BOOLEAN", "true"))
        assertEquals(Kind.Plain("DUPIGNORE", "TDUPLICATES"), PascalGdbValues.classify("TDUPLICATES", "DUPIGNORE"))
        assertEquals(Kind.Plain("{X = 3, Y = 4}", "TPOINT"), PascalGdbValues.classify("TPOINT", "{X = 3, Y = 4}"))
        assertEquals(Kind.Plain("{10, 20, 30}", "array of LONGINT"), PascalGdbValues.classify("array of LONGINT", "{10, 20, 30}"))
        // A class instance stays a pointer with its type beside it: the type is the information.
        assertEquals(Kind.Plain("0x7ffff7fef140", "TANIMAL"), PascalGdbValues.classify("TANIMAL", "0x7ffff7fef140"))
    }

    /** A pointer to a string buffer without a string type still reads as a string: GDB only prints that shape for text. */
    @Test
    fun anAddressedStringWithoutATypeIsStillAString() {
        assertEquals(Kind.Str("Rex"), PascalGdbValues.classify(null, """0x491088 'Rex\000'"""))
    }

    @Test
    fun displayNamesFollowTheSource() {
        assertEquals("Self", PascalGdbValues.displayName("this"))
        assertEquals("Result", PascalGdbValues.displayName("RESULT"))
        assertEquals("Result", PascalGdbValues.displayName("Result"))
        assertEquals("I", PascalGdbValues.displayName("I"))
        assertEquals("Values", PascalGdbValues.displayName("Values"))
    }

    @Test
    fun synthesisedVariablesAreHidden() {
        val variables = listOf(
            GdbVariable("Values", true, "array of LONGINT", null),
            GdbVariable("\$highVALUES", true, "INT64", "2"),
            GdbVariable("\$result", false, "LONGINT", "0"),
            GdbVariable("SUM", false, "LONGINT", "0"),
            GdbVariable("RESULT", false, "LONGINT", "0"),
            GdbVariable("I", false, "LONGINT", "0"),
        )
        assertEquals(
            listOf("Values", "RESULT", "I"),
            PascalGdbValues.visibleVariables(variables, "Sum").map { it.name },
        )
    }

    /** A local that happens to share the routine's name is kept when there is no RESULT to pair it with. */
    @Test
    fun theFunctionAliasIsDroppedOnlyNextToResult() {
        val variables = listOf(GdbVariable("SUM", false, "LONGINT", "0"), GdbVariable("I", false, "LONGINT", "0"))
        assertEquals(listOf("SUM", "I"), PascalGdbValues.visibleVariables(variables, "Sum").map { it.name })
        assertEquals(listOf("SUM", "I"), PascalGdbValues.visibleVariables(variables, "\$main").map { it.name })
    }
}
