package com.activemind.intellij.pascal.pasbuild

import com.intellij.execution.process.CapturingProcessHandler
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * The plugin's reading of a PasBuild project against PasBuild itself (ADR-0004).
 *
 * **Opt-in.** Without `PASBUILD_EXECUTABLE` every test is skipped; PasBuild in turn needs `fpc` on the PATH.
 *
 * ```
 * PASBUILD_EXECUTABLE=~/.cache/activemind-pascal-toolchains/pasbuild-1.11.1/pasbuild ./gradlew fpcIntegrationTest --rerun
 * ```
 *
 * The witnesses are things a wrong reading cannot produce: the executable the *plan* predicts exists
 * after the *tool* built, and the file the tool blames is the one the plugin's chooser picks.
 */
class PasBuildIntegrationTest {

    private val pasbuild: Path? =
        System.getenv("PASBUILD_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }?.let(Path::of)

    private val workspaces = mutableListOf<Path>()

    private fun requirePasBuild(): Path {
        assumeTrue("set PASBUILD_EXECUTABLE to run the PasBuild integration tests", pasbuild != null)
        return pasbuild!!
    }

    @After
    fun cleanUp() {
        workspaces.forEach { it.toFile().deleteRecursively() }
    }

    private fun workspace(vararg files: Pair<String, String>): Path {
        val root = Files.createTempDirectory("pasbuild-it").toRealPath().also(workspaces::add)
        files.forEach { (relative, text) ->
            val file = root.resolve(relative)
            Files.createDirectories(file.parent)
            Files.writeString(file, text.trimIndent() + "\n")
        }
        return root
    }

    private fun run(root: Path, vararg goals: String, profiles: List<String> = emptyList()): Pair<Int, String> {
        val request = PasBuildRequest(requirePasBuild(), root.resolve("project.xml"), goals.toList(), profiles)
        val output = CapturingProcessHandler(PasBuildCommandLineBuilder.commandLineFor(request)).runProcess(120_000)
        return output.exitCode to (output.stdout + output.stderr)
    }

    private fun reactor(root: Path): PasBuildReactor =
        PasBuildReactorReader.read(root.resolve("project.xml")) { path ->
            path.takeIf(Files::isRegularFile)?.let(Files::readString)
        } ?: error("the plugin could not read its own fixture")

    private val helper = """
        unit Helper;
        {${'$'}mode objfpc}{${'$'}H+}
        interface
        function Twice(A: Integer): Integer;
        implementation
        function Twice(A: Integer): Integer;
        begin
          Result := A * 2;
        end;
        end.
    """

    private val application = arrayOf(
        "project.xml" to """
            <?xml version="1.0" encoding="UTF-8"?>
            <project>
              <name>demo</name>
              <version>1.0.0</version>
              <build>
                <mainSource>Main.pas</mainSource>
                <executableName>demo</executableName>
                <defines><define>APPDEF</define></defines>
              </build>
              <profiles>
                <profile><id>debug</id><defines><define>DEBUG</define></defines>
                  <compilerOptions><option>-g</option></compilerOptions></profile>
              </profiles>
            </project>""",
        "src/main/pascal/Main.pas" to """
            program Main;
            {${'$'}mode objfpc}{${'$'}H+}
            uses Helper;
            begin
              WriteLn(Twice(21));
            end.""",
    )

    @Test
    fun theExecutableThePlanPredictsIsTheOnePasBuildBuilds() {
        val root = workspace(*application, "src/main/pascal/util/Helper.pas" to helper)
        val plan = PasBuildImport.plan(reactor(root))
        assertNotNull(plan.executable)

        val (exitCode, output) = run(root, "compile")

        assertEquals(output, 0, exitCode)
        assertTrue("PasBuild built ${plan.executable}?\n$output", Files.isExecutable(plan.executable!!))
        assertTrue("target/ is where the plan excludes", plan.excludedRoots.single().let(Files::isDirectory))
    }

    @Test
    fun resolveAgreesWithThePlanOnRootsDefinesAndExecutable() {
        val root = workspace(*application, "src/main/pascal/util/Helper.pas" to helper)
        val plan = PasBuildImport.plan(reactor(root), activeProfiles = listOf("debug"))

        val (exitCode, json) = run(root, "resolve", profiles = listOf("debug"))

        assertEquals(json, 0, exitCode)
        // `source` and `testSource` under "directories", `executable` under "output": the same keys exist elsewhere.
        fun value(section: String, key: String): String? =
            Regex(""""$section"\s*:\s*\{[^}]*?"$key"\s*:\s*"([^"]*)"""").find(json)?.groupValues?.get(1)
        assertEquals(plan.sourceRoots.single(), root.resolve(value("directories", "source")!!))
        assertEquals("the convention, whether the directory exists or not", "src/test/pascal", value("directories", "testSource"))
        assertEquals(plan.executable, root.resolve(value("output", "executable")!!))
        plan.defines.forEach { define -> assertTrue("$define in\n$json", json.contains("\"$define\"")) }
        assertEquals(listOf("APPDEF", "DEBUG"), plan.defines)
    }

    @Test
    fun aCompileErrorIsReadAndItsBareFileNameFindsTheFile() {
        val root = workspace(*application, "src/main/pascal/util/Helper.pas" to helper.replace("A * 2", "A * Two"))

        val (exitCode, output) = run(root, "compile")

        assertTrue("the build must fail:\n$output", exitCode != 0)
        val located = output.lines().mapNotNull(PasBuildDiagnostics::parse)
        val error = located.firstOrNull { it.message.message.contains("Two") }
        assertNotNull("no diagnostic read from:\n$output", error)
        assertEquals("fpc prints the bare name", "Helper.pas", error!!.message.file)
        assertEquals(8, error.message.line)

        val file = root.resolve("src/main/pascal/util/Helper.pas")
        val plan = PasBuildImport.plan(reactor(root))
        assertEquals(file, PasBuildDiagnostics.choose(listOf(file), plan.sourceRoots))
    }

    /**
     * The whole point of the debug profile: what the planner asks PasBuild for is a program gdb can stop
     * in and read a parameter of. A build without `-g` cannot produce the witness.
     */
    @Test
    fun aDebugBuildPlannedByThePluginIsDebuggableWithGdb() {
        val gdb = System.getenv("GDB_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }
        assumeTrue("set GDB_EXECUTABLE too", gdb != null)
        val debuggable = application[0].second.replace("<option>-g</option>", "<option>-g</option><option>-gw3</option><option>-O-</option>")
        val root = workspace("project.xml" to debuggable, application[1], "src/main/pascal/util/Helper.pas" to helper)

        val decision = PasBuildProgramPlanner.decide(
            reactor(root), root.resolve("src/main/pascal/Main.pas"), emptyList(), debugInfo = true, debugProfile = "debug", windows = false,
        )
        assertTrue("$decision", decision is PasBuildProgramDecision.Build)
        val build = decision as PasBuildProgramDecision.Build
        val (exitCode, output) = run(root, "compile", profiles = build.profiles)
        assertEquals(output, 0, exitCode)

        val session = CapturingProcessHandler(
            com.intellij.execution.configurations.GeneralCommandLine(
                gdb!!, "-nx", "-batch", "-ex", "set language pascal", "-ex", "break Helper.pas:8", "-ex", "run", "-ex", "print A",
                build.executable.toString(),
            ).withWorkingDirectory(root),
        ).runProcess(60_000)

        val text = session.stdout + session.stderr
        assertTrue("gdb stopped in Twice and read its parameter?\n$text", Regex("""\$1 = 21\b""").containsMatchIn(text))
    }

    @Test
    fun aReactorIsReadInTheOrderPasBuildBuildsItsDeclaredModules() {
        val root = workspace(
            "project.xml" to """
                <project><name>multi</name><version>1.0.0</version><build><packaging>pom</packaging></build>
                  <modules><module>core</module><module>app</module></modules></project>""",
            "core/project.xml" to "<project><name>core</name><build><packaging>library</packaging></build></project>",
            "core/src/main/pascal/Helper.pas" to helper,
            "app/project.xml" to """
                <project><name>app</name>
                  <build><mainSource>Main.pas</mainSource><executableName>app</executableName></build>
                  <moduleDependencies><module>../core</module></moduleDependencies></project>""",
            "app/src/main/pascal/Main.pas" to application[1].second,
        )
        val plan = PasBuildImport.plan(reactor(root))

        val (exitCode, output) = run(root, "compile")

        assertEquals(output, 0, exitCode)
        assertEquals(root.resolve("app/target/app"), plan.executable)
        assertTrue(output, Files.isExecutable(plan.executable!!))
        assertTrue(
            "the library's generated bootstrap program is under a directory the plan excludes",
            Files.isRegularFile(root.resolve("core/target/bootstrap_program.pas")) &&
                root.resolve("core/target") in plan.excludedRoots,
        )
    }

    /** The plugin's own sequence for an import that asks the tool: request, process, interpretation. */
    private fun resolve(projectFile: Path, profiles: List<String> = emptyList()): PasBuildResolveOutcome {
        val request = PasBuildResolve.requestFor(requirePasBuild(), projectFile, profiles)
        val output = CapturingProcessHandler(PasBuildCommandLineBuilder.commandLineFor(request)).runProcess(120_000)
        return PasBuildResolve.interpret(output.exitCode, output.stdout, output.stderr)
    }

    /**
     * A unit path that leaves the project. The witness is the compiler: the directory the plan calls a
     * library root is the one `pasbuild compile` found `Vendor` in — read against the source directory
     * instead of the project directory it would name a directory that does not exist.
     */
    @Test
    fun aUnitPathOutsideTheProjectBecomesALibraryRootTheCompilerAlsoUses() {
        val root = workspace(
            "app/project.xml" to """
                <?xml version="1.0" encoding="UTF-8"?>
                <project>
                  <name>app</name>
                  <version>1.0.0</version>
                  <build>
                    <mainSource>App.pas</mainSource>
                    <unitPaths><path>../vendor</path></unitPaths>
                  </build>
                </project>""",
            "app/src/main/pascal/App.pas" to """
                program App;
                {${'$'}mode objfpc}{${'$'}H+}
                uses Vendor;
                begin
                  WriteLn(Thrice(14));
                end.""",
            "vendor/Vendor.pas" to helper.replace("Helper", "Vendor").replace("Twice", "Thrice").replace("A * 2", "A * 3"),
        )
        val projectFile = root.resolve("app/project.xml")
        val reactor = PasBuildReactorReader.read(projectFile) { it.takeIf(Files::isRegularFile)?.let(Files::readString) }!!

        val outcome = resolve(projectFile)

        assertTrue(outcome.toString(), outcome is PasBuildResolveOutcome.Resolved)
        val plan = PasBuildImport.plan(reactor, resolved = (outcome as PasBuildResolveOutcome.Resolved).resolved)
        assertEquals(listOf(root.resolve("vendor")), plan.libraryRoots)
        assertEquals(listOf(root.resolve("app/src/main/pascal")), plan.sourceRoots)
        assertEquals(root.resolve("app/target/app"), plan.executable)

        val request = PasBuildRequest(requirePasBuild(), projectFile, listOf("compile"))
        val build = CapturingProcessHandler(PasBuildCommandLineBuilder.commandLineFor(request)).runProcess(120_000)
        assertEquals(build.stdout + build.stderr, 0, build.exitCode)
        assertTrue(Files.isExecutable(plan.executable!!))
    }

    /** `--offline` is in the request: a dependency nobody installed is a reason, not a download. */
    @Test
    fun aDependencyThatIsNotInstalledIsAReasonNotADownload() {
        val root = workspace(
            "project.xml" to """
                <?xml version="1.0" encoding="UTF-8"?>
                <project>
                  <name>needy</name>
                  <version>1.0.0</version>
                  <build><mainSource>Main.pas</mainSource></build>
                  <dependencies><dependency><name>zz-not-installed-anywhere</name><version>9.9.9</version></dependency></dependencies>
                </project>""",
            "src/main/pascal/Main.pas" to "program Main;\nbegin\nend.",
        )

        val outcome = resolve(root.resolve("project.xml"))

        assertTrue(outcome.toString(), outcome is PasBuildResolveOutcome.Failed)
        val reason = (outcome as PasBuildResolveOutcome.Failed).reason
        assertTrue(reason, reason.contains("zz-not-installed-anywhere") && reason.contains("offline"))
    }

    /** What the wizard writes is a project PasBuild builds, with the debug profile the IDE's Debug adds. */
    @Test
    fun theWizardsProjectBuildsWithItsDebugProfile() {
        val root = workspace()
        val main = PasBuildScaffold.create(root, "wizard demo", createMainProgram = true)!!
        val decision = PasBuildProgramPlanner.decide(
            reactor(root), main, emptyList(), debugInfo = true, debugProfile = "debug", windows = false,
        ) as PasBuildProgramDecision.Build

        val (exitCode, output) = run(root, "compile", profiles = decision.profiles)

        assertEquals(output, 0, exitCode)
        assertTrue("PasBuild built ${decision.executable}?\n$output", Files.isExecutable(decision.executable))
    }

    @Test
    fun theProbeReadsTheVersionOfTheRealTool() {
        val result = PasBuildProbe.probe(requirePasBuild())

        assertTrue(result.toString(), result is PasBuildProbeResult.Found)
        val version = (result as PasBuildProbeResult.Found).version
        assertTrue("a dotted number, not the compiler's: $version", Regex("""\d+\.\d+(\.\d+)*""").matches(version))
        val (_, banner) = run(workspace(*application), "--version")
        assertTrue("$version in the tool's own banner\n$banner", banner.contains("PasBuild version $version"))
    }

    /**
     * PasBuild driving Blaise (ADR-0004). Needs `BLAISE_EXECUTABLE` as well. The command line is the one a
     * run configuration builds for a Blaise project; the witnesses are the executable the *plan* predicts,
     * which prints what only the Blaise branch prints, and a failure the plugin's reader places.
     */
    @Test
    fun `a project that declares blaise is imported as one and built with the configured binary`() {
        val blaise = System.getenv("BLAISE_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }
        assumeTrue("set BLAISE_EXECUTABLE too", blaise != null)
        val root = workspace(
            "project.xml" to """
                <?xml version="1.0" encoding="UTF-8"?>
                <project>
                  <name>viablaise</name>
                  <version>1.0.0</version>
                  <build><mainSource>Main.pas</mainSource><executableName>viablaise</executableName></build>
                  <compilers><compiler><name>blaise</name></compiler></compilers>
                </project>
            """,
            "src/main/pascal/Main.pas" to "program Main;\nbegin\n  {${'$'}IFDEF BLAISE}WriteLn('by blaise');{${'$'}ENDIF}\n  {${'$'}IFDEF FPC}WriteLn('by fpc');{${'$'}ENDIF}\nend.",
        )
        val plan = PasBuildImport.plan(reactor(root))
        assertEquals(com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE, plan.compiler)

        val toolchain = com.activemind.intellij.pascal.toolchain.PascalToolchainState().apply { blaiseExecutablePath = blaise!! }
        val compiler = PasBuildCompilerChoice.executableFor(toolchain, plan.compiler!!)
        fun compile(): com.intellij.execution.process.ProcessOutput = CapturingProcessHandler(
            PasBuildCommandLineBuilder.commandLineFor(
                PasBuildRequest(requirePasBuild(), root.resolve("project.xml"), listOf("compile"), compiler = compiler),
            ),
        ).runProcess(120_000)

        val built = compile()
        assertEquals(built.stdout + built.stderr, 0, built.exitCode)
        assertTrue("${plan.executable}", Files.isRegularFile(plan.executable!!))
        assertEquals(
            "by blaise",
            CapturingProcessHandler(com.intellij.execution.configurations.GeneralCommandLine(plan.executable.toString())).runProcess(30_000).stdout.trim(),
        )

        Files.writeString(root.resolve("src/main/pascal/Main.pas"), "program Main;\nbegin\n  WriteLn(Nope);\nend.\n")
        val failed = compile()
        val located = (failed.stdoutLines + failed.stderrLines).mapNotNull(PasBuildDiagnostics::parse).single()
        assertEquals("Main", located.message.unit)
        assertEquals(3, located.message.line)
    }

    private fun runProgram(executable: Path): String =
        CapturingProcessHandler(com.intellij.execution.configurations.GeneralCommandLine(executable.toString())).runProcess(30_000).stdout.trim()

    /** The wizard's other shapes (1.50.0): a library, and a root with a library module and the program that uses it. */
    @Test
    fun theWizardsLibraryAndModulesBuild() {
        val library = workspace()
        PasBuildScaffold.create(library, "my lib", createMainProgram = false, kind = com.activemind.intellij.pascal.project.PascalProjectKind.LIBRARY)
        val (libraryExit, libraryOutput) = run(library, "compile")
        assertEquals(libraryOutput, 0, libraryExit)

        val modules = workspace()
        val program = PasBuildScaffold.create(modules, "demo", createMainProgram = true, kind = com.activemind.intellij.pascal.project.PascalProjectKind.MODULES)!!
        val decision = PasBuildProgramPlanner.decide(
            reactor(modules), program, emptyList(), debugInfo = true, debugProfile = "debug", windows = false,
        ) as PasBuildProgramDecision.Build

        val (exitCode, output) = run(modules, "compile", profiles = decision.profiles)

        assertEquals(output, 0, exitCode)
        assertEquals("the program of app, using the unit of core", "Hello, App", runProgram(decision.executable))
    }

    /** The same shapes for Blaise: the file names its compiler, and PasBuild is handed the configured binary. */
    @Test
    fun theWizardsBlaiseProjectsBuildWithTheConfiguredBinary() {
        val blaise = System.getenv("BLAISE_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }
        assumeTrue("set BLAISE_EXECUTABLE too", blaise != null)
        val kind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE
        val toolchain = com.activemind.intellij.pascal.toolchain.PascalToolchainState().apply { blaiseExecutablePath = blaise!! }
        fun build(root: Path): Path? {
            val plan = PasBuildImport.plan(reactor(root))
            assertEquals("the import reads the compiler the wizard wrote", kind, plan.compiler)
            val built = CapturingProcessHandler(
                PasBuildCommandLineBuilder.commandLineFor(
                    PasBuildRequest(
                        requirePasBuild(), root.resolve("project.xml"), listOf("compile"),
                        compiler = PasBuildCompilerChoice.executableFor(toolchain, kind),
                    ),
                ),
            ).runProcess(120_000)
            assertEquals(built.stdout + built.stderr, 0, built.exitCode)
            return plan.executable
        }

        val single = workspace()
        PasBuildScaffold.create(single, "wizard demo", createMainProgram = true, compiler = kind)
        assertEquals("Hello from wizard demo", runProgram(build(single)!!))

        val modules = workspace()
        PasBuildScaffold.create(modules, "demo", createMainProgram = true, compiler = kind, kind = com.activemind.intellij.pascal.project.PascalProjectKind.MODULES)
        assertEquals("Hello, App", runProgram(build(modules)!!))

        val library = workspace()
        PasBuildScaffold.create(library, "lib", createMainProgram = false, compiler = kind, kind = com.activemind.intellij.pascal.project.PascalProjectKind.LIBRARY)
        build(library)
    }
}
