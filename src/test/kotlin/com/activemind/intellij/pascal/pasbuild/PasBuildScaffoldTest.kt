package com.activemind.intellij.pascal.pasbuild

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** What the New Project wizard writes for a PasBuild layout, read back by the plugin's own reader. */
class PasBuildScaffoldTest {

    private val root: Path = Files.createTempDirectory("pasbuild-scaffold").toRealPath()

    @After
    fun cleanUp() {
        root.toFile().deleteRecursively()
    }

    private fun reactor(): PasBuildReactor =
        PasBuildReactorReader.read(root.resolve("project.xml")) { it.takeIf(Files::isRegularFile)?.let(Files::readString) }!!

    @Test
    fun `the layout is PasBuild's convention and the project file reads back`() {
        val main = PasBuildScaffold.create(root, "My Demo", createMainProgram = true)

        assertEquals(root.resolve("src/main/pascal/Main.pas"), main)
        assertTrue(Files.isDirectory(root.resolve("src/test/pascal")))
        val project = reactor().root.project
        assertEquals("the tool refuses a space in a name", "My_Demo", project.name)
        assertEquals("1.0.0", project.version)
        assertEquals(PasBuildProjectType.APPLICATION, project.type)
        assertEquals("Main.pas", project.mainSource)
        assertEquals("an executable name without spaces", "my_demo", project.executableName)
        assertTrue(Files.readString(main!!).startsWith("program Main;"))
    }

    /** PasBuild cannot be handed a compiler flag from outside: without this profile Debug would refuse. */
    @Test
    fun `the project is born with a debug profile that Debug accepts`() {
        val main = PasBuildScaffold.create(root, "demo", createMainProgram = true)!!

        val decision = PasBuildProgramPlanner.decide(
            reactor = reactor(), mainSource = main, importedProfiles = emptyList(),
            debugInfo = true, debugProfile = "debug", windows = false,
        )

        assertTrue(decision.toString(), decision is PasBuildProgramDecision.Build)
        assertEquals(listOf("debug"), (decision as PasBuildProgramDecision.Build).profiles)
        assertEquals(root.resolve("target/demo"), decision.executable)
    }

    @Test
    fun `the import plan of a new project has its roots and its entry point`() {
        PasBuildScaffold.create(root, "demo", createMainProgram = true)

        val plan = PasBuildImport.plan(reactor())

        assertEquals(listOf(root.resolve("src/main/pascal")), plan.sourceRoots)
        assertEquals(listOf(root.resolve("src/test/pascal")), plan.testRoots)
        assertEquals(listOf(root.resolve("target")), plan.excludedRoots)
        assertEquals(root.resolve("src/main/pascal/Main.pas"), plan.mainSource)
        assertTrue(plan.warnings.toString(), plan.warnings.isEmpty())
    }

    @Test
    fun `a name PasBuild would refuse is made one it accepts`() {
        PasBuildScaffold.create(root, "a<b>&\"c d-e_f", createMainProgram = false)

        assertEquals("a_b___c_d-e_f", reactor().root.project.name)
        assertEquals("project", PasBuildScaffold.nameFor("  "))
    }

    @Test
    fun `without sample code there is a project file and no program`() {
        assertNull(PasBuildScaffold.create(root, "demo", createMainProgram = false))

        assertTrue(Files.isRegularFile(root.resolve("project.xml")))
        assertFalse(Files.exists(root.resolve("src/main/pascal/Main.pas")))
    }

    @Test
    fun `what is already there is left alone`() {
        Files.writeString(root.resolve("project.xml"), "<project><name>mine</name><build><mainSource>X.pas</mainSource></build></project>")
        Files.createDirectories(root.resolve("src/main/pascal"))
        Files.writeString(root.resolve("src/main/pascal/Main.pas"), "// mine")

        PasBuildScaffold.create(root, "demo", createMainProgram = true)

        assertEquals("mine", reactor().root.project.name)
        assertEquals("// mine", Files.readString(root.resolve("src/main/pascal/Main.pas")))
    }
}
