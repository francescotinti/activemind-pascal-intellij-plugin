package com.activemind.intellij.pascal.toolchain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** `blaise --help` opens with `Blaise Compiler v0.16.2` (measured 2026-12-07); there is no `--version`. */
class BlaiseProbeTest {

    @Test
    fun `the version is the first line of the help`() {
        assertEquals("0.16.2", BlaiseProbe.versionOf("Blaise Compiler v0.16.2\nCopyright (c) 2026 Graeme Geldenhuys\n\nUsage:"))
        assertEquals("1.0", BlaiseProbe.versionOf("Blaise Compiler v1.0"))
    }

    @Test
    fun `another program's help has none`() {
        assertNull(BlaiseProbe.versionOf("Free Pascal Compiler version 3.2.2"))
        assertNull(BlaiseProbe.versionOf(""))
    }

    @Test
    fun `the minimum is a range, compared number by number`() {
        assertTrue(BlaiseProbe.isSupported("0.16.0"))
        assertTrue(BlaiseProbe.isSupported("0.16.2"))
        assertTrue(BlaiseProbe.isSupported("0.100.0"))
        assertTrue(BlaiseProbe.isSupported("1.0"))
        assertFalse(BlaiseProbe.isSupported("0.15.9"))
        assertFalse(BlaiseProbe.isSupported("0.9.20"))
    }
}
