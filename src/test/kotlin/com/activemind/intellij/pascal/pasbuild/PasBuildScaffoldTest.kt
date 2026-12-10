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

    /** The import sets the project's compiler from the file: one that named none would come up as Free Pascal (1.50.0). */
    @Test
    fun `the project file names the compiler that was chosen`() {
        PasBuildScaffold.create(root, "demo", createMainProgram = true)
        assertEquals(com.activemind.intellij.pascal.toolchain.PascalCompilerKind.FPC, PasBuildImport.plan(reactor()).compiler)
        assertTrue(Files.readString(root.resolve("project.xml")).contains("<minimumVersion>3.2.2</minimumVersion>"))
    }

    @Test
    fun `a Blaise project names Blaise, has no fpc options and no mode directive`() {
        val blaise = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE
        val main = PasBuildScaffold.create(root, "demo", createMainProgram = true, compiler = blaise)!!

        assertEquals(blaise, PasBuildImport.plan(reactor()).compiler)
        val xml = Files.readString(root.resolve("project.xml"))
        assertFalse("the debug profile's options are fpc's: $xml", xml.contains("<profiles>") || xml.contains("-gw3"))
        assertFalse(Files.readString(main).contains("{\$mode"))
    }

    @Test
    fun `a library project is a unit and no program`() {
        val unit = PasBuildScaffold.create(
            root, "My Lib", createMainProgram = false, kind = com.activemind.intellij.pascal.project.PascalProjectKind.LIBRARY,
        )

        assertEquals(root.resolve("src/main/pascal/My_Lib.pas"), unit)
        assertTrue(Files.readString(unit!!).startsWith("unit My_Lib;"))
        assertEquals(PasBuildProjectType.LIBRARY, reactor().root.project.type)
        val plan = PasBuildImport.plan(reactor())
        assertNull(plan.mainSource)
        assertTrue(plan.warnings.toString(), plan.warnings.isEmpty())
    }

    @Test
    fun `a project of modules is a root that lists a library and the program that uses it`() {
        val program = PasBuildScaffold.create(
            root, "demo", createMainProgram = true, kind = com.activemind.intellij.pascal.project.PascalProjectKind.MODULES,
        )!!

        assertEquals(root.resolve("app/src/main/pascal/App.pas"), program)
        assertEquals(PasBuildProjectType.POM, reactor().root.project.type)
        val plan = PasBuildImport.plan(reactor())
        assertEquals(listOf(root.resolve("core/src/main/pascal"), root.resolve("app/src/main/pascal")), plan.sourceRoots)
        assertEquals(program, plan.mainSource)
        assertEquals(root.resolve("app/target/app"), plan.executable)
        assertEquals(com.activemind.intellij.pascal.toolchain.PascalCompilerKind.FPC, plan.compiler)
        assertTrue(plan.warnings.toString(), plan.warnings.isEmpty())

        // The root's debug profile reaches the modules (measured: fpc got -g -gw3 -O- for app): Debug accepts it.
        val decision = PasBuildProgramPlanner.decide(
            reactor = reactor(), mainSource = program, importedProfiles = emptyList(),
            debugInfo = true, debugProfile = "debug", windows = false,
        )
        assertTrue(decision.toString(), decision is PasBuildProgramDecision.Build)
        assertEquals(root.resolve("app/target/app"), (decision as PasBuildProgramDecision.Build).executable)
    }
}
