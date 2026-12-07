package com.activemind.intellij.pascal.pasbuild

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Paths

/** What is asked of `pasbuild resolve`, and what is made of each way it can answer. No process here. */
class PasBuildResolveTest {

    private val projectFile = Paths.get("/work/app/project.xml").toAbsolutePath()
    private val pasbuild = Paths.get("/opt/pasbuild").toAbsolutePath()

    private val answer = """
        { "project": { "name": "demo", "projectType": "application", "projectDir": "${projectFile.parent}" },
          "defines": ["APPDEF"], "unitPaths": ["src/main/pascal"], "dependencies": [],
          "directories": { "source": "src/main/pascal" }, "output": { "directory": "target", "executable": "target/demo" } }
    """

    @Test
    fun `the tool is asked for the imported profiles, and never to download`() {
        val request = PasBuildResolve.requestFor(pasbuild, projectFile, listOf("unix", "debug"))

        assertEquals(listOf("resolve", "-p", "unix,debug", "--offline"), PasBuildCommandLineBuilder.argumentsFor(request))
        assertEquals(projectFile.parent.toFile(), PasBuildCommandLineBuilder.commandLineFor(request).workDirectory)
    }

    /** The repository directory of a dependency carries the compiler's name: the answer depends on which one asks. */
    @Test
    fun `the tool is asked on behalf of the compiler the project will build with`() {
        val request = PasBuildResolve.requestFor(pasbuild, projectFile, emptyList(), compiler = "/opt/blaise/blaise")

        assertEquals(listOf("resolve", "--compiler", "/opt/blaise/blaise", "--offline"), PasBuildCommandLineBuilder.argumentsFor(request))
    }

    @Test
    fun `an answer is read`() {
        val outcome = PasBuildResolve.interpret(0, answer, "")

        assertTrue(outcome is PasBuildResolveOutcome.Resolved)
        assertEquals(listOf("APPDEF"), (outcome as PasBuildResolveOutcome.Resolved).resolved.modules.single().defines)
    }

    @Test
    fun `a failure is told in the tool's own words, without its log prefix`() {
        val error = "[ERROR] Dependency \"nope:1.0.0\" not found in local repository and remote fetching is disabled " +
            "(--offline or offlineMode in settings.xml). Run \"pasbuild install\" in the dependency project first.\n"

        val outcome = PasBuildResolve.interpret(1, "", error)

        val reason = (outcome as PasBuildResolveOutcome.Failed).reason
        assertTrue(reason, reason.startsWith("Dependency \"nope:1.0.0\" not found"))
        assertFalse(reason, reason.contains("[ERROR]"))
    }

    @Test
    fun `a failure that says nothing still says it failed, and a long one is cut`() {
        val silent = (PasBuildResolve.interpret(3, "", "") as PasBuildResolveOutcome.Failed).reason
        assertTrue(silent, silent.contains("3"))

        val long = (PasBuildResolve.interpret(1, "[ERROR] " + "x".repeat(5000), "") as PasBuildResolveOutcome.Failed).reason
        assertTrue(long.length <= PasBuildResolve.MAX_REASON_LENGTH + 1)
    }

    @Test
    fun `success with something that is not the answer is a failure, not an empty import`() {
        assertTrue(PasBuildResolve.interpret(0, "[INFO] nothing to do", "") is PasBuildResolveOutcome.Failed)
        assertTrue(PasBuildResolve.interpret(0, "", "") is PasBuildResolveOutcome.Failed)
    }
}
