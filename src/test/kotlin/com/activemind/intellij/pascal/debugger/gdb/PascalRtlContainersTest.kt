package com.activemind.intellij.pascal.debugger.gdb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The container rules (1.44.0), as measured on GDB 18.1 / fpc 3.2.3 (`cont.pas`, `cont2.pas`). */
class PascalRtlContainersTest {

    @Test
    fun theKnownClassesAndTheirPaths() {
        val list = PascalRtlContainers.of("TStringList")!!
        assertEquals(PascalRtlContainers.Kind.STRINGS, list.kind)
        assertEquals("SL^.FCOUNT", PascalRtlContainers.countExpression(PascalRtlContainers.base("SL", "TSTRINGLIST", list), list))
        assertEquals("SL^.FLIST^[2]", PascalRtlContainers.elementExpression("SL^", list, 2))
        val objects = PascalRtlContainers.of("TOBJECTLIST")!!
        assertEquals(PascalRtlContainers.Kind.OBJECTS, objects.kind)
        assertEquals("OL^.FLIST^.FCOUNT", PascalRtlContainers.countExpression("OL^", objects))
        assertEquals("OL^.FLIST^.FLIST^[0]", PascalRtlContainers.elementExpression("OL^", objects, 0))
        assertEquals("FL^.FLIST^[1]", PascalRtlContainers.elementExpression("FL^", PascalRtlContainers.of("TFPLIST")!!, 1))
        assertEquals(PascalRtlContainers.Kind.OBJECTS, PascalRtlContainers.of("TFPObjectList")!!.kind)
        assertEquals(PascalRtlContainers.Kind.POINTERS, PascalRtlContainers.of("TLIST")!!.kind)
        assertNull(PascalRtlContainers.of("TANAGRAFICA"))
        assertNull(PascalRtlContainers.of(null))
    }

    @Test
    fun aVariableDeclaredTStringsIsCastToItsRunTimeClass() {
        assertTrue(PascalRtlContainers.mayBeDynamic("TSTRINGS"))
        assertFalse(PascalRtlContainers.mayBeDynamic("TSTRINGLIST"))
        val list = PascalRtlContainers.of("TSTRINGLIST")!!
        assertEquals("^TSTRINGLIST(S)^", PascalRtlContainers.base("S", "TSTRINGS", list))
        assertEquals("^TSTRINGLIST(S)^.FCOUNT", PascalRtlContainers.countExpression(PascalRtlContainers.base("S", "TSTRINGS", list), list))
    }

    @Test
    fun theTextOfAStringItemComesOutOfThePrintedRecord() {
        assertEquals("alpha", PascalRtlContainers.stringItemText("{FSTRING = 0x496018 'alpha\\000', FOBJECT = 0x0}"))
        assertEquals("", PascalRtlContainers.stringItemText("{FSTRING = 0x0, FOBJECT = 0x0}"))
        assertEquals("a, b", PascalRtlContainers.stringItemText("{FSTRING = 0x1 'a, b\\000', FOBJECT = 0x7ffff7f97340}"))
        assertNull(PascalRtlContainers.stringItemText("{...}"))
        assertFalse(PascalRtlContainers.stringItemHasObject("{FSTRING = 0x496018 'alpha\\000', FOBJECT = 0x0}"))
        assertTrue(PascalRtlContainers.stringItemHasObject("{FSTRING = 0x496018 'gamma\\000', FOBJECT = 0x2a}"))
    }
}
