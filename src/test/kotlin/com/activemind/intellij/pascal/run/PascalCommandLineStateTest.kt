package com.activemind.intellij.pascal.run

import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import com.intellij.execution.executors.DefaultRunExecutor
import com.intellij.execution.runners.ExecutionEnvironmentBuilder
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.SystemInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * The build step must not wait for the compiler on the EDT (CLAUDE.md §4.4, §0-bis point 3).
 *
 * Since the 2026.1 cycle `OSProcessHandler.waitFor()` logs an error when it is called from the EDT or
 * under a read lock, and the platform calls `startProcess()` from the EDT — so a compile that blocks
 * there both freezes the UI and floods the log. The test framework turns that logged error into a
 * failure, which is exactly the reproduction: these tests run on the EDT, so a synchronous compile fails
 * them without any assertion of ours.
 *
 * A stub compiler stands in for fpc: the point under test is *where* the compiler is waited for, not
 * what it produces.
 */
class PascalCommandLineStateTest : BasePlatformTestCase() {

    private lateinit var workDirectory: Path

    override fun setUp() {
        super.setUp()
        workDirectory = Files.createTempDirectory("pascal-run-state")
        // The light project — and so its toolchain service — is shared by every test in this class.
        PascalToolchainSettings.getInstance(project).loadState(PascalToolchainState())
    }

    override fun tearDown() {
        try {
            workDirectory.toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    fun testBuildingDoesNotWaitForTheCompilerOnTheEdt() {
        if (SystemInfo.isWindows) return // the stub compiler is a shell script

        assertTrue(
            "the test only reproduces the platform's calling context while it runs on the EDT",
            ApplicationManager.getApplication().isDispatchThread,
        )
        val state = configuredState(compilerExitCode = 0)

        val handler = state.startProcess()
        try {
            assertNotNull(handler)
        } finally {
            handler.destroyProcess()
            handler.waitFor(10_000)
        }
    }

    /** A failed build must still report through an exception, not by hanging or by logging an error. */
    fun testAFailedBuildReportsTheCompilerDiagnostics() {
        if (SystemInfo.isWindows) return

        val state = configuredState(compilerExitCode = 1)

        try {
            state.startProcess()
            fail("a compiler failure must abort the run")
        } catch (e: com.intellij.execution.ExecutionException) {
            assertTrue(
                "the diagnostics must reach the user, got '${e.message}'",
                e.message.orEmpty().contains("Identifier not found"),
            )
        }
    }

    /**
     * The project's configured build must be the build that runs (CLAUDE.md §15.2, §15.5).
     *
     * These fields are not hand-typed curiosities: the new project wizard writes the source directory
     * and the output directories, the Lazarus import writes the search paths, the defines and the
     * target. Dropping them means a project the plugin itself created builds differently from the way
     * it was set up, and a program spread over more than one directory does not build at all.
     */
    fun testTheConfiguredBuildIsTheBuildThatRuns() {
        if (SystemInfo.isWindows) return

        val settings = PascalToolchainSettings.getInstance(project).state
        settings.unitPaths = mutableListOf(workDirectory.resolve("units").toString())
        settings.includePaths = mutableListOf(workDirectory.resolve("inc").toString())
        settings.libraryPaths = mutableListOf(workDirectory.resolve("lib").toString())
        settings.outputUnitDirectory = workDirectory.resolve("out/units").toString()
        settings.outputExecutableDirectory = workDirectory.resolve("out/bin").toString()
        settings.defines = mutableListOf("DEBUG")
        settings.extraArguments = "-O2"

        val state = configuredState(compilerExitCode = 0)
        val handler = state.startProcess()
        handler.destroyProcess()
        handler.waitFor(10_000)

        val arguments = compilerArguments()
        assertTrue(arguments.toString(), arguments.contains("-Fu${workDirectory.resolve("units")}"))
        assertTrue(arguments.toString(), arguments.contains("-Fi${workDirectory.resolve("inc")}"))
        assertTrue(arguments.toString(), arguments.contains("-Fl${workDirectory.resolve("lib")}"))
        assertTrue(arguments.toString(), arguments.contains("-FU${workDirectory.resolve("out/units")}"))
        assertTrue(arguments.toString(), arguments.contains("-FE${workDirectory.resolve("out/bin")}"))
        assertTrue(arguments.toString(), arguments.contains("-dDEBUG"))
        assertTrue(arguments.toString(), arguments.contains("-O2"))
    }

    /**
     * A relative output directory must be looked for where the compiler put it.
     *
     * fpc resolves `-FE` against its own working directory; resolving it against the IDE's instead
     * would report a build that succeeded as "Compilation failed", with nothing in the output to say
     * why. Reaching the run step at all is the assertion.
     */
    fun testARelativeOutputDirectoryIsResolvedAgainstTheWorkingDirectory() {
        if (SystemInfo.isWindows) return

        PascalToolchainSettings.getInstance(project).state.outputExecutableDirectory = "bin"

        val state = configuredState(compilerExitCode = 0)
        val handler = state.startProcess()
        handler.destroyProcess()
        handler.waitFor(10_000)

        assertTrue(
            "the executable must be found under the working directory",
            Files.isRegularFile(workDirectory.resolve("bin/demo")),
        )
    }

    private fun configuredState(compilerExitCode: Int): PascalCommandLineState {
        val mainSource = workDirectory.resolve("demo.lpr")
        Files.writeString(mainSource, "program demo;\nbegin\nend.\n")

        PascalToolchainSettings.getInstance(project).fpcExecutablePath =
            stubCompiler(compilerExitCode).toString()

        val type = PascalRunConfigurationType()
        val configuration = type.configurationFactories.single()
            .createTemplateConfiguration(project) as PascalRunConfiguration
        configuration.mainSourcePath = mainSource.toString()
        configuration.buildBeforeRun = true

        val environment = ExecutionEnvironmentBuilder(project, DefaultRunExecutor.getRunExecutorInstance())
            .runProfile(configuration)
            .build()

        return PascalCommandLineState(configuration, environment)
    }

    /**
     * A script that behaves like fpc closely enough: it records the arguments it was given, honours
     * `-FE` when placing the executable, and on failure prints a diagnostic in fpc's format.
     *
     * Honouring `-FE` is what makes the recording trustworthy — a stub that ignored it would let a
     * build that passes `-FE` and one that drops it end in exactly the same place.
     */
    private fun stubCompiler(exitCode: Int): Path {
        val script = workDirectory.resolve("fpc-stub.sh")
        Files.writeString(
            script,
            """
            #!/bin/sh
            : > "$recordedArguments"
            for argument in "${'$'}@"; do
              echo "${'$'}argument" >> "$recordedArguments"
              case "${'$'}argument" in
                -FE*) executableDirectory="${'$'}{argument#-FE}" ;;
              esac
              source="${'$'}argument"
            done
            if [ "$exitCode" -ne 0 ]; then
              echo "${'$'}source(3,1) Error: Identifier not found \"Missing\""
              exit $exitCode
            fi
            base="${'$'}{source%.*}"
            if [ -n "${'$'}executableDirectory" ]; then
              base="${'$'}executableDirectory/${'$'}(basename "${'$'}base")"
            fi
            printf '#!/bin/sh\nexit 0\n' > "${'$'}base"
            chmod +x "${'$'}base"
            exit 0
            """.trimIndent(),
        )
        script.toFile().setExecutable(true)
        return script
    }

    private val recordedArguments: Path get() = workDirectory.resolve("arguments.txt")

    private fun compilerArguments(): List<String> = Files.readAllLines(recordedArguments)
}
