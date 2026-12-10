package com.activemind.intellij.pascal.toolchain

import com.intellij.execution.util.ExecUtil
import java.nio.file.Files
import java.nio.file.Path
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

/**
 * Differential tests against a real compiler (CLAUDE.md §22.4, §15.10).
 *
 * **Opt-in.** Without `FPC_EXECUTABLE` every test here is skipped, because §22.4 forbids making fpc a
 * prerequisite of the ordinary suite. Run them with:
 *
 * ```
 * FPC_EXECUTABLE="$(command -v fpc)" ./gradlew test --tests '*PascalFpcIntegrationTest*'
 * ```
 *
 * These are the tests that would have caught the assumptions this milestone got wrong on paper: the flag
 * spellings and the three shapes of diagnostic that fpc actually emits.
 */
class PascalFpcIntegrationTest {

    private val compiler: Path? =
        System.getenv("FPC_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }?.let(Path::of)

    private fun requireCompiler(): Path {
        assumeTrue("set FPC_EXECUTABLE to run the fpc integration tests", compiler != null)
        return compiler!!
    }

    private fun workspace(): Path = Files.createTempDirectory("pascal-fpc-it")

    private fun compile(request: PascalBuildRequest): Pair<Int, String> {
        val output = ExecUtil.execAndGetOutput(PascalCommandLineBuilder.commandLineFor(request), 60_000)
        return output.exitCode to (output.stdout + output.stderr)
    }

    private fun program(directory: Path, name: String, text: String): Path {
        val file = directory.resolve(name)
        Files.writeString(file, text)
        return file
    }

    @Test
    fun probeReportsVersionCpuAndOs() {
        val result = PascalToolchainDetector.probe(requireCompiler())

        assertTrue("expected a usable compiler, got $result", result is PascalToolchainProbe.Valid)
        val valid = result as PascalToolchainProbe.Valid
        assertTrue("version should look numeric: '${valid.version}'", valid.version.first().isDigit())
        assertTrue("cpu should be reported", valid.cpu.isNotEmpty())
        assertTrue("os should be reported", valid.os.isNotEmpty())
        assertTrue("the installed compiler must be supported", valid.isSupported)
    }

    @Test
    fun compilesHelloWorldAndProducesAnExecutable() {
        val directory = workspace()
        val main = program(
            directory, "hello.pas",
            """
            program Hello;
            {${'$'}mode objfpc}{${'$'}H+}
            begin
              WriteLn('Hello');
            end.
            """.trimIndent(),
        )
        val request = PascalBuildRequest(requireCompiler(), main).apply { workingDirectory = directory }

        val (exitCode, output) = compile(request)
        assertEquals("compilation should succeed:\n$output", 0, exitCode)
        assertTrue(
            "the executable must be where the builder predicts",
            Files.isRegularFile(PascalCommandLineBuilder.expectedExecutable(request)),
        )
    }

    @Test
    fun compilesAProgramWithTwoUnitsThroughAUnitPath() {
        val directory = workspace()
        val units = Files.createDirectories(directory.resolve("my units"))
        program(
            units, "adder.pas",
            """
            unit Adder;
            {${'$'}mode objfpc}{${'$'}H+}
            interface
            function Add(A, B: Integer): Integer;
            implementation
            function Add(A, B: Integer): Integer;
            begin
              Result := A + B;
            end;
            end.
            """.trimIndent(),
        )
        val main = program(
            directory, "main.pas",
            """
            program Main;
            {${'$'}mode objfpc}{${'$'}H+}
            uses
              Adder;
            begin
              WriteLn(Add(2, 3));
            end.
            """.trimIndent(),
        )

        // The unit path contains a space on purpose: §15.11 requires paths with spaces to work.
        val request = PascalBuildRequest(requireCompiler(), main).apply {
            workingDirectory = directory
            unitPaths.add(units)
            outputUnitDirectory = Files.createDirectories(directory.resolve("out units"))
            outputExecutableDirectory = Files.createDirectories(directory.resolve("out bin"))
        }

        val (exitCode, output) = compile(request)
        assertEquals("compilation should succeed:\n$output", 0, exitCode)
        assertTrue(
            "the executable must land in the -FE directory",
            Files.isRegularFile(PascalCommandLineBuilder.expectedExecutable(request)),
        )
    }

    /** The parser is only worth anything if it matches what this compiler really prints. */
    @Test
    fun parsesTheDiagnosticsThisCompilerActuallyEmits() {
        val directory = workspace()
        val main = program(
            directory, "broken.pas",
            """
            program Broken;
            {${'$'}mode objfpc}{${'$'}H+}
            begin
              WriteLn(NoSuchIdentifier);
            end.
            """.trimIndent(),
        )
        val request = PascalBuildRequest(requireCompiler(), main).apply { workingDirectory = directory }

        val (exitCode, output) = compile(request)
        assertTrue("compilation must fail", exitCode != 0)

        val messages = PascalCompilerOutputParser.parseAll(output.lineSequence())
        assertTrue("expected at least one failure diagnostic in:\n$output",
            messages.any { it.severity.isFailure })
        assertTrue(
            "at least one diagnostic must be navigable in:\n$output",
            messages.any { it.isNavigable },
        )
        assertTrue(
            "the identifier error must be reported at a real position",
            messages.any { it.severity == PascalSeverity.ERROR && it.line != null },
        )
    }

    @Test
    fun definesReachConditionalCompilation() {
        val directory = workspace()
        val main = program(
            directory, "defs.pas",
            """
            program Defs;
            {${'$'}mode objfpc}{${'$'}H+}
            begin
            {${'$'}IFNDEF EXPECTED_FLAG}
              this line is deliberately invalid so the build fails when the define is missing
            {${'$'}ENDIF}
              WriteLn('ok');
            end.
            """.trimIndent(),
        )
        val withDefine = PascalBuildRequest(requireCompiler(), main).apply {
            workingDirectory = directory
            defines.add("EXPECTED_FLAG")
        }
        assertEquals("-d must reach {\$IFDEF}", 0, compile(withDefine).first)

        val withoutDefine = PascalBuildRequest(requireCompiler(), main).apply {
            workingDirectory = directory
        }
        assertTrue("without the define the branch must break the build", compile(withoutDefine).first != 0)
    }

    @Test
    fun bothModeFlagsAreAccepted() {
        val directory = workspace()
        val main = program(
            directory, "modes.pas",
            """
            program Modes;
            begin
              WriteLn('ok');
            end.
            """.trimIndent(),
        )
        PascalMode.entries.forEach { mode ->
            val request = PascalBuildRequest(requireCompiler(), main).apply {
                workingDirectory = directory
                this.mode = mode
            }
            val (exitCode, output) = compile(request)
            assertEquals("${mode.flag} should be accepted:\n$output", 0, exitCode)
        }
    }

    /**
     * The table of predefined symbols against the compiler's own list (`fpc -va` prints `Macro defined: X`
     * for each). Both directions: nothing fpc defines may read as undefined in a project unit, and nothing
     * the table lists for this host may be invented. The patch-level version symbol is the one tolerated
     * difference, because the table is the 3.2.2 baseline and the installed compiler need not be.
     */
    @Test
    fun predefinedSymbolsMatchTheCompilers() {
        val fpc = requireCompiler()
        val probe = PascalToolchainDetector.probe(fpc) as PascalToolchainProbe.Valid
        val directory = workspace()
        program(directory, "t.pas", "program t;\nbegin\nend.\n")
        val patchLevel = Regex("VER\\d+_\\d+_\\d+")

        PascalMode.entries.forEach { mode ->
            val commandLine = com.intellij.execution.configurations.GeneralCommandLine(fpc.toString())
                .withParameters("-va", mode.flag, "-FE$directory", "-FU$directory", "t.pas")
                .withWorkingDirectory(directory)
            val output = ExecUtil.execAndGetOutput(commandLine, 60_000)
            val macros = (output.stdout + output.stderr).lines()
                .mapNotNull { Regex("Macro defined: (\\S+)").find(it)?.groupValues?.get(1) }
                .toSet()
            assertTrue("fpc -va should list the predefined macros, got ${macros.size}", macros.size > 50)

            val table = com.activemind.intellij.pascal.directives.PascalPredefinedSymbols.forTarget(probe.os, probe.cpu, mode, strict = true)
            val missing = macros.filter { table.stateOf(it) != com.activemind.intellij.pascal.directives.PascalDefineState.DEFINED && !patchLevel.matches(it) }
            assertEquals("symbols fpc $mode defines that the table reads as undefined", emptyList<String>(), missing)

            val invented = com.activemind.intellij.pascal.directives.PascalPredefinedSymbols.definedSymbolsFor(probe.os, probe.cpu, mode)
                .filter { it !in macros && !patchLevel.matches(it) }
            assertEquals("symbols the table defines that fpc $mode does not", emptyList<String>(), invented)
        }
    }

    /** What New Project writes for a plain Free Pascal project is something fpc builds, in either mode (1.50.0). */
    @Test
    fun theWizardsProgramBuildsAndRunsInBothModes() {
        PascalMode.entries.forEach { mode ->
            val root = workspace().toRealPath()
            val wizard = com.activemind.intellij.pascal.project.PascalProjectRequest(mode = mode)
            val files = com.activemind.intellij.pascal.project.PascalNewProject.create(root, "Demo", wizard)
            val request = PascalBuildRequest(compiler = requireCompiler(), mainSource = files.program!!).apply {
                workingDirectory = root
                outputExecutableDirectory = root.resolve(wizard.layout.executableOutputDirectory)
                outputUnitDirectory = root.resolve(wizard.layout.unitOutputDirectory)
                this.mode = mode
            }

            val (exitCode, output) = compile(request)

            assertEquals("$mode\n$output", 0, exitCode)
            val executable = FpcCompilerDriver.expectedExecutable(request)
            assertEquals("Hello from Demo", ExecUtil.execAndGetOutput(com.intellij.execution.configurations.GeneralCommandLine(executable.toString()), 30_000).stdout.trim())
        }
    }

    /** The unit of a library project, used by the program the reactor's `app` module has: both are fpc's to accept. */
    @Test
    fun theWizardsLibraryUnitCompilesAndIsUsable() {
        val root = workspace().toRealPath()
        val wizard = com.activemind.intellij.pascal.project.PascalProjectRequest(kind = com.activemind.intellij.pascal.project.PascalProjectKind.LIBRARY)
        val unit = com.activemind.intellij.pascal.project.PascalNewProject.create(root, "Greeting", wizard).open!!
        val main = program(
            unit.parent, "app.pas",
            com.activemind.intellij.pascal.project.PascalProjectSources.programUsing("App", "Greeting", PascalCompilerKind.FPC, PascalMode.OBJFPC),
        )
        val request = PascalBuildRequest(compiler = requireCompiler(), mainSource = main).apply {
            workingDirectory = root
            outputExecutableDirectory = root.resolve("out/bin")
            outputUnitDirectory = root.resolve("out/units")
        }

        val (exitCode, output) = compile(request)

        assertEquals(output, 0, exitCode)
        assertEquals("Hello, App", ExecUtil.execAndGetOutput(com.intellij.execution.configurations.GeneralCommandLine(FpcCompilerDriver.expectedExecutable(request).toString()), 30_000).stdout.trim())
    }
}
