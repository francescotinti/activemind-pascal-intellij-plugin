package com.activemind.intellij.pascal.toolchain

import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Building the Blaise command line (ADR-0004). Every flag asserted here was run against Blaise 0.16.2
 * (2026-12-07): `--source`, `--output`, `--unit-path`, `--lib-path`, `--unit-cache`, `--define`,
 * `--target`, `--diagnostics=json`. A flag it does not know ends the build (`Unknown flag: -Fu/x`, exit 1),
 * which is why nothing of fpc's may leak through.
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

    @Test
    fun `nothing of fpc's is passed - no mode, no debug flags, no single-dash argument`() {
        val args = build {
            mode = PascalMode.DELPHI
            debugInfo = true
            includePaths.add(Path.of("/project/inc"))
            extraArguments = "-O2 -dOLD --static -gl --warn-narrowing"
        }

        assertTrue(args.toString(), args.none { it.startsWith("-") && !it.startsWith("--") })
        assertFalse(args.toString(), args.any { it.contains("/project/inc") })
        assertTrue(args.containsAll(listOf("--static", "--warn-narrowing")))
    }

    @Test
    fun `an extra argument keeps the value that follows it`() {
        val args = build { extraArguments = "stray --assembler external -x --linker=external tail" }

        assertEquals(listOf("external"), args.valuesOf("--assembler"))
        assertTrue(args.contains("--linker=external"))
        assertFalse(args.toString(), args.contains("stray") || args.contains("tail") || args.contains("-x"))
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
