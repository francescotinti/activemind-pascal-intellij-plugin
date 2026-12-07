package com.activemind.intellij.pascal.toolchain

import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Building the Blaise command line (ADR-0004). Every flag asserted here was run against Blaise 0.16.2
 * (2026-12-07): `--source`, `--output`, `--unit-path`, `--lib-path`, `--unit-cache`, `--define`,
 * `--target`, `--diagnostics=json`, `--debug-opdf`. A flag it does not know ends the build
 * (`Unknown flag: -Fu/x`, exit 1) — loudly, which is the point: nothing is dropped on the way.
 */
class BlaiseCommandLineBuilderTest {

    private fun request(configure: PascalBuildRequest.() -> Unit = {}): PascalBuildRequest = PascalBuildRequest(
        compiler = Path.of("/opt/blaise/blaise"),
        mainSource = Path.of("/project/src/Main.pas"),
    ).apply(configure)

    private fun build(configure: PascalBuildRequest.() -> Unit = {}): List<String> =
        BlaiseCommandLineBuilder.argumentsFor(request(configure), hostOs = "linux", hostCpu = "x86_64")

    private fun List<String>.valuesOf(flag: String): List<String> =
        indices.filter { this[it] == flag }.map { this[it + 1] }

    @Test
    fun `the source and the output are named, and the output is where the executable is expected`() {
        val args = build()

        assertEquals(listOf("/project/src/Main.pas"), args.valuesOf("--source"))
        assertEquals(listOf("/project/src/Main"), args.valuesOf("--output"))
        assertEquals(Path.of("/project/src/Main"), BlaiseCommandLineBuilder.expectedExecutable(request(), "linux"))
    }

    @Test
    fun `the output directory of the settings decides where the program goes`() {
        val configure: PascalBuildRequest.() -> Unit = { outputExecutableDirectory = Path.of("/project/bin") }

        assertEquals(listOf("/project/bin/Main"), build(configure).valuesOf("--output"))
        assertEquals(Path.of("/project/bin/Main"), BlaiseCommandLineBuilder.expectedExecutable(request(configure), "linux"))
    }

    @Test
    fun `search paths, the unit cache and the defines reach the compiler`() {
        val args = build {
            unitPaths.addAll(listOf(Path.of("/project/units"), Path.of("/with space/lib")))
            libraryPaths.add(Path.of("/usr/lib/x"))
            outputUnitDirectory = Path.of("/project/lib")
            defines += listOf("DEBUG", " ", "TRACE")
        }

        assertEquals(listOf("/project/units", "/with space/lib"), args.valuesOf("--unit-path"))
        assertEquals(listOf("/usr/lib/x"), args.valuesOf("--lib-path"))
        assertEquals(listOf("/project/lib"), args.valuesOf("--unit-cache"))
        assertEquals(listOf("DEBUG", "TRACE"), args.valuesOf("--define"))
    }

    /** A setting that is stored and then not passed fails the build for a reason the user already fixed. */
    @Test
    fun `every extra argument reaches the compiler, in order`() {
        val args = build { extraArguments = "-O2 --static tail --assembler external -d NEW" }

        val extras = args.subList(args.indexOf("-O2"), args.size - 1)
        assertEquals(listOf("-O2", "--static", "tail", "--assembler", "external", "-d", "NEW"), extras)
    }

    @Test
    fun `fpc's joined spellings are respelled, so that they keep their meaning`() {
        val args = build { extraArguments = "-dOLD -Fu/x/units -Fl/x/lib -FU/x/cache" }

        assertEquals(listOf("OLD"), args.valuesOf("--define"))
        assertEquals(listOf("/x/units"), args.valuesOf("--unit-path"))
        assertEquals(listOf("/x/lib"), args.valuesOf("--lib-path"))
        assertEquals(listOf("/x/cache"), args.valuesOf("--unit-cache"))
    }

    @Test
    fun `what has no exact equivalent is passed as written, for Blaise to judge`() {
        val args = build { extraArguments = "-dVALUE:=1 -Fi/x/inc -d -Fu" }

        assertTrue(args.toString(), args.containsAll(listOf("-dVALUE:=1", "-Fi/x/inc", "-d", "-Fu")))
        assertFalse(args.contains("--define"))
    }

    @Test
    fun `a debug build asks for Blaise's debug information, not fpc's`() {
        val args = build { debugInfo = true; extraArguments = "--static" }

        assertTrue(args.contains("--debug-opdf"))
        assertTrue(args.indexOf("--debug-opdf") > args.indexOf("--static"))
        assertFalse(args.toString(), args.any { it == "-g" || it == "-gw3" || it == "-O-" })
        assertFalse(build().contains("--debug-opdf"))
    }

    /** Measured: one dialect, and `{$I x.inc}` compiles as a comment. The run configuration warns of the second. */
    @Test
    fun `the mode and the include paths have no word in Blaise`() {
        val args = build { mode = PascalMode.DELPHI; includePaths.add(Path.of("/project/inc")) }

        assertFalse(args.toString(), args.any { it.startsWith("-M") || it.contains("/project/inc") })
    }

    @Test
    fun `diagnostics are asked for as JSON, last`() {
        assertEquals("--diagnostics=json", build { extraArguments = "--static" }.last())
    }

    @Test
    fun `no target is passed unless one is configured`() {
        assertFalse(build().contains("--target"))
    }

    @Test
    fun `a target is spelled the way Blaise spells it, the missing half taken from the host`() {
        assertEquals(listOf("windows-x86_64"), build { targetOs = "win64" }.valuesOf("--target"))
        assertEquals(listOf("macos-arm64"), build { targetOs = "Darwin"; targetCpu = "aarch64" }.valuesOf("--target"))
        assertEquals(listOf("linux-i386"), build { targetCpu = "i386" }.valuesOf("--target"))
        assertEquals(listOf("freebsd-x86_64"), build { targetOs = "freebsd"; targetCpu = "x86_64" }.valuesOf("--target"))
    }

    @Test
    fun `a target Blaise does not have is passed as written, for Blaise to refuse`() {
        assertEquals(listOf("haiku-sparc"), build { targetOs = "haiku"; targetCpu = "sparc" }.valuesOf("--target"))
    }

    @Test
    fun `a Windows target gets the suffix Blaise adds`() {
        val windows = request { targetOs = "win64" }

        assertEquals(listOf("/project/src/Main"), BlaiseCommandLineBuilder.argumentsFor(windows, "linux", "x86_64").valuesOf("--output"))
        assertEquals(Path.of("/project/src/Main.exe"), BlaiseCommandLineBuilder.expectedExecutable(windows, "linux"))
        assertEquals(Path.of("/project/src/Main.exe"), BlaiseCommandLineBuilder.expectedExecutable(request(), "win64"))
    }
}
