package com.activemind.intellij.pascal.lazarus

import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.openapi.util.io.FileUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.io.File

/**
 * What the lazbuild configuration refuses to run (CLAUDE.md §16.5).
 *
 * Validation exists so the reason appears in the configuration dialog rather than as a failed build: the
 * three ways this can be wrong — no project file, a path that is not there, a file that is not a Lazarus
 * project — are all things someone can fix before pressing Run.
 */
class LazbuildRunConfigurationTest : BasePlatformTestCase() {

    /**
     * A real directory on disk, because validation asks the filesystem — the light fixture's temp
     * directory is an in-memory VFS that `java.nio.file` cannot see.
     */
    private val workDirectory: File by lazy { FileUtil.createTempDirectory("lazbuild-test", null) }

    override fun tearDown() {
        try {
            FileUtil.delete(workDirectory)
        } finally {
            super.tearDown()
        }
    }

    private fun configuration(): LazbuildRunConfiguration {
        val type = LazbuildRunConfigurationType()
        val factory = type.configurationFactories.single()
        return factory.createTemplateConfiguration(project) as LazbuildRunConfiguration
    }

    private fun errorFrom(configuration: LazbuildRunConfiguration): String? =
        runCatching { configuration.checkConfiguration() }
            .exceptionOrNull()
            ?.let { (it as? RuntimeConfigurationError)?.message ?: throw it }

    fun testAConfigurationWithNoProjectFileIsRefused() {
        val error = errorFrom(configuration())
        assertNotNull("an empty configuration must not be runnable", error)
        assertTrue(error!!, error.contains(".lpi"))
    }

    fun testAProjectFileThatDoesNotExistIsRefused() {
        val configuration = configuration().apply { projectFilePath = "/nowhere/absent.lpi" }
        assertTrue(errorFrom(configuration)!!.contains("absent.lpi"))
    }

    fun testAFileThatIsNotALazarusProjectIsRefused() {
        val pascalSource = File(workDirectory, "demo.pas")
        pascalSource.writeText("unit Demo; interface implementation end.")

        val configuration = configuration().apply { projectFilePath = pascalSource.path }
        val error = errorFrom(configuration)

        assertNotNull("a .pas is not something lazbuild builds", error)
        assertTrue(error!!, error.contains("demo.pas"))
    }

    fun testAValidProjectFileIsAcceptedWhenLazbuildCanBeFound() {
        val projectFile = File(workDirectory, "demo.lpi")
        projectFile.writeText("<CONFIG/>")

        val configuration = configuration().apply { projectFilePath = projectFile.path }
        val error = errorFrom(configuration)

        // Without a lazbuild anywhere, the only remaining complaint must be about lazbuild itself.
        if (error != null) {
            assertTrue("the only thing left to complain about is lazbuild: $error", error.contains("lazbuild"))
        }
    }

    fun testAConfiguredLazbuildThatIsNotExecutableIsRefused() {
        val projectFile = File(workDirectory, "demo.lpi")
        projectFile.writeText("<CONFIG/>")

        val configuration = configuration().apply {
            projectFilePath = projectFile.path
            lazbuildPath = "/nowhere/lazbuild"
        }
        assertTrue(errorFrom(configuration)!!.contains("lazbuild"))
    }
}
