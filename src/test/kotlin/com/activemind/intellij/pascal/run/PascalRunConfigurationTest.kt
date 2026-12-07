package com.activemind.intellij.pascal.run

import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files

/**
 * Run configuration validation and persistence (CLAUDE.md §15.7, §15.10).
 *
 * Validation is asserted rather than the run itself: the point is that the user learns what is missing
 * *before* pressing Run, and that requires no compiler to test.
 */
class PascalRunConfigurationTest : BasePlatformTestCase() {

    private fun newConfiguration(): PascalRunConfiguration {
        val type = PascalRunConfigurationType()
        val factory = type.configurationFactories.single()
        return factory.createTemplateConfiguration(project) as PascalRunConfiguration
    }

    /** Explicit try/catch: the inherited JUnit3 `assertThrows` does not hand back the exception. */
    private fun errorFrom(configuration: PascalRunConfiguration): String {
        try {
            configuration.checkConfiguration()
        } catch (e: RuntimeConfigurationError) {
            return e.message.orEmpty()
        }
        fail("expected a RuntimeConfigurationError")
        return ""
    }

    fun testAnEmptyConfigurationReportsTheMissingMainSource() {
        val message = errorFrom(newConfiguration())
        assertTrue("the message must name what to do, got '$message'",
            message.contains("main program source"))
    }

    fun testAMainSourceThatDoesNotExistIsReported() {
        val configuration = newConfiguration()
        configuration.mainSourcePath = "/nowhere/absent.lpr"

        assertTrue(errorFrom(configuration).contains("does not exist"))
    }

    fun testAMissingCompilerIsReportedEvenWhenTheSourceIsFine() {
        val source = Files.createTempFile("main", ".lpr")
        try {
            val configuration = newConfiguration()
            configuration.mainSourcePath = source.toString()
            PascalToolchainSettings.getInstance(project).fpcExecutablePath = ""

            val message = errorFrom(configuration)
            assertTrue(
                "the user must be pointed at the settings page, got '$message'",
                message.contains("Free Pascal"),
            )
        } finally {
            Files.deleteIfExists(source)
        }
    }

    override fun tearDown() {
        try {
            // The light project is shared: a Blaise project must not be the next test's.
            PascalToolchainSettings.getInstance(project).loadState(com.activemind.intellij.pascal.toolchain.PascalToolchainState())
        } finally {
            super.tearDown()
        }
    }

    /** The compiler asked for is the one the project builds with (ADR-0004), and the message names it. */
    fun testABlaiseProjectIsAskedForBlaiseNotForFreePascal() {
        val source = Files.createTempFile("main", ".pas")
        try {
            val configuration = newConfiguration()
            configuration.mainSourcePath = source.toString()
            val settings = PascalToolchainSettings.getInstance(project)
            settings.fpcExecutablePath = "/usr/bin/fpc"
            settings.compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE

            val message = errorFrom(configuration)
            assertTrue(message, message.contains("Blaise"))

            settings.state.blaiseExecutablePath = "/opt/blaise/blaise"
            configuration.checkConfiguration() // must not throw
        } finally {
            Files.deleteIfExists(source)
        }
    }

    /**
     * Blaise has no include files, so include paths cannot be passed to it: the configuration says so
     * instead of letting a stored setting silently do nothing. A warning — the build still runs.
     */
    fun testIncludePathsUnderBlaiseAreAWarningNotASilence() {
        val source = Files.createTempFile("main", ".pas")
        try {
            val configuration = newConfiguration()
            configuration.mainSourcePath = source.toString()
            val settings = PascalToolchainSettings.getInstance(project)
            settings.state.includePaths = mutableListOf("/project/inc", " ", "/project/inc2")
            settings.fpcExecutablePath = "/usr/bin/fpc"
            configuration.checkConfiguration() // Free Pascal takes them: nothing to say

            settings.compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE
            settings.state.blaiseExecutablePath = "/opt/blaise/blaise"
            val warning = try {
                configuration.checkConfiguration()
                null
            } catch (e: com.intellij.execution.configurations.RuntimeConfigurationWarning) {
                e.message
            }
            assertNotNull("two include paths that Blaise will never see", warning)
            assertTrue(warning, warning!!.contains("2 include paths"))
        } finally {
            Files.deleteIfExists(source)
        }
    }

    fun testAFullyConfiguredConfigurationValidates() {
        val source = Files.createTempFile("main", ".lpr")
        val compiler = Files.createTempFile("fpc", "")
        try {
            compiler.toFile().setExecutable(true)
            val configuration = newConfiguration()
            configuration.mainSourcePath = source.toString()
            PascalToolchainSettings.getInstance(project).fpcExecutablePath = compiler.toString()

            configuration.checkConfiguration() // must not throw
        } finally {
            Files.deleteIfExists(source)
            Files.deleteIfExists(compiler)
        }
    }

    fun testOptionsRoundTrip() {
        val configuration = newConfiguration()
        configuration.mainSourcePath = "/p/main.lpr"
        configuration.programArguments = "--verbose x"
        configuration.workingDirectory = "/p"
        configuration.buildBeforeRun = false

        assertEquals("/p/main.lpr", configuration.mainSourcePath)
        assertEquals("--verbose x", configuration.programArguments)
        assertEquals("/p", configuration.workingDirectory)
        assertFalse(configuration.buildBeforeRun)
    }

    fun testBuildBeforeRunDefaultsToOn() {
        assertTrue("a run that silently skipped the build would be baffling", newConfiguration().buildBeforeRun)
    }

    fun testTheConfigurationTypeIsRegisteredWithOneFactory() {
        val type = PascalRunConfigurationType()
        assertEquals(1, type.configurationFactories.size)
        assertEquals("PASCAL_RUN_CONFIGURATION", type.id)
    }

    /** Toolchain settings are per project and must survive a round trip through their state object. */
    fun testToolchainSettingsPersist() {
        val settings = PascalToolchainSettings.getInstance(project)
        settings.fpcExecutablePath = "/usr/bin/fpc"
        settings.mode = com.activemind.intellij.pascal.toolchain.PascalMode.DELPHI

        val state = settings.state
        val restored = PascalToolchainSettings()
        restored.loadState(state)

        assertEquals("/usr/bin/fpc", restored.fpcExecutablePath)
        assertEquals(com.activemind.intellij.pascal.toolchain.PascalMode.DELPHI, restored.mode)
    }

    /** Whitespace around a path is a copy-paste artefact, not part of the path. */
    fun testPathsAreTrimmed() {
        val settings = PascalToolchainSettings.getInstance(project)
        settings.fpcExecutablePath = "  /usr/bin/fpc  "
        assertEquals("/usr/bin/fpc", settings.fpcExecutablePath)
    }
}
