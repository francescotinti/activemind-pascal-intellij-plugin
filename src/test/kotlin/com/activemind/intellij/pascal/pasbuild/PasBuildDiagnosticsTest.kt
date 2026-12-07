package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.toolchain.PascalSeverity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Paths

/** The lines are the ones PasBuild 1.11.1 printed for a failing build with fpc 3.2.3. */
class PasBuildDiagnosticsTest {

    @Test
    fun `a prefixed compiler line is read past PasBuild's tag`() {
        val line = """[ERROR] Helper.pas(8,17) Error: Identifier not found "Two""""
        val located = PasBuildDiagnostics.parse(line)!!

        assertEquals("[ERROR] ".length, located.offset)
        assertEquals("Helper.pas", located.message.file)
        assertEquals(8, located.message.line)
        assertEquals(17, located.message.column)
        assertEquals(PascalSeverity.ERROR, located.message.severity)
    }

    @Test
    fun `a verbose build prints fpc's own line`() {
        val located = PasBuildDiagnostics.parse("Helper.pas(11) Fatal: There were 1 errors compiling module, stopping\n")!!
        assertEquals(0, located.offset)
        assertEquals(11, located.message.line)
    }

    /** Through PasBuild, Blaise's errors come as prose (measured, PasBuild 1.11.1 with Blaise 0.16.2). */
    @Test
    fun `a Blaise error is read, with the unit it names and the words to link`() {
        val line = "[ERROR]   Semantic error: Undeclared identifier 'Nope' at line 4 col 34 in Main"
        val located = PasBuildDiagnostics.parse(line)!!

        assertEquals(PascalSeverity.ERROR, located.message.severity)
        assertEquals("Undeclared identifier 'Nope'", located.message.message)
        assertEquals("Main", located.message.unit)
        assertNull(located.message.file)
        assertEquals(4, located.message.line)
        assertEquals(34, located.message.column)
        assertEquals("line 4 col 34 in Main", line.substring(located.linkStart, located.linkEnd))
    }

    @Test
    fun `a Blaise parse error names a file`() {
        val located = PasBuildDiagnostics.parse("Parse error: Expected ')' but got ';' at line 3 col 12 in src/main/pascal/Main.pas\n")!!

        assertEquals("src/main/pascal/Main.pas", located.message.file)
        assertNull(located.message.unit)
        assertEquals(3, located.message.line)
    }

    @Test
    fun `the link of an fpc line is its file and position`() {
        val line = """[ERROR] Helper.pas(8,17) Error: Identifier not found "Two""""
        val located = PasBuildDiagnostics.parse(line)!!

        assertEquals("Helper.pas(8,17)", line.substring(located.linkStart, located.linkEnd))
    }

    @Test
    fun `PasBuild's own lines are not diagnostics`() {
        assertNull(PasBuildDiagnostics.parse("[ERROR] pbbl cannot be built with blaise: it declares fpc (<compilers> in project.xml)"))
        assertNull(PasBuildDiagnostics.parse("[ERROR] Compiler output (last 1 lines):"))
        assertNull(PasBuildDiagnostics.parse("[INFO] Executing goal: compile"))
        assertNull(PasBuildDiagnostics.parse("[ERROR] Fatal: Compilation aborted"))
        assertNull(PasBuildDiagnostics.parse("[ERROR] Build failed with exit code: 1 (see target/pasbuild-status/compile/compiler.log for details)"))
        assertNull(PasBuildDiagnostics.parse("[INFO] BUILD SUCCESS [  0.021 s]"))
    }

    @Test
    fun `a bare file name means the one file under the compiled roots`() {
        val roots = listOf(Paths.get("/work/app/src/main/pascal"))
        val inRoot = Paths.get("/work/app/src/main/pascal/util/Helper.pas")
        val elsewhere = Paths.get("/work/app/old/Helper.pas")

        assertEquals(inRoot, PasBuildDiagnostics.choose(listOf(elsewhere, inRoot), roots))
        assertEquals("the only one there is", elsewhere, PasBuildDiagnostics.choose(listOf(elsewhere), roots))
    }

    @Test
    fun `two equally good candidates are no answer`() {
        val roots = listOf(Paths.get("/work/app/core/src/main/pascal"), Paths.get("/work/app/app/src/main/pascal"))
        val a = Paths.get("/work/app/core/src/main/pascal/Helper.pas")
        val b = Paths.get("/work/app/app/src/main/pascal/Helper.pas")

        assertNull(PasBuildDiagnostics.choose(listOf(a, b), roots))
        assertNull(PasBuildDiagnostics.choose(listOf(Paths.get("/x/Helper.pas"), Paths.get("/y/Helper.pas")), roots))
        assertNull(PasBuildDiagnostics.choose(emptyList(), roots))
    }
}
