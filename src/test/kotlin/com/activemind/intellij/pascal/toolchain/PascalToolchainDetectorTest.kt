package com.activemind.intellij.pascal.toolchain

import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Toolchain detection (CLAUDE.md §15.3).
 *
 * The version comparison is the part worth testing without a compiler present: §0-bis point 8 requires
 * detection to accept a RANGE rather than match one release, because the development baseline (3.2.3)
 * and the minimum supported release (3.2.2) differ.
 *
 * Running the real compiler is an opt-in integration test — see `PascalFpcIntegrationTest`.
 */
class PascalToolchainDetectorTest {

    @Test
    fun comparesVersionsNumericallyNotAsStrings() {
        assertTrue(PascalToolchainProbe.compareVersions("3.2.3", "3.2.2") > 0)
        assertTrue(PascalToolchainProbe.compareVersions("3.2.2", "3.2.3") < 0)
        assertEquals(0, PascalToolchainProbe.compareVersions("3.2.2", "3.2.2"))

        // The trap a lexicographic comparison falls into.
        assertTrue("3.2.10 is newer than 3.2.9", PascalToolchainProbe.compareVersions("3.2.10", "3.2.9") > 0)
        assertTrue("3.10.0 is newer than 3.9.0", PascalToolchainProbe.compareVersions("3.10.0", "3.9.0") > 0)
    }

    @Test
    fun handlesMissingComponentsAndSuffixes() {
        assertEquals(0, PascalToolchainProbe.compareVersions("3.2", "3.2.0"))
        assertTrue(PascalToolchainProbe.compareVersions("3.2.4", "3.2.4-rc1") >= 0)
    }

    @Test
    fun theMinimumSupportedReleaseIsTheLastUpstreamStable() {
        assertEquals("3.2.2", PascalToolchainProbe.MINIMUM_VERSION)

        val baseline = PascalToolchainProbe.Valid(Path.of("/usr/bin/fpc"), "3.2.3", "x86_64", "linux")
        assertTrue("the development baseline is supported", baseline.isSupported)

        val ancient = PascalToolchainProbe.Valid(Path.of("/usr/bin/fpc"), "3.0.4", "x86_64", "linux")
        assertFalse("an older release is not", ancient.isSupported)

        val minimum = PascalToolchainProbe.Valid(Path.of("/usr/bin/fpc"), "3.2.2", "x86_64", "linux")
        assertTrue("the minimum itself is supported", minimum.isSupported)
    }

    @Test
    fun aNonExecutableFileIsRejectedWithAReason() {
        val notACompiler = Files.createTempFile("pascal-probe", ".txt")
        try {
            notACompiler.toFile().setExecutable(false)
            val result = PascalToolchainDetector.probe(notACompiler)
            assertTrue("expected Invalid, got $result", result is PascalToolchainProbe.Invalid)
            assertTrue(
                "the reason must say what was wrong",
                (result as PascalToolchainProbe.Invalid).reason.contains("not executable"),
            )
        } finally {
            Files.deleteIfExists(notACompiler)
        }
    }

    @Test
    fun aMissingFileIsRejectedWithAReason() {
        val result = PascalToolchainDetector.probe(Path.of("/definitely/not/here/fpc"))
        assertTrue(result is PascalToolchainProbe.Invalid)
        assertTrue((result as PascalToolchainProbe.Invalid).reason.contains("not a file"))
    }

    /** Detection must never scan recursively: §15.3 forbids invasive searches. */
    @Test
    fun candidateSearchTerminatesQuickly() {
        val startedAt = System.nanoTime()
        PascalToolchainDetector.candidates()
        val elapsedMillis = (System.nanoTime() - startedAt) / 1_000_000
        assertTrue("candidate search took ${elapsedMillis}ms; it must not walk the filesystem",
            elapsedMillis < 2_000)
    }
}
