package com.activemind.intellij.pascal.pasbuild

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Paths

/** Reading `pasbuild --version`; the fixture is the tool's own output (1.11.1). */
class PasBuildProbeTest {

    private val output = """
        [INFO] PasBuild 1.11.1 - Born 2026-11-30. Raised by Graeme Geldenhuys.
        [INFO] Compiler: FPC (fpc)
        PasBuild version 1.11.1
        Build automation tool for Pascal projects
        Built: 2026-11-30
        Author: Graeme Geldenhuys

        Compiler backend : FPC
        Compiler path    : fpc
        Compiler version : 3.2.3
    """.trimIndent()

    @Test
    fun `the version is PasBuild's, not the compiler's it reports further down`() {
        assertEquals("1.11.1", PasBuildProbe.versionOf(output))
    }

    @Test
    fun `the banner alone is enough, and anything else is not a version`() {
        assertEquals("1.12.0", PasBuildProbe.versionOf("[INFO] PasBuild 1.12.0 - Born 2027-01-01."))
        assertNull(PasBuildProbe.versionOf("Free Pascal Compiler version 3.2.3"))
        assertNull(PasBuildProbe.versionOf(""))
    }

    @Test
    fun `versions compare by number, not by text`() {
        assertTrue(PasBuildProbe.isTested("1.11.1"))
        assertTrue(PasBuildProbe.isTested("1.12.0"))
        assertTrue(PasBuildProbe.isTested("2.0"))
        assertFalse("1.9 is older than 1.11", PasBuildProbe.isTested("1.9.9"))
        assertFalse(PasBuildProbe.isTested("1.11.0"))
    }

    @Test
    fun `a file that is not there is said, without running anything`() {
        val result = PasBuildProbe.probe(Paths.get("/nowhere/pasbuild"))

        assertTrue(result is PasBuildProbeResult.Invalid)
    }

    @Test
    fun `an older version is found and said to be untested, never refused`() {
        val text = PasBuildProbe.describe(PasBuildProbeResult.Found("1.10.1"))

        assertTrue(text, text.contains("1.10.1") && text.contains(PasBuildProbe.TESTED_VERSION))
        assertFalse(PasBuildProbe.describe(PasBuildProbeResult.Found("1.11.1")).contains("tested"))
    }
}
