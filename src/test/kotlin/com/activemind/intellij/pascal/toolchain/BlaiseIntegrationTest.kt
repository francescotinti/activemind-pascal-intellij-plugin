package com.activemind.intellij.pascal.toolchain

import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.execution.process.ProcessOutput
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * The Blaise driver against Blaise itself (ADR-0004).
 *
 * **Opt-in.** Without `BLAISE_EXECUTABLE` every test is skipped.
 *
 * ```
 * BLAISE_EXECUTABLE=~/.cache/activemind-pascal-toolchains/blaise-0.16.2/blaise-v0.16.2-linux-x86_64/blaise ./gradlew fpcIntegrationTest --rerun
 * ```
 *
 * The command lines are the driver's own, in the plugin's order; the witnesses are a program that runs and
 * prints what only that source prints, and positions the compiler chose.
 */
class BlaiseIntegrationTest {

    private val blaise: Path? = System.getenv("BLAISE_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }?.let(Path::of)

    private val workspaces = mutableListOf<Path>()

    private fun requireBlaise(): Path {
        assumeTrue("set BLAISE_EXECUTABLE to run the Blaise integration tests", blaise != null)
        return blaise!!
    }

    @After
    fun cleanUp() {
        workspaces.forEach { it.toFile().deleteRecursively() }
    }

    private fun workspace(vararg files: Pair<String, String>): Path {
        val root = Files.createTempDirectory("blaise-it").toRealPath().also(workspaces::add)
        files.forEach { (relative, text) ->
            val file = root.resolve(relative)
            Files.createDirectories(file.parent)
            Files.writeString(file, text.trimIndent() + "\n")
        }
        return root
    }

    private fun request(root: Path, main: String, configure: PascalBuildRequest.() -> Unit = {}): PascalBuildRequest =
        PascalBuildRequest(compiler = requireBlaise(), mainSource = root.resolve(main)).apply {
            workingDirectory = root
            outputExecutableDirectory = root.resolve("bin")
            outputUnitDirectory = root.resolve("lib")
            configure()
            Files.createDirectories(outputExecutableDirectory!!)
            Files.createDirectories(outputUnitDirectory!!)
        }

    private fun compile(request: PascalBuildRequest): ProcessOutput =
        CapturingProcessHandler(BlaiseCompilerDriver.commandLineFor(request)).runProcess(120_000)

    private fun diagnosticsOf(output: ProcessOutput): List<PascalCompilerMessage> =
        (output.stdoutLines + output.stderrLines).mapNotNull(BlaiseCompilerDriver::parseDiagnostic)

    @Test
    fun `the probe reads the version of the real compiler`() {
        val result = BlaiseProbe.probe(requireBlaise())

        assertTrue(result.toString(), result is BlaiseProbeResult.Found)
        assertTrue(BlaiseProbe.isSupported((result as BlaiseProbeResult.Found).version))
    }

    @Test
    fun `a program with a unit and a define builds where the driver says, and runs`() {
        val root = workspace(
            "src/Main.pas" to """
                program Main;
                uses SysUtils, Helper;
                begin
                  {${'$'}IFDEF SHOUT}WriteLn('LOUD ' + IntToStr(Twice(21)));{${'$'}ELSE}WriteLn('quiet');{${'$'}ENDIF}
                end.
            """,
            "units/Helper.pas" to """
                unit Helper;
                interface
                function Twice(N: Int): Int;
                implementation
                function Twice(N: Int): Int;
                begin
                  Result := N * 2;
                end;
                end.
            """,
        )
        val request = request(root, "src/Main.pas") {
            unitPaths.add(root.resolve("units"))
            // Written the way an fpc project writes it: it must still define the symbol.
            extraArguments = "-dSHOUT"
            mode = PascalMode.DELPHI
            debugInfo = true
        }

        val output = compile(request)

        assertEquals(output.stdout + output.stderr, 0, output.exitCode)
        val executable = BlaiseCompilerDriver.expectedExecutable(request)
        assertTrue("$executable", Files.isRegularFile(executable))
        assertEquals("LOUD 42", CapturingProcessHandler(com.intellij.execution.configurations.GeneralCommandLine(executable.toString())).runProcess(30_000).stdout.trim())
        Files.list(root.resolve("src")).use { files ->
            assertEquals("the unit cache keeps objects out of the sources", listOf("Main.pas"), files.map { it.fileName.toString() }.toList())
        }
    }

    @Test
    fun `a semantic error in a used unit names the unit and the position`() {
        val root = workspace(
            "Main.pas" to "program Main;\nuses Broken;\nbegin\n  WriteLn(F());\nend.",
            "Broken.pas" to "unit Broken;\ninterface\nfunction F: Int;\nimplementation\nfunction F: Int;\nbegin\n  Result := Zz;\nend;\nend.",
        )

        val output = compile(request(root, "Main.pas"))
        val message = diagnosticsOf(output).single()

        assertEquals(1, output.exitCode)
        assertEquals(PascalSeverity.ERROR, message.severity)
        assertEquals("Broken", message.unit)
        assertNull(message.file)
        assertEquals(7, message.line)
        assertEquals(13, message.column)
        assertEquals(
            "${root.resolve("Broken.pas")}(7,13) Error: Undeclared identifier 'Zz'",
            BlaiseCompilerDriver.describe(message) { unit -> root.resolve("$unit.pas") },
        )
    }

    /** Nothing is dropped on the way: what Blaise does not know, Blaise refuses where the user reads it. */
    @Test
    fun `an argument Blaise does not know is passed, and refused by name`() {
        val root = workspace("Main.pas" to "program Main;\nbegin\nend.")

        val output = compile(request(root, "Main.pas") { extraArguments = "-O2" })

        assertEquals(1, output.exitCode)
        assertTrue(output.stdout + output.stderr, (output.stdout + output.stderr).contains("Unknown flag: -O2"))
    }

    /**
     * Differential, both directions: every candidate symbol is asked of the compiler with `{${'$'}IFDEF}`, and the
     * table must say DEFINED for exactly the ones whose branch ran. Host target only — the others cannot run here.
     */
    @Test
    fun `the predefined symbols are the ones the compiler takes the branch for`() {
        val candidates = listOf(
            "BLAISE", "FPC", "LINUX", "UNIX", "WINDOWS", "DARWIN", "FREEBSD", "MSWINDOWS", "POSIX", "BSD",
            "CPUX86_64", "CPUAMD64", "CPUARM64", "CPUAARCH64", "CPU64", "CPUX64", "CPUI386", "ENDIAN_LITTLE",
            "VER3", "FPC_OBJFPC", "FPC_HAS_FEATURE_THREADING", "MINE", "ALSO_MINE", "NOT_MINE",
        )
        val body = candidates.joinToString("\n") { "  {${'$'}IFDEF $it}WriteLn('$it');{${'$'}ENDIF}" }
        val root = workspace("Main.pas" to "program Main;\nbegin\n$body\nend.")
        val request = request(root, "Main.pas") { defines += "MINE"; extraArguments = "-dALSO_MINE" }

        val output = compile(request)
        assertEquals(output.stdout + output.stderr, 0, output.exitCode)
        val taken = CapturingProcessHandler(
            com.intellij.execution.configurations.GeneralCommandLine(BlaiseCompilerDriver.expectedExecutable(request).toString()),
        ).runProcess(30_000).stdoutLines.map(String::trim).filter(String::isNotEmpty)

        val host = PascalLibrarySources.hostOs() to PascalLibrarySources.hostCpu()
        val defines = request.defines + BlaiseCompilerDriver.definesIn(request.extraArguments)
        val table = BlaiseCompilerDriver.conditionalConfiguration(host.first, host.second, PascalMode.OBJFPC, strict = true, defines)
        val expected = candidates.filter {
            table.stateOf(it) == com.activemind.intellij.pascal.directives.PascalDefineState.DEFINED
        }
        assertEquals(expected, taken)
        assertTrue("the compiler's own name is among them: $taken", "BLAISE" in taken)
    }

    /** Both directions: what the plugin reads from `blaise.cfg` is what the compiler says it searches. */
    @Test
    fun `the library roots are the directories the compiler itself searches`() {
        val root = workspace("Main.pas" to "program Main;\nbegin\nend.")
        val commandLine = com.intellij.execution.configurations.GeneralCommandLine(
            requireBlaise().toString(), "--source", root.resolve("Main.pas").toString(), "--print-unit-paths",
        )

        val searched = CapturingProcessHandler(commandLine).runProcess(30_000).stdoutLines
            .map(String::trim).filter(String::isNotEmpty).map { Path.of(it).toRealPath() }

        assertTrue("the source's own directory is searched too: $searched", root in searched)
        assertEquals(searched.filter { it != root }, BlaiseLibrarySources.rootsFor(requireBlaise()).map { it.toRealPath() })
    }

    @Test
    fun `a parse error names the file it was given`() {
        val root = workspace("Main.pas" to "program Main;\nbegin\n  WriteLn(1;\nend.")

        val message = diagnosticsOf(compile(request(root, "Main.pas"))).single()

        assertEquals(root.resolve("Main.pas").toString(), message.file)
        assertEquals(3, message.line)
        assertEquals(12, message.column)
    }

    @Test
    fun `a Windows target leaves the executable the driver expects`() {
        val root = workspace("Main.pas" to "program Main;\nbegin\n  WriteLn(1);\nend.")
        val request = request(root, "Main.pas") { targetOs = "win64"; targetCpu = "x86_64" }

        val output = compile(request)

        assertEquals(output.stdout + output.stderr, 0, output.exitCode)
        val executable = BlaiseCompilerDriver.expectedExecutable(request)
        assertEquals("Main.exe", executable.fileName.toString())
        assertTrue("$executable", Files.isRegularFile(executable))
    }

    private fun check(root: Path, source: String): String {
        val file = root.resolve("t.pas")
        Files.writeString(file, source)
        val commandLine = com.intellij.execution.configurations.GeneralCommandLine(requireBlaise().toString(), "--check", "--source", file.toString())
            .withWorkDirectory(root.toFile())
        val output = CapturingProcessHandler(commandLine).runProcess(30_000)
        return (output.stdout + output.stderr).lineSequence().firstOrNull { it.isNotBlank() }.orEmpty()
    }

    /**
     * `BlaiseBuiltins` against the compiler, both ways: every type it lists is a type with no `uses`, every
     * routine and constant is known in at least one position, and Free Pascal's own names that it leaves
     * out are unknown to Blaise.
     */
    @Test
    fun `the builtin names are the ones the compiler knows without a uses clause`() {
        val root = workspace("placeholder.txt" to "x")
        val builtins = com.activemind.intellij.pascal.resolve.BlaiseBuiltins
        val fpc = com.activemind.intellij.pascal.resolve.PascalBuiltins

        fun typeKnown(name: String) = "Unknown type" !in check(root, "program p;\nvar X: $name;\nbegin\nend.\n")
        fun nameKnown(name: String): Boolean {
            val shapes = listOf("WriteLn($name);", "$name(1);", "$name;", "WriteLn($name(1));")
            return shapes.any { shape ->
                val answer = check(root, "program p;\nprocedure R;\nbegin\n  $shape\nend;\nbegin\nend.\n")
                !(answer.contains("Undeclared") || answer.contains("requires ()") || answer.contains("Expected expression"))
                    || answer.contains("is a statement") || answer.contains("not inside a loop") || answer.contains("only valid inside")
            }
        }

        assertEquals("types Blaise does not know", emptyList<String>(), builtins.TYPES.filterNot(::typeKnown))
        assertEquals("names Blaise does not know", emptyList<String>(), (builtins.ROUTINES + builtins.CONSTANTS).filterNot(::nameKnown))
        assertEquals(
            "Free Pascal types Blaise knows but the table lacks", emptyList<String>(),
            fpc.TYPES.filter { !builtins.isBuiltin(it) && it != "file" && typeKnown(it) },
        )
        assertEquals(
            "Free Pascal names Blaise knows but the table lacks", emptyList<String>(),
            (fpc.ROUTINES + fpc.CONSTANTS).filter { !builtins.isBuiltin(it) && nameKnown(it) },
        )
    }

    /** What New Project writes for a plain Blaise project is something Blaise builds: a program, and a unit it uses (1.50.0). */
    @Test
    fun `the wizard's Blaise program and library unit build and run`() {
        val root = Files.createTempDirectory("blaise-wizard").toRealPath().also(workspaces::add)
        val wizard = com.activemind.intellij.pascal.project.PascalProjectRequest(compiler = PascalCompilerKind.BLAISE)
        val files = com.activemind.intellij.pascal.project.PascalNewProject.create(root, "Demo", wizard)
        fun run(request: PascalBuildRequest): String {
            val output = compile(request)
            assertEquals(output.stdout + output.stderr, 0, output.exitCode)
            return CapturingProcessHandler(com.intellij.execution.configurations.GeneralCommandLine(BlaiseCompilerDriver.expectedExecutable(request).toString())).runProcess(30_000).stdout.trim()
        }

        assertEquals("src/demo.pas", root.relativize(files.program!!).toString())
        assertEquals("Hello from Demo", run(request(root, "src/demo.pas")))

        val library = com.activemind.intellij.pascal.project.PascalProjectRequest(
            compiler = PascalCompilerKind.BLAISE, kind = com.activemind.intellij.pascal.project.PascalProjectKind.LIBRARY,
        )
        val unit = com.activemind.intellij.pascal.project.PascalNewProject.create(root, "Greeting", library).open!!
        Files.writeString(
            unit.resolveSibling("app.pas"),
            com.activemind.intellij.pascal.project.PascalProjectSources.programUsing("App", "Greeting", PascalCompilerKind.BLAISE, PascalMode.OBJFPC),
        )
        assertEquals("Hello, App", run(request(root, "src/app.pas")))
    }
}
