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
}
