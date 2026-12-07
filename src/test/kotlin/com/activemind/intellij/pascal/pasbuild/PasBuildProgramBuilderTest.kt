package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.run.PascalProgramBuild
import com.activemind.intellij.pascal.run.PascalRunConfiguration
import com.activemind.intellij.pascal.run.PascalRunConfigurationType
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.util.SystemInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import org.junit.Assert
import org.junit.function.ThrowingRunnable
import java.nio.file.Files
import java.nio.file.Path

/**
 * Run and Debug building through PasBuild, end to end with a stub `pasbuild` that records its arguments
 * and leaves the executable where the real one does. The real tool is `PasBuildIntegrationTest`'s.
 */
class PasBuildProgramBuilderTest : BasePlatformTestCase() {

    private lateinit var root: Path

    override fun setUp() {
        super.setUp()
        root = Files.createTempDirectory("pasbuild-program").toRealPath()
        PascalToolchainSettings.getInstance(project).loadState(PascalToolchainState().apply { targetOs = "linux"; targetCpu = "x86_64" })
        PasBuildSettings.getInstance(project).loadState(PasBuildState())
    }

    override fun tearDown() {
        try {
            PasBuildSettings.getInstance(project).loadState(PasBuildState())
            PascalToolchainSettings.getInstance(project).loadState(PascalToolchainState())
            root.toFile().deleteRecursively()
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    private val recorded: Path get() = root.resolve("arguments.txt")

    private fun stubPasBuild(exitCode: Int = 0): Path {
        val script = root.resolve("pasbuild-stub.sh")
        Files.writeString(
            script,
            """
            #!/bin/sh
            printf '%s\n' "${'$'}@" > "$recorded"
            if [ $exitCode -ne 0 ]; then
              echo '[ERROR] Main.pas(3,1) Error: Identifier not found "Nope"'
              echo '[ERROR] Goal failed: compile'
              exit $exitCode
            fi
            mkdir -p target
            printf '#!/bin/sh\nexit 0\n' > target/demo
            chmod +x target/demo
            """.trimIndent(),
        )
        script.toFile().setExecutable(true)
        return script
    }

    private fun imported(profiles: String = DEBUG_PROFILE, exitCode: Int = 0): PascalRunConfiguration {
        Files.writeString(
            root.resolve("project.xml"),
            "<project><name>demo</name><build><mainSource>Main.pas</mainSource><executableName>demo</executableName></build>" +
                "<profiles>$profiles</profiles></project>",
        )
        val main = root.resolve("src/main/pascal/Main.pas")
        Files.createDirectories(main.parent)
        Files.writeString(main, "program Main;\nbegin\nend.\n")

        PasBuildSettings.getInstance(project).state.apply {
            projectFilePath = root.resolve("project.xml").toString()
            pasbuildExecutablePath = stubPasBuild(exitCode).toString()
        }
        return (PascalRunConfigurationType().configurationFactories.single().createTemplateConfiguration(project) as PascalRunConfiguration)
            .apply {
                mainSourcePath = main.toString()
                buildWithPasBuild = true
            }
    }

    fun testRunBuildsWithPasBuildAndStartsWhatItBuilt() {
        if (SystemInfo.isWindows) return
        assertTrue(ApplicationManager.getApplication().isDispatchThread)

        val program = PascalProgramBuild.build(imported(), debugInfo = false)

        assertEquals(root.resolve("target/demo"), program.executable)
        assertEquals(listOf("compile"), Files.readAllLines(recorded))
    }

    /** Run builds with the same binary the editor is configured for, not whichever PasBuild finds (ADR-0004). */
    fun testRunUnderBlaiseTellsPasBuildWhichBlaise() {
        if (SystemInfo.isWindows) return
        val configuration = imported()
        PascalToolchainSettings.getInstance(project).apply {
            compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE
            state.blaiseExecutablePath = "/opt/blaise/blaise"
        }

        PascalProgramBuild.build(configuration, debugInfo = false)

        assertEquals(listOf("compile", "--compiler", "/opt/blaise/blaise"), Files.readAllLines(recorded))
    }

    fun testDebugAddsTheDebugProfile() {
        if (SystemInfo.isWindows) return

        PascalProgramBuild.build(imported(), debugInfo = true)

        assertEquals(listOf("compile", "-p", "debug"), Files.readAllLines(recorded))
    }

    fun testDebugWithoutADebugProfileIsRefusedBeforeAnythingRuns() {
        if (SystemInfo.isWindows) return
        val configuration = imported(profiles = "")

        val error = Assert.assertThrows(ExecutionException::class.java, ThrowingRunnable { PascalProgramBuild.build(configuration, debugInfo = true) })

        assertTrue(error.message, error.message.orEmpty().contains("<id>debug</id>"))
        assertFalse("pasbuild must not have been started", Files.exists(recorded))
    }

    fun testAFailedBuildCarriesTheCompilerDiagnostic() {
        if (SystemInfo.isWindows) return
        val configuration = imported(exitCode = 1)

        val error = Assert.assertThrows(ExecutionException::class.java, ThrowingRunnable { PascalProgramBuild.build(configuration, debugInfo = false) })

        assertTrue(error.message, error.message.orEmpty().contains("Main.pas(3,1)"))
        assertFalse("PasBuild's own summary lines are not the diagnostic", error.message.orEmpty().contains("Goal failed"))
    }

    fun testTheConfigurationIsCheckedAgainstPasBuildNotAgainstFpc() {
        val configuration = imported()
        assertEquals("no fpc configured, and none needed", "", PascalToolchainSettings.getInstance(project).fpcExecutablePath)
        configuration.checkConfiguration()

        PasBuildSettings.getInstance(project).state.projectFilePath = ""
        val error = Assert.assertThrows(RuntimeConfigurationError::class.java, ThrowingRunnable { configuration.checkConfiguration() })
        assertTrue(error.localizedMessage, error.localizedMessage.contains("Import PasBuild Project"))
    }

    private companion object {
        const val DEBUG_PROFILE =
            "<profile><id>debug</id><compilerOptions><option>-g</option><option>-gw3</option><option>-O-</option></compilerOptions></profile>"
    }
}
