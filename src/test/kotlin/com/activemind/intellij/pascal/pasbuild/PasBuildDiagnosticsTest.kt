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

    @Test
    fun `PasBuild's own lines are not diagnostics`() {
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
