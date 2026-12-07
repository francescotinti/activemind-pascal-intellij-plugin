package com.activemind.intellij.pascal.pasbuild

import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Paths

class PasBuildCommandLineBuilderTest {

    private val pasbuild = Paths.get("/opt/pasbuild/pasbuild")
    private val projectFile = Paths.get("/work/app/project.xml")

    private fun arguments(request: PasBuildRequest) = PasBuildCommandLineBuilder.argumentsFor(request)

    @Test
    fun `the plain command is the one a user would type`() {
        assertEquals(listOf("compile"), arguments(PasBuildRequest(pasbuild, projectFile, listOf("compile"))))
    }

    @Test
    fun `goals keep their order, profiles are one comma-separated value`() {
        val request = PasBuildRequest(
            pasbuild, projectFile,
            goals = listOf("clean", " test "),
            profiles = listOf("base", "debug"),
            module = "app",
            compiler = "/opt/fpc/bin/fpc",
            offline = true,
            verbose = true,
            extraArguments = " --no-incremental  --force-fetch ",
        )
        assertEquals(
            listOf(
                "clean", "test", "-p", "base,debug", "-m", "app", "--compiler", "/opt/fpc/bin/fpc",
                "--offline", "-v", "--no-incremental", "--force-fetch",
            ),
            arguments(request),
        )
    }

    @Test
    fun `a project file of another name is passed with -f, relative to the working directory`() {
        val request = PasBuildRequest(pasbuild, Paths.get("/work/app/custom.xml"), listOf("compile"))
        assertEquals(listOf("compile", "-f", "custom.xml"), arguments(request))
    }

    @Test
    fun `the tool runs in the project file's directory and nothing goes through a shell`() {
        val commandLine = PasBuildCommandLineBuilder.commandLineFor(
            PasBuildRequest(pasbuild, projectFile, listOf("compile"), extraArguments = "; rm -rf /"),
        )
        assertEquals(pasbuild.toString(), commandLine.exePath)
        assertEquals(projectFile.parent.toFile(), commandLine.workDirectory)
        assertEquals("inert arguments, not a command", listOf("compile", ";", "rm", "-rf", "/"), commandLine.parametersList.list)
    }
}
