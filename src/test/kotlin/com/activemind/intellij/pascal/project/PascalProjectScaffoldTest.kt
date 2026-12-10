package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import com.activemind.intellij.pascal.util.PascalIdentifiers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import kotlin.io.path.readText

/**
 * Creating a Pascal project from nothing (CLAUDE.md §15.2, §15.6).
 *
 * The point of the wizard is that the three directories a Free Pascal build needs — where the sources
 * are, where compiled units go, where the executable goes — are decided once, together, and written into
 * the project's settings. Configuring them by hand afterwards is exactly what this replaces.
 */
class PascalProjectScaffoldTest {

    private val root: Path = Files.createTempDirectory("pascal-scaffold")

    @After
    fun cleanUp() {
        root.toFile().deleteRecursively()
    }

    @Test
    fun `the three directories are created`() {
        PascalProjectScaffold.create(root, "Demo", PascalProjectLayout())

        assertTrue(Files.isDirectory(root.resolve("src")))
        assertTrue(Files.isDirectory(root.resolve("out/units")))
        assertTrue(Files.isDirectory(root.resolve("out/bin")))
    }

    @Test
    fun `the main program is created in the source directory and named after the project`() {
        val main = PascalProjectScaffold.create(root, "Demo", PascalProjectLayout())

        assertEquals(root.resolve("src/demo.lpr"), main)
        val text = main!!.readText()
        assertTrue(text, text.contains("program Demo;"))
        assertTrue("the dialect is pinned: $text", text.contains("{\$mode objfpc}"))
        assertTrue("it must do something visible when run: $text", text.contains("WriteLn"))
    }

    @Test
    fun `a project can be created without sample code`() {
        val main = PascalProjectScaffold.create(root, "Demo", PascalProjectLayout(createMainProgram = false))

        assertNull("no entry point was asked for", main)
        assertTrue("the layout is still there", Files.isDirectory(root.resolve("src")))
    }

    /** A directory name is not a Pascal identifier, but a program name has to be one. */
    @Test
    fun `a project name that is not an identifier is turned into one`() {
        val main = PascalProjectScaffold.create(root, "my pascal-project 2", PascalProjectLayout())!!

        val declared = Regex("program (\\w+);").find(main.readText())!!.groupValues[1]
        assertTrue("'$declared' must be a legal identifier", PascalIdentifiers.isValidIdentifier(declared))
        assertEquals("my_pascal_project_2", declared)
    }

    @Test
    fun `a name starting with a digit gets a leading underscore`() {
        val main = PascalProjectScaffold.create(root, "2048", PascalProjectLayout())!!
        assertTrue(main.readText().contains("program _2048;"))
    }

    /** Never clobber: the wizard may run over a directory that already holds work. */
    @Test
    fun `an existing file is left alone`() {
        Files.createDirectories(root.resolve("src"))
        val existing = root.resolve("src/demo.lpr")
        Files.writeString(existing, "program Untouched; begin end.")

        PascalProjectScaffold.create(root, "Demo", PascalProjectLayout())

        assertEquals("program Untouched; begin end.", existing.readText())
    }

    @Test
    fun `the settings point at the directories that were created`() {
        val state = PascalToolchainState()

        PascalProjectScaffold.configure(state, root, "Demo", PascalProjectLayout())

        assertEquals(listOf(root.resolve("src").toString()), state.unitPaths)
        assertEquals(root.resolve("out/units").toString(), state.outputUnitDirectory)
        assertEquals(root.resolve("out/bin").toString(), state.outputExecutableDirectory)
        assertEquals(root.resolve("src/demo.lpr").toString(), state.mainSourcePath)
    }

    @Test
    fun `configuring does not overwrite a compiler the user already chose`() {
        val state = PascalToolchainState().apply { fpcExecutablePath = "/opt/fpc/bin/fpc" }

        PascalProjectScaffold.configure(state, root, "Demo", PascalProjectLayout())

        assertEquals("/opt/fpc/bin/fpc", state.fpcExecutablePath)
    }

    @Test
    fun `a custom layout is honoured`() {
        val layout = PascalProjectLayout(
            sourceDirectory = "source",
            unitOutputDirectory = "build/ppu",
            executableOutputDirectory = "build",
        )
        PascalProjectScaffold.create(root, "Demo", layout)

        assertTrue(Files.isDirectory(root.resolve("source")))
        assertTrue(Files.isDirectory(root.resolve("build/ppu")))
        assertFalse("the default layout must not appear too", Files.exists(root.resolve("src")))
    }

    /** Blaise has one language and no Lazarus: no mode directive, and a `.pas` program (1.50.0). */
    @Test
    fun `a Blaise program has no mode directive and is a pas file`() {
        val request = PascalProjectRequest(compiler = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE)
        val main = PascalProjectScaffold.create(root, "Demo", PascalProjectLayout(), request)

        assertEquals(root.resolve("src/demo.pas"), main)
        val text = main!!.readText()
        assertTrue(text, text.startsWith("program Demo;") && text.contains("WriteLn('Hello from Demo')"))
        assertFalse("Blaise sources carry no directive: $text", text.contains("{\$mode"))

        val state = PascalToolchainState()
        PascalProjectScaffold.configure(state, root, "Demo", PascalProjectLayout(), request)
        assertEquals(root.resolve("src/demo.pas").toString(), state.mainSourcePath)
    }

    @Test
    fun `the mode that was chosen is the mode the source pins`() {
        val request = PascalProjectRequest(mode = com.activemind.intellij.pascal.toolchain.PascalMode.DELPHI)
        val text = PascalProjectScaffold.create(root, "Demo", PascalProjectLayout(), request)!!.readText()

        assertTrue(text, text.contains("{\$mode delphi}"))
        assertFalse(text, text.contains("objfpc"))
    }

    @Test
    fun `a library is one unit named as its file, with something to call`() {
        val request = PascalProjectRequest(kind = PascalProjectKind.LIBRARY)
        val unit = PascalProjectScaffold.create(root, "Demo", PascalProjectLayout(), request)

        assertEquals(root.resolve("src/Demo.pas"), unit)
        val text = unit!!.readText()
        assertTrue(text, text.startsWith("unit Demo;") && text.contains("{\$mode objfpc}") && text.contains("function Greet("))
        assertTrue(text, text.trimEnd().endsWith("end."))
    }
}
