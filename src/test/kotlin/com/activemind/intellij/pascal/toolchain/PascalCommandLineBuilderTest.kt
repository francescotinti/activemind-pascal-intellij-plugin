package com.activemind.intellij.pascal.toolchain

import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Building the fpc command line (CLAUDE.md §15.5).
 *
 * Every flag asserted here was verified by compiling with it against fpc 3.2.3: `-Mobjfpc`, `-Mdelphi`,
 * `-d<NAME>`, `-Fu`, `-Fi`, `-Fl`, `-FU`, `-FE`, `-T<os>`, `-P<cpu>`.
 *
 * The arguments are a LIST, never a shell string: that is what makes a path with spaces work without
 * quoting, and what makes command injection through a project setting impossible (§27.1).
 */
class PascalCommandLineBuilderTest {

    private fun build(configure: PascalBuildRequest.() -> Unit): List<String> {
        val request = PascalBuildRequest(
            compiler = Path.of("/usr/bin/fpc"),
            mainSource = Path.of("/project/src/main.pas"),
        ).apply(configure)
        return PascalCommandLineBuilder.argumentsFor(request)
    }

    @Test
    fun theMainSourceComesLast() {
        val args = build { unitPaths.add(Path.of("/project/units")) }
        assertEquals("/project/src/main.pas", args.last())
    }

    @Test
    fun emitsTheModeFlag() {
        assertTrue(build { mode = PascalMode.OBJFPC }.contains("-Mobjfpc"))
        assertTrue(build { mode = PascalMode.DELPHI }.contains("-Mdelphi"))
    }

    @Test
    fun emitsSearchPathFlags() {
        val args = build {
            unitPaths.add(Path.of("/project/units"))
            includePaths.add(Path.of("/project/inc"))
            libraryPaths.add(Path.of("/project/lib"))
            outputUnitDirectory = Path.of("/project/out/units")
            outputExecutableDirectory = Path.of("/project/out/bin")
        }
        assertTrue(args.contains("-Fu/project/units"))
        assertTrue(args.contains("-Fi/project/inc"))
        assertTrue(args.contains("-Fl/project/lib"))
        assertTrue(args.contains("-FU/project/out/units"))
        assertTrue(args.contains("-FE/project/out/bin"))
    }

    /** A path with spaces is ONE argument, unquoted: quoting is the shell's job and there is no shell. */
    @Test
    fun aPathWithSpacesIsASingleUnquotedArgument() {
        val args = build { unitPaths.add(Path.of("/home/me/my project/units")) }

        assertTrue(
            "expected one intact argument, got $args",
            args.contains("-Fu/home/me/my project/units"),
        )
        assertTrue("no argument may carry quotes", args.none { it.contains('"') || it.contains('\'') })
    }

    @Test
    fun emitsDefines() {
        val args = build { defines.addAll(listOf("DEBUG", "MYFLAG")) }
        assertTrue(args.contains("-dDEBUG"))
        assertTrue(args.contains("-dMYFLAG"))
    }

    @Test
    fun emitsTargetOsAndCpuOnlyWhenSet() {
        assertTrue(build { targetOs = "linux"; targetCpu = "x86_64" }.containsAll(listOf("-Tlinux", "-Px86_64")))
        val none = build { }
        assertFalse("an unset target must not be guessed", none.any { it.startsWith("-T") || it.startsWith("-P") })
    }

    /**
     * Extra arguments are split on whitespace but never interpreted.
     *
     * A user writes them as one string, so they must be split into arguments; what must NOT happen is a
     * shell expanding them. `; rm -rf ~` therefore arrives as three inert arguments that fpc rejects,
     * rather than as a command (§27.1).
     */
    @Test
    fun extraArgumentsAreSplitButNeverInterpreted() {
        val args = build { extraArguments = "-O2 -gl" }
        assertTrue(args.contains("-O2"))
        assertTrue(args.contains("-gl"))

        val hostile = build { extraArguments = "-O2 ; rm -rf /tmp/x" }
        assertTrue("the separator is just an argument", hostile.contains(";"))
        assertFalse("nothing may be joined into a command string", hostile.any { it.contains("; rm") })
    }

    @Test
    fun extraArgumentsComeBeforeTheMainSourceSoTheyCanOverrideEarlierFlags() {
        val args = build { mode = PascalMode.OBJFPC; extraArguments = "-Mdelphi" }
        assertTrue(args.indexOf("-Mdelphi") > args.indexOf("-Mobjfpc"))
        assertEquals("/project/src/main.pas", args.last())
    }

    @Test
    fun blankPathsAndDefinesAreDropped() {
        val args = build { defines.addAll(listOf("", "  ")); extraArguments = "   " }
        assertFalse("a blank define would become a bare -d", args.any { it == "-d" || it.isBlank() })
    }

    /**
     * A debug build carries DWARF 3 and no optimisation, whatever the user's extra arguments say
     * (1.37.0). fpc keeps the LAST of two conflicting flags, so the debug flags come after the extra
     * arguments: a project set up with `-O2` still debugs with every local visible.
     */
    @Test
    fun debugInfoAddsTheDebugFlagsAfterTheExtraArguments() {
        val args = build { extraArguments = "-O2"; debugInfo = true }

        for (flag in listOf("-g", "-gw3", "-O-")) {
            assertTrue("$flag must be present: $args", args.contains(flag))
            assertTrue("$flag must come after the user's -O2: $args", args.indexOf(flag) > args.indexOf("-O2"))
        }
        assertEquals("/project/src/main.pas", args.last())
    }

    @Test
    fun aPlainBuildCarriesNoDebugFlags() {
        val args = build { extraArguments = "-O2" }
        assertFalse(args.toString(), args.any { it == "-g" || it == "-gw3" || it == "-O-" })
    }

    /** NB: not "contains fpc" — `-Mobjfpc` legitimately does. The compiler PATH must be absent. */
    @Test
    fun theCompilerPathIsNotPartOfTheArguments() {
        assertFalse(
            "the compiler path belongs to the command, not its arguments",
            build { }.any { it.contains("/usr/bin/fpc") },
        )
    }
}
