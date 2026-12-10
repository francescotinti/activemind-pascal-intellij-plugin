package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.pasbuild.PasBuildState
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalMode
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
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
 * What the New Project wizard does with its answers (1.50.0): the compiler, where it is, PasBuild or not,
 * what the project starts with. The page only collects them; everything decided is decided here, where no
 * wizard, project or IDE is needed to ask.
 */
class PascalNewProjectTest {

    private val root: Path = Files.createTempDirectory("pascal-new-project").toRealPath()

    @After
    fun cleanUp() {
        root.toFile().deleteRecursively()
    }

    private fun configured(request: PascalProjectRequest, toolchain: PascalToolchainState = PascalToolchainState(), fpcOnPath: String? = "/usr/bin/fpc"): Pair<PascalToolchainState, PasBuildState> {
        val pasBuild = PasBuildState()
        PascalNewProject.configure(toolchain, pasBuild, root, "Demo", request, fpcOnPath)
        return toolchain to pasBuild
    }

    @Test
    fun `the compiler that was chosen is the project's compiler`() {
        val (blaise, _) = configured(PascalProjectRequest(compiler = PascalCompilerKind.BLAISE, compilerExecutable = " /opt/blaise/blaise "))
        assertEquals(PascalCompilerKind.BLAISE.name, blaise.compilerKind)
        assertEquals("/opt/blaise/blaise", blaise.blaiseExecutablePath)
        assertEquals("Blaise is the compiler: no fpc is looked for", "", blaise.fpcExecutablePath)

        val (fpc, _) = configured(PascalProjectRequest(compilerExecutable = "/opt/fpc/bin/fpc", mode = PascalMode.DELPHI, fpcSourceDirectory = "/opt/fpcsrc"))
        assertEquals(PascalCompilerKind.FPC.name, fpc.compilerKind)
        assertEquals("/opt/fpc/bin/fpc", fpc.fpcExecutablePath)
        assertEquals(PascalMode.DELPHI.name, fpc.mode)
        assertEquals("/opt/fpcsrc", fpc.fpcSourceDirectory)
        assertEquals("", fpc.blaiseExecutablePath)
    }

    @Test
    fun `an empty field leaves the setting as it is`() {
        val existing = PascalToolchainState().apply {
            fpcExecutablePath = "/chosen/fpc"
            fpcSourceDirectory = "/chosen/src"
            blaiseExecutablePath = "/chosen/blaise"
        }
        val (state, pasBuild) = configured(PascalProjectRequest(), existing)

        assertEquals("a compiler someone chose outranks the one on PATH", "/chosen/fpc", state.fpcExecutablePath)
        assertEquals("/chosen/src", state.fpcSourceDirectory)
        assertEquals("/chosen/blaise", state.blaiseExecutablePath)
        assertEquals("empty means the pasbuild on PATH", "", pasBuild.pasbuildExecutablePath)
    }

    @Test
    fun `the fpc on PATH fills an empty Free Pascal project and nothing else`() {
        assertEquals("/usr/bin/fpc", configured(PascalProjectRequest()).first.fpcExecutablePath)
        assertEquals("", configured(PascalProjectRequest(), fpcOnPath = null).first.fpcExecutablePath)
        assertEquals("", configured(PascalProjectRequest(compiler = PascalCompilerKind.BLAISE)).first.fpcExecutablePath)
    }

    @Test
    fun `a plain project gets its three directories and its program in the settings`() {
        val request = PascalProjectRequest(compiler = PascalCompilerKind.BLAISE)
        val files = PascalNewProject.create(root, "Demo", request)
        val (state, _) = configured(request)

        assertEquals(root.resolve("src/demo.pas"), files.program)
        assertEquals(files.program, files.open)
        assertEquals(root.resolve("src"), files.sourceRoot)
        assertNull(files.pasBuildProjectFile)
        assertEquals(root.resolve("src/demo.pas").toString(), state.mainSourcePath)
        assertEquals(root.resolve("out/units").toString(), state.outputUnitDirectory)
        assertEquals(listOf(root.resolve("src").toString()), state.unitPaths)
    }

