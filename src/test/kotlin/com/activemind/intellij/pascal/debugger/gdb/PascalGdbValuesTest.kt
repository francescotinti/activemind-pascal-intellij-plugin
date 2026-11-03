package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues.Kind
import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues.Shape
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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

    /** Shapes as `-var-create` printed them on GDB 18.1 (1.39.0). */
    @Test
    fun shapesOfWhatVarCreatePrints() {
        assertEquals(Shape.RECORD, PascalGdbValues.shapeOf(GdbValueInfo("{...}", "TPoint", 2)))
        assertEquals(Shape.OBJECT, PascalGdbValues.shapeOf(GdbValueInfo("0x7ffff7f97340", "TAnimal", 5)))
        assertEquals(Shape.NIL_OBJECT, PascalGdbValues.shapeOf(GdbValueInfo("0x0", "TAnimal", 5)))
        assertEquals(Shape.OBJECT, PascalGdbValues.shapeOf(GdbValueInfo("0x4db040", "PPoint", 2)))
        assertEquals(Shape.ARRAY, PascalGdbValues.shapeOf(GdbValueInfo("[3]", "array [0..2] of LONGINT", 3)))
        assertEquals(Shape.ARRAY, PascalGdbValues.shapeOf(GdbValueInfo("[134217728]", "TSTRINGITEMLIST", 134217728)))
        assertEquals(Shape.STRING, PascalGdbValues.shapeOf(GdbValueInfo("0x491018 'hello\\000'", "ANSISTRING", 1)))
        assertEquals(Shape.SET, PascalGdbValues.shapeOf(GdbValueInfo("[clRed]", "TFlags", 0)))
        assertEquals(Shape.SCALAR, PascalGdbValues.shapeOf(GdbValueInfo("clGreen", "TColor", 0)))
        assertEquals(Shape.SCALAR, PascalGdbValues.shapeOf(GdbValueInfo("4", "LONGINT", 0)))
        assertEquals(Shape.SCALAR, PascalGdbValues.shapeOf(GdbValueInfo("0x4a8d30", "POINTER", 0)))
    }

    /**
     * The 1.39.0 regression: a `String` without `{$H+}` is a ShortString, `{...}` to a variable object and
     * `'20100'` to -data-evaluate-expression. `String[3]` is a CHAR array to GDB, `'MI'` when evaluated.
     */
    @Test
    fun aShortStringIsAStringThatNeedsEvaluating() {
        val short = GdbValueInfo("{...}", "SHORTSTRING", 2)
        val sized = GdbValueInfo("[2]", "array [1..2] of CHAR", 2)
        val ansi = GdbValueInfo("0x424050 'long\\000'", "ANSISTRING", 1)
        assertEquals(Shape.STRING, PascalGdbValues.shapeOf(short))
        assertEquals(Shape.STRING, PascalGdbValues.shapeOf(sized))
        assertTrue(PascalGdbValues.needsEvaluation(Shape.STRING, short))
        assertTrue(PascalGdbValues.needsEvaluation(Shape.STRING, sized))
        assertFalse(PascalGdbValues.needsEvaluation(Shape.STRING, ansi))
        assertFalse(PascalGdbValues.isSettledLeaf(short))
        assertTrue(PascalGdbValues.isSettledLeaf(ansi))
        assertTrue(PascalGdbValues.isSettledLeaf(GdbValueInfo("4", "LONGINT", 0)))
        assertFalse(PascalGdbValues.isSettledLeaf(GdbValueInfo("{...}", "TPoint", 2)))
        assertFalse(PascalGdbValues.isSettledLeaf(GdbValueInfo(null, "TPoint", 2)))
        assertEquals(Kind.Str("20100"), PascalGdbValues.summary(Shape.STRING, short, "'20100'"))
        assertEquals(Kind.Str("MI"), PascalGdbValues.summary(Shape.STRING, sized, "'MI'"))
        assertEquals(Kind.Str("long"), PascalGdbValues.summary(Shape.STRING, ansi, null))
        assertFalse(PascalGdbValues.expands(PascalGdbValues.shapeOf(sized)))
    }

    @Test
    fun summariesAndWhatExpands() {
        assertEquals(Kind.Plain("TAnimal @ 0x7ffff7f97340", "TAnimal"), PascalGdbValues.summary(Shape.OBJECT, GdbValueInfo("0x7ffff7f97340", "TAnimal", 5), null))
        assertEquals(Kind.Plain("nil", "TAnimal"), PascalGdbValues.summary(Shape.NIL_OBJECT, GdbValueInfo("0x0", "TAnimal", 5), null))
        assertEquals(Kind.Plain("{X = 3, Y = 4}", "TPoint"), PascalGdbValues.summary(Shape.RECORD, GdbValueInfo("{...}", "TPoint", 2), "{X = 3, Y = 4}"))
        assertEquals(Kind.Plain("[3]", "array [0..2] of LONGINT"), PascalGdbValues.summary(Shape.ARRAY, GdbValueInfo("[3]", "array [0..2] of LONGINT", 3), null))
        assertEquals(Kind.Str("hello"), PascalGdbValues.summary(Shape.STRING, GdbValueInfo("0x491018 'hello\\000'", "ANSISTRING", 1), null))
        assertEquals(Kind.Plain("[clRed]", "TFlags"), PascalGdbValues.summary(Shape.SET, GdbValueInfo("[clRed]", "TFlags", 0), null))
        assertTrue(PascalGdbValues.expands(Shape.OBJECT))
        assertTrue(PascalGdbValues.expands(Shape.RECORD))
        assertTrue(PascalGdbValues.expands(Shape.ARRAY))
        assertFalse(PascalGdbValues.expands(Shape.STRING))
        assertFalse(PascalGdbValues.expands(Shape.NIL_OBJECT))
        assertFalse(PascalGdbValues.expands(Shape.SET))
    }

    /** A local that happens to share the routine's name is kept when there is no RESULT to pair it with. */
    @Test
    fun theFunctionAliasIsDroppedOnlyNextToResult() {
        val variables = listOf(GdbVariable("SUM", false, "LONGINT", "0"), GdbVariable("I", false, "LONGINT", "0"))
        assertEquals(listOf("SUM", "I"), PascalGdbValues.visibleVariables(variables, "Sum").map { it.name })
        assertEquals(listOf("SUM", "I"), PascalGdbValues.visibleVariables(variables, "\$main").map { it.name })
    }

    @Test
    fun aDateTimeIsADateAndATimeSinceTheDelphiEpoch() {
        assertEquals(Kind.Plain("2026-11-03 10:30:15", "TDATETIME"), PascalGdbValues.classify("TDATETIME", "46329.437673611108"))
        assertEquals(Kind.Plain("2000-01-02", "TDATE"), PascalGdbValues.classify("TDATE", "36527"))
        assertEquals(Kind.Plain("10:30:15", "TTIME"), PascalGdbValues.classify("TTIME", "0.437673611108"))
        assertEquals("1899-12-30 00:00:00", PascalGdbValues.formatDateTime(0.0, date = true, time = true))
        assertEquals("1899-12-29 12:00:00", PascalGdbValues.formatDateTime(-1.5, date = true, time = true))
        assertEquals("a Double that is no date stays a number", Kind.Number("1.5"), PascalGdbValues.classify("DOUBLE", "1.5"))
    }

    @Test
    fun aCurrencyIsScaledByTenThousand() {
        assertEquals(Kind.Number("12.3456"), PascalGdbValues.classify("CURRENCY", "123456"))
        assertEquals(Kind.Number("5"), PascalGdbValues.classify("CURRENCY", "50000"))
        assertEquals(Kind.Number("-0.0005"), PascalGdbValues.classify("CURRENCY", "-5"))
        assertEquals(Kind.Number("0"), PascalGdbValues.classify("CURRENCY", "0"))
    }

    @Test
    fun aStringItemRecordIsSummarisedAsItsText() {
        val item = GdbValueInfo("{...}", "TSTRINGITEM", 2)
        assertEquals(PascalGdbValues.Shape.RECORD, PascalGdbValues.shapeOf(item))
        assertEquals(Kind.Str("alpha"), PascalGdbValues.summary(PascalGdbValues.Shape.RECORD, item, "{FSTRING = 0x496018 'alpha\\000', FOBJECT = 0x0}"))
        assertEquals("any other record is printed as it is", Kind.Plain("{X = 1}", "TPOINT"), PascalGdbValues.summary(PascalGdbValues.Shape.RECORD, GdbValueInfo("{...}", "TPOINT", 1), "{X = 1}"))
    }
}
