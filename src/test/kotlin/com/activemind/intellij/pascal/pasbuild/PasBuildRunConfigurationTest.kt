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

    /**
     * PasBuild is told which compiler the IDE uses (ADR-0004). Measured on 1.11.1: a project that declares
     * `blaise` and is run without `--compiler` looks for a `blaise` on the PATH and fails — the binary the
     * settings name is the one the editor's library sources came from, and must be the one that builds.
     */
    fun testPasBuildIsGivenTheCompilerTheProjectIsSetTo() {
        val toolchain = com.activemind.intellij.pascal.toolchain.PascalToolchainSettings.getInstance(project)
        try {
            val configuration = configuration().apply {
                projectFilePath = projectFile().toString()
                pasbuildPath = tool.toString()
            }
            assertEquals("nothing configured: PasBuild chooses", listOf("compile"), PasBuildCommandLineBuilder.argumentsFor(configuration.request()!!))

            toolchain.fpcExecutablePath = "/opt/fpc/bin/fpc"
            toolchain.state.blaiseExecutablePath = "/opt/blaise/blaise"
            assertEquals(listOf("compile", "--compiler", "/opt/fpc/bin/fpc"), PasBuildCommandLineBuilder.argumentsFor(configuration.request()!!))

            toolchain.compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE
            assertEquals(listOf("compile", "--compiler", "/opt/blaise/blaise"), PasBuildCommandLineBuilder.argumentsFor(configuration.request()!!))
        } finally {
            toolchain.loadState(com.activemind.intellij.pascal.toolchain.PascalToolchainState())
        }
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

    /** Blaise names the unit, not the file (ADR-0004): the link goes to the unit of that name. */
    fun testABlaiseErrorThatNamesAUnitIsLinkedToThatUnit() {
        val helper = myFixture.addFileToProject("src/main/pascal/util/helper_impl.pas", "unit Helper;\ninterface\nimplementation\nend.\n")
        val filter = PasBuildConsoleFilter(project, null, emptyList())
        val line = "[ERROR]   Semantic error: Undeclared identifier 'Two' at line 3 col 1 in Helper"

        val result = filter.applyFilter(line, line.length)

        assertNotNull("a unit of that name is declared in the project", result)
        val item = result!!.resultItems.single()
        assertEquals("line 3 col 1 in Helper", line.substring(item.highlightStartOffset, item.highlightEndOffset))
        val link = item.hyperlinkInfo as com.intellij.execution.filters.OpenFileHyperlinkInfo
        assertEquals("found by the unit it declares, not by its file name", helper.virtualFile, link.virtualFile)

        val stranger = "[ERROR]   Semantic error: Undeclared identifier 'Two' at line 3 col 1 in NoSuchUnit"
        assertNull(filter.applyFilter(stranger, stranger.length))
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
