package com.activemind.intellij.pascal.run

import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import com.intellij.execution.ExecutionException
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.SystemInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * The build step shared by Run and Debug (1.37.0).
 *
 * Run and Debug compile the same program with the same settings; the only difference is that a debug
 * build carries debug information. Extracting the step is what keeps the two from drifting — the fields
 * the run state once dropped (`docs/HISTORY.md`, 1.9.x) would otherwise have to be remembered twice.
 *
 * The stub compiler records its arguments, so the assertion is on what fpc would have received.
 */
class PascalProgramBuildTest : BasePlatformTestCase() {

    private lateinit var workDirectory: Path

    override fun setUp() {
        super.setUp()
        workDirectory = Files.createTempDirectory("pascal-program-build")
        PascalToolchainSettings.getInstance(project).loadState(PascalToolchainState())
    }

    override fun tearDown() {
        try {
            PascalToolchainSettings.getInstance(project).loadState(PascalToolchainState())
            workDirectory.toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    /** The debug flags come AFTER the user's extra arguments, because fpc keeps the last of two conflicting flags. */
    fun testADebugBuildAddsTheDebugFlagsAfterTheExtraArguments() {
        if (SystemInfo.isWindows) return
        PascalToolchainSettings.getInstance(project).state.extraArguments = "-O2"

        val program = PascalProgramBuild.build(configuration(), debugInfo = true)

        assertTrue(Files.isRegularFile(program.executable))
        val arguments = compilerArguments()
        for (flag in listOf("-g", "-gw3", "-O-")) {
            assertTrue("$flag missing: $arguments", arguments.contains(flag))
            assertTrue("$flag must follow -O2: $arguments", arguments.indexOf(flag) > arguments.indexOf("-O2"))
        }
    }

    fun testARunBuildCarriesNoDebugFlags() {
        if (SystemInfo.isWindows) return
        PascalToolchainSettings.getInstance(project).state.extraArguments = "-O2"

        PascalProgramBuild.build(configuration(), debugInfo = false)

        val arguments = compilerArguments()
        assertFalse(arguments.toString(), arguments.any { it == "-g" || it == "-gw3" || it == "-O-" })
    }

    /** Same contract as the run state: the platform calls from the EDT, and the wait must not happen there. */
    fun testTheBuildDoesNotWaitForTheCompilerOnTheEdt() {
        if (SystemInfo.isWindows) return
        assertTrue(ApplicationManager.getApplication().isDispatchThread)

        val program = PascalProgramBuild.build(configuration(), debugInfo = true)

        assertEquals(workDirectory, program.workingDirectory)
        assertEquals("", program.programArguments)
    }

    /**
     * Blaise blames the program by its declared name, not by a file (ADR-0004): the failure the user reads
     * must still say where — here the main source, whose `program` is the one named.
     */
    fun testABlaiseErrorThatNamesTheProgramIsReportedAtItsFile() {
        if (SystemInfo.isWindows) return
        val mainSource = workDirectory.resolve("Bad.pas")
        Files.writeString(mainSource, "program Hello;\nbegin\n  WriteLn(M);\nend.\n")
        val blaise = workDirectory.resolve("blaise-stub.sh")
        Files.writeString(
            blaise,
            """
            #!/bin/sh
            printf '%s\n' "${'$'}@" > "$recordedArguments"
            echo '{"severity":"error","kind":"semantic","message":"Undeclared identifier M","line":3,"col":11,"unit":"Hello"}'
            echo '{"severity":"error","kind":"semantic","message":"Lost","line":1,"col":1,"unit":"Elsewhere"}'
            exit 1
            """.trimIndent(),
        )
        blaise.toFile().setExecutable(true)
        val settings = PascalToolchainSettings.getInstance(project)
        settings.compilerKind = PascalCompilerKind.BLAISE
        settings.state.blaiseExecutablePath = blaise.toString()
        val configuration = PascalRunConfigurationType().configurationFactories.single()
            .createTemplateConfiguration(project) as PascalRunConfiguration
        configuration.mainSourcePath = mainSource.toString()
        configuration.buildBeforeRun = true

        val failure = try {
            PascalProgramBuild.build(configuration, debugInfo = false)
            null
        } catch (e: ExecutionException) {
            e
        }

        assertNotNull("a build that exits 1 has failed", failure)
        val text = failure!!.message.orEmpty()
        assertTrue(text, text.contains("$mainSource(3,11) Error: Undeclared identifier M"))
        assertTrue(text, text.contains("Error: Lost (Elsewhere, line 1, column 1)"))
        assertEquals("the compiler invoked is Blaise, in Blaise's words", "--source", compilerArguments().first())
    }

    private fun configuration(): PascalRunConfiguration {
        val mainSource = workDirectory.resolve("demo.lpr")
        Files.writeString(mainSource, "program demo;\nbegin\nend.\n")
        PascalToolchainSettings.getInstance(project).fpcExecutablePath = stubCompiler().toString()

        val configuration = PascalRunConfigurationType().configurationFactories.single()
            .createTemplateConfiguration(project) as PascalRunConfiguration
        configuration.mainSourcePath = mainSource.toString()
        configuration.buildBeforeRun = true
        return configuration
    }

    private fun stubCompiler(): Path {
        val script = workDirectory.resolve("fpc-stub.sh")
        Files.writeString(
            script,
            """
            #!/bin/sh
            : > "$recordedArguments"
            for argument in "${'$'}@"; do
              echo "${'$'}argument" >> "$recordedArguments"
              source="${'$'}argument"
            done
            base="${'$'}{source%.*}"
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