    @Test
    fun `a PasBuild project leaves the directories to PasBuild and remembers the tool that was named`() {
        val request = PascalProjectRequest(pasBuild = true, pasBuildExecutable = "/opt/pasbuild/pasbuild")
        val files = PascalNewProject.create(root, "Demo", request)
        val (state, pasBuild) = configured(request)

        assertEquals(root.resolve("project.xml"), files.pasBuildProjectFile)
        assertEquals(root.resolve("src/main/pascal/Main.pas"), files.program)
        assertEquals(root.resolve("src/main/pascal"), files.sourceRoot)
        assertEquals("/opt/pasbuild/pasbuild", pasBuild.pasbuildExecutablePath)
        assertEquals("the import writes these, from the project file", "", state.outputUnitDirectory)
        assertTrue(state.unitPaths.isEmpty())
        assertFalse("no plain layout beside PasBuild's", Files.exists(root.resolve("out")))
    }

    @Test
    fun `a library has a unit to open and no program to run`() {
        val files = PascalNewProject.create(root, "My Lib", PascalProjectRequest(kind = PascalProjectKind.LIBRARY))

        assertEquals(root.resolve("src/My_Lib.pas"), files.open)
        assertNull(files.program)
        assertTrue(files.open!!.readText().startsWith("unit My_Lib;"))
        assertEquals("", configured(PascalProjectRequest(kind = PascalProjectKind.LIBRARY)).first.mainSourcePath)
        assertTrue(PascalNewProject.runPlans("My Lib", files, PascalProjectRequest(kind = PascalProjectKind.LIBRARY), pasBuildAvailable = true).isEmpty())
    }

    @Test
    fun `modules are PasBuild's, asked for or not`() {
        val request = PascalProjectRequest(kind = PascalProjectKind.MODULES)
        assertTrue(request.usesPasBuild)
        val files = PascalNewProject.create(root, "Demo", request)

        assertEquals(root.resolve("project.xml"), files.pasBuildProjectFile)
        assertEquals(root.resolve("app/src/main/pascal/App.pas"), files.program)
        assertNull("each module has its own source root: the import contributes them", files.sourceRoot)
        assertTrue(Files.isRegularFile(root.resolve("core/src/main/pascal/Greeting.pas")))
        assertFalse(Files.exists(root.resolve("src")))
    }

    @Test
    fun `nothing means directories and settings only`() {
        val files = PascalNewProject.create(root, "Demo", PascalProjectRequest(kind = PascalProjectKind.EMPTY))

        assertNull(files.open)
        assertNull(files.program)
        assertTrue(Files.isDirectory(root.resolve("src")))
        assertEquals(emptyList<String>(), Files.list(root.resolve("src")).use { it.map(Path::toString).toList() })
    }

    @Test
    fun `a program is born with the configuration that runs it, selected`() {
        val request = PascalProjectRequest()
        val plans = PascalNewProject.runPlans("Demo", PascalNewProject.create(root, "Demo", request), request, pasBuildAvailable = true)

        assertEquals(listOf(PascalRunPlan.Program("demo", root.resolve("src/demo.lpr"), buildWithPasBuild = false)), plans)
    }

    @Test
    fun `a PasBuild project also gets its compile goal, and builds through PasBuild only when the tool is there`() {
        val request = PascalProjectRequest(pasBuild = true)
        val files = PascalNewProject.create(root, "My Demo", request)

        val withTool = PascalNewProject.runPlans("My Demo", files, request, pasBuildAvailable = true)
        assertEquals(
            listOf(
                PascalRunPlan.Program("Main", root.resolve("src/main/pascal/Main.pas"), buildWithPasBuild = true),
                PascalRunPlan.Goals("My_Demo [compile]", root.resolve("project.xml"), "compile"),
            ),
            withTool,
        )
        val without = PascalNewProject.runPlans("My Demo", files, request, pasBuildAvailable = false)
        assertEquals(false, (without.first() as PascalRunPlan.Program).buildWithPasBuild)
    }

    @Test
    fun `a PasBuild library has only its compile goal to run`() {
        val request = PascalProjectRequest(pasBuild = true, kind = PascalProjectKind.LIBRARY)
        val plans = PascalNewProject.runPlans("lib", PascalNewProject.create(root, "lib", request), request, pasBuildAvailable = true)

        assertEquals(listOf(PascalRunPlan.Goals("lib [compile]", root.resolve("project.xml"), "compile")), plans)
    }
}
