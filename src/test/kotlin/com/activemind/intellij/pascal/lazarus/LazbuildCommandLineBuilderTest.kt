package com.activemind.intellij.pascal.lazarus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

/**
 * The `lazbuild` command line (CLAUDE.md §16.5, §27.1).
 *
 * The option spellings were checked against the installed lazbuild 4.8 (`lazbuild --help`), not copied
 * from documentation of another version. Arguments are a list handed to the process: no shell, so a path
 * with a space needs no quoting and nothing in a project file can turn into a second command.
 */
class LazbuildCommandLineBuilderTest {

    private fun request(
        projectFile: String = "/projects/demo/demo.lpi",
        buildMode: String = "",
        buildAll: Boolean = false,
        targetOs: String = "",
        targetCpu: String = "",
        widgetSet: String = "",
        extraArguments: String = "",
    ) = LazbuildRequest(
        lazbuild = Path.of("/usr/bin/lazbuild"),
        projectFile = Path.of(projectFile),
        buildMode = buildMode,
        buildAll = buildAll,
        targetOs = targetOs,
        targetCpu = targetCpu,
        widgetSet = widgetSet,
        extraArguments = extraArguments,
    )

    @Test
    fun `the simplest build is the project file alone`() {
        assertEquals(
            listOf("/projects/demo/demo.lpi"),
            LazbuildCommandLineBuilder.argumentsFor(request()),
        )
    }

    @Test
    fun `a build mode is passed as lazbuild spells it`() {
        val arguments = LazbuildCommandLineBuilder.argumentsFor(request(buildMode = "Release"))
        assertTrue(arguments.toString(), arguments.contains("--build-mode=Release"))
    }

    @Test
    fun `an empty build mode is omitted rather than passed empty`() {
        assertFalse(LazbuildCommandLineBuilder.argumentsFor(request()).any { it.startsWith("--build-mode") })
    }

    @Test
    fun `overrides are only passed when set`() {
        val full = LazbuildCommandLineBuilder.argumentsFor(
            request(buildAll = true, targetOs = "win32", targetCpu = "i386", widgetSet = "win32")
        )
        assertTrue(full.toString(), full.containsAll(listOf("-B", "--os=win32", "--cpu=i386", "--ws=win32")))

        val bare = LazbuildCommandLineBuilder.argumentsFor(request())
        assertEquals(listOf("/projects/demo/demo.lpi"), bare)
    }

    @Test
    fun `the project file comes last, after every option`() {
        val arguments = LazbuildCommandLineBuilder.argumentsFor(
            request(buildMode = "Debug", extraArguments = "--quiet")
        )
        assertEquals("/projects/demo/demo.lpi", arguments.last())
    }

    @Test
    fun `extra arguments are split but never interpreted`() {
        val arguments = LazbuildCommandLineBuilder.argumentsFor(
            request(extraArguments = "--quiet   -d ; rm -rf /")
        )
        assertTrue(arguments.toString(), arguments.contains("--quiet"))
        assertTrue("a shell metacharacter is an inert argument", arguments.contains(";"))
        assertFalse("nothing is glued together", arguments.any { it.contains("; rm") })
    }

    @Test
    fun `a path containing spaces stays one argument`() {
        val arguments = LazbuildCommandLineBuilder.argumentsFor(
            request(projectFile = "/home/some one/my project/demo.lpi")
        )
        assertEquals("/home/some one/my project/demo.lpi", arguments.single())
    }
}
