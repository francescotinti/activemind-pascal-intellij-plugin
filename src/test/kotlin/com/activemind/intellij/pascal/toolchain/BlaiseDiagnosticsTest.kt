package com.activemind.intellij.pascal.toolchain

import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * Reading `--diagnostics=json`. The fixtures are Blaise 0.16.2's own lines (2026-12-07): a semantic error
 * names the **unit or program** (`"unit":"Hello"` for `program Hello` in `Bad.pas`), a parse error names the
 * file, an unresolved `uses` has no position at all.
 */
class BlaiseDiagnosticsTest {

    private val semantic =
        """{"severity":"error","kind":"semantic","message":"Undeclared identifier 'M'","line":6,"col":20,"unit":"Hello"}"""
    private val parse =
        """{"severity":"error","kind":"parse","message":"Expected ')' but got ';'","line":3,"col":12,"file":"/work/bl/Parse.pas"}"""
    private val missing = """{"severity":"error","kind":"unit","message":"Unit 'Nope' not found in search paths"}"""

    @Test
    fun `a semantic error carries the unit, not a file`() {
        val message = BlaiseDiagnostics.parse(semantic)!!

        assertEquals(PascalSeverity.ERROR, message.severity)
        assertEquals("Undeclared identifier 'M'", message.message)
        assertEquals(6, message.line)
        assertEquals(20, message.column)
        assertEquals("Hello", message.unit)
        assertNull(message.file)
    }

    @Test
    fun `a parse error carries the file`() {
        val message = BlaiseDiagnostics.parse(parse)!!

        assertEquals("/work/bl/Parse.pas", message.file)
        assertEquals(3, message.line)
        assertNull(message.unit)
    }

    @Test
    fun `an error with no position is still an error`() {
        val message = BlaiseDiagnostics.parse(missing)!!

        assertEquals(PascalSeverity.ERROR, message.severity)
        assertNull(message.line)
        assertEquals("Error: Unit 'Nope' not found in search paths", BlaiseDiagnostics.describe(message) { null })
    }

    @Test
    fun `what is not one of its objects is not a diagnostic`() {
        assertNull(BlaiseDiagnostics.parse(""))
        assertNull(BlaiseDiagnostics.parse("note: SysUtils.o was built for another target"))
        assertNull(BlaiseDiagnostics.parse("""{"severity":"error"}"""))
        assertNull(BlaiseDiagnostics.parse("""{"severity":"loud","message":"x"}"""))
        assertNull(BlaiseDiagnostics.parse("""{"severity":"error","message":"x" """))
        assertNull(BlaiseDiagnostics.parse("[1]"))
        assertNull(BlaiseDiagnostics.parse("{" + " ".repeat(BlaiseDiagnostics.MAX_LINE_LENGTH) + "}"))
    }

    @Test
    fun `a field of the wrong shape costs the field`() {
        val message = BlaiseDiagnostics.parse("""{"severity":"Warning","message":"m","line":"six","col":2.5,"unit":7}""")!!

        assertEquals(PascalSeverity.WARNING, message.severity)
        assertNull(message.line)
        assertNull(message.column)
        assertNull(message.unit)
    }

    @Test
    fun `a located unit is written the way the console filter reads`() {
        val line = BlaiseDiagnostics.describe(BlaiseDiagnostics.parse(semantic)!!) { unit ->
            Path.of("/work/bl/Bad.pas").takeIf { unit == "Hello" }
        }

        assertEquals("/work/bl/Bad.pas(6,20) Error: Undeclared identifier 'M'", line)
        val read = BlaiseCompilerDriver.parseDiagnostic(line)!!
        assertEquals("/work/bl/Bad.pas", read.file)
        assertEquals(6, read.line)
        assertEquals(20, read.column)
    }

    @Test
    fun `a unit nobody can locate is named in the text`() {
        val line = BlaiseDiagnostics.describe(BlaiseDiagnostics.parse(semantic)!!) { null }

        assertEquals("Error: Undeclared identifier 'M' (Hello, line 6, column 20)", line)
    }

    @Test
    fun `the file of a parse error needs nobody`() {
        val line = BlaiseDiagnostics.describe(BlaiseDiagnostics.parse(parse)!!) { error("not asked") }

        assertEquals("/work/bl/Parse.pas(3,12) Error: Expected ')' but got ';'", line)
    }

    @Test
    fun `the driver reads the compiler's JSON and Free Pascal's driver keeps its lines verbatim`() {
        assertEquals("Hello", BlaiseCompilerDriver.parseDiagnostic(semantic)!!.unit)
        val fpc = FpcCompilerDriver.parseDiagnostic("main.pas(3,5) Error: Identifier not found \"X\"")!!
        assertEquals("main.pas(3,5) Error: Identifier not found \"X\"", FpcCompilerDriver.describe(fpc) { error("not asked") })
    }
}
