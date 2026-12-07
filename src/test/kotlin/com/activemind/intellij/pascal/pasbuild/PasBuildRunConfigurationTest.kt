package com.activemind.intellij.pascal.pasbuild

import com.intellij.execution.RunManager
import com.intellij.execution.configurations.ConfigurationTypeUtil
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.filters.OpenFileHyperlinkInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

class PasBuildRunConfigurationTest : BasePlatformTestCase() {

    private lateinit var directory: Path
    private lateinit var tool: Path

    override fun setUp() {
        super.setUp()
        directory = Files.createTempDirectory("pasbuild-run")
        tool = Files.createFile(directory.resolve("pasbuild"))
        tool.toFile().setExecutable(true)
    }

    override fun tearDown() {
        try {
            PasBuildSettings.getInstance(project).loadState(PasBuildState())
            directory.toFile().deleteRecursively()
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    /** From the extension point, as the Run dialog obtains it: a class that is not registered is not found. */
    private fun configuration(): PasBuildRunConfiguration {
        val type = ConfigurationTypeUtil.findConfigurationType(PasBuildRunConfigurationType::class.java)
        return RunManager.getInstance(project)
            .createConfiguration("pasbuild", type.configurationFactories.single()).configuration as PasBuildRunConfiguration
    }

    private fun projectFile(): Path =
        Files.writeString(directory.resolve("project.xml"), "<project><build><mainSource>Main.pas</mainSource></build></project>")

    private fun errorFrom(configuration: PasBuildRunConfiguration): String? =
        try {
            configuration.checkConfiguration()
            null
        } catch (e: RuntimeConfigurationError) {
            e.localizedMessage
        }

    fun testANewConfigurationCompiles() {
        assertEquals(listOf("compile"), configuration().goalList())
    }

    fun testAConfigurationWithNoProjectFileIsRefused() {
        assertNotNull(errorFrom(configuration()))
    }

    fun testAnUnknownGoalIsRefusedByName() {
        val configuration = configuration().apply {
            projectFilePath = projectFile().toString()
            pasbuildPath = tool.toString()
            goals = "compile, deploy"
        }
        assertTrue(errorFrom(configuration).orEmpty().contains("deploy"))
    }

    fun testAValidConfigurationIsAcceptedAndBecomesTheRequestItDescribes() {
        val configuration = configuration().apply {
            projectFilePath = projectFile().toString()
            pasbuildPath = tool.toString()
            goals = "clean test"
            profiles = "debug, logging"
            moduleName = "app"
            verbose = true
        }

        assertNull(errorFrom(configuration))
        assertEquals(
            listOf("clean", "test", "-p", "debug,logging", "-m", "app", "-v"),
            PasBuildCommandLineBuilder.argumentsFor(configuration.request()!!),
        )
    }

    fun testTheExecutableFallsBackToTheProjectSetting() {
        val configuration = configuration().apply { projectFilePath = projectFile().toString() }
        PasBuildSettings.getInstance(project).state.pasbuildExecutablePath = tool.toString()

        assertEquals(tool, configuration.resolvePasBuild())
        assertNull(errorFrom(configuration))
    }

    fun testAConfiguredExecutableThatIsNotOneIsRefused() {
        val configuration = configuration().apply {
            projectFilePath = projectFile().toString()
            pasbuildPath = directory.resolve("missing").toString()
        }
        assertNotNull(errorFrom(configuration))
    }

    fun testACompilerErrorWithABareFileNameIsLinkedToTheFileOfThatName() {
        myFixture.addFileToProject("src/main/pascal/util/Helper.pas", "unit Helper;\ninterface\nimplementation\nend.\n")
        val filter = PasBuildConsoleFilter(project, null, emptyList())
        val line = """[ERROR] Helper.pas(8,17) Error: Identifier not found "Two""""

        val result = filter.applyFilter(line, line.length)

        assertNotNull("one file of that name in the project: it is the one", result)
        val item = result!!.resultItems.single()
        assertEquals("[ERROR] ".length, item.highlightStartOffset)
        assertEquals("[ERROR] Helper.pas(8,17)".length, item.highlightEndOffset)
        assertInstanceOf(item.hyperlinkInfo, OpenFileHyperlinkInfo::class.java)
        assertNull(filter.applyFilter("[INFO] Compiling project...", 27))
    }
}
