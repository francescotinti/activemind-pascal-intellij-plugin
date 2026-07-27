package com.activemind.intellij.pascal.toolchain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

/**
 * The project's Free Pascal settings must reach the compiler (CLAUDE.md §15.2, §15.5).
 *
 * A setting that is stored, shown, and then not passed is worse than one that does not exist: the build
 * fails for a reason the user has already fixed. This is also what makes the Lazarus import mean
 * anything — it writes into exactly these fields (§16.9: "unit path influences resolution and build").
 */
class PascalBuildRequestFromSettingsTest {

    private fun settings() = PascalToolchainState().apply {
        fpcExecutablePath = "/usr/bin/fpc"
        unitPaths = mutableListOf("/proj/src", "/proj/shared")
        includePaths = mutableListOf("/proj/inc")
        libraryPaths = mutableListOf("/proj/lib")
        outputUnitDirectory = "/proj/out/units"
        outputExecutableDirectory = "/proj/out/bin"
        defines = mutableListOf("DEBUG", "VERBOSE")
        extraArguments = "-O2"
        targetOs = "linux"
        targetCpu = "x86_64"
    }

    private fun argumentsFrom(state: PascalToolchainState): List<String> =
        PascalCommandLineBuilder.argumentsFor(
            PascalBuildRequest.fromSettings(state, Path.of("/proj/src/demo.lpr"), PascalMode.OBJFPC)
        )

    @Test
    fun `every configured path is passed`() {
        val arguments = argumentsFrom(settings())

        assertTrue(arguments.toString(), arguments.containsAll(listOf("-Fu/proj/src", "-Fu/proj/shared")))
        assertTrue(arguments.toString(), arguments.contains("-Fi/proj/inc"))
        assertTrue(arguments.toString(), arguments.contains("-Fl/proj/lib"))
        assertTrue(arguments.toString(), arguments.contains("-FU/proj/out/units"))
        assertTrue(arguments.toString(), arguments.contains("-FE/proj/out/bin"))
    }

    @Test
    fun `defines, target and extra arguments are passed`() {
        val arguments = argumentsFrom(settings())

        assertTrue(arguments.toString(), arguments.containsAll(listOf("-dDEBUG", "-dVERBOSE")))
        assertTrue(arguments.toString(), arguments.contains("-Tlinux"))
        assertTrue(arguments.toString(), arguments.contains("-Px86_64"))
        assertTrue(arguments.toString(), arguments.contains("-O2"))
    }

    @Test
    fun `the main source is still last`() {
        assertEquals("/proj/src/demo.lpr", argumentsFrom(settings()).last())
    }

    /** Empty settings must add nothing: a blank output directory is not the current directory. */
    @Test
    fun `unset values are omitted rather than passed empty`() {
        val arguments = argumentsFrom(PascalToolchainState().apply { fpcExecutablePath = "/usr/bin/fpc" })

        assertTrue(
            "nothing but the mode and the source: $arguments",
            arguments.none { it.startsWith("-Fu") || it.startsWith("-FU") || it.startsWith("-FE") },
        )
        assertTrue(arguments.none { it.startsWith("-T") || it.startsWith("-P") || it.startsWith("-d") })
    }

    /** Blank entries in a list are dropped: they would become `-Fu` with no path. */
    @Test
    fun `blank path entries are ignored`() {
        val state = PascalToolchainState().apply {
            fpcExecutablePath = "/usr/bin/fpc"
            unitPaths = mutableListOf("/proj/src", "   ", "")
        }
        assertEquals(listOf("-Fu/proj/src"), argumentsFrom(state).filter { it.startsWith("-Fu") })
    }
}
