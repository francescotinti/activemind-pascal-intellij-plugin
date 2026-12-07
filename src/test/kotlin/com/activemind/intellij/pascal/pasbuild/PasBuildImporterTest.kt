package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path
import java.nio.file.Paths

/** The settings half of an import: what it writes, and what a reload leaves alone. */
class PasBuildImporterTest {

    private val base: Path = Paths.get("/work/app").toAbsolutePath()

    private fun plan(
        defines: List<String> = listOf("APPDEF"),
        sources: List<String> = listOf("src/main/pascal"),
        mainSource: String? = "src/main/pascal/Main.pas",
        profiles: List<String> = emptyList(),
        libraries: List<Path> = emptyList(),
        compiler: PascalCompilerKind? = null,
    ) = PasBuildImportPlan(
        projectFile = base.resolve("project.xml"),
        sourceRoots = sources.map(base::resolve),
        testRoots = listOf(base.resolve("src/test/pascal")),
        excludedRoots = listOf(base.resolve("target")),
        defines = defines,
        activeProfiles = profiles,
        mainSource = mainSource?.let(base::resolve),
        executable = base.resolve("target/demo"),
        warnings = emptyList(),
        libraryRoots = libraries,
        compiler = compiler,
    )

    /**
     * The compiler `project.xml` declares becomes the project's (ADR-0004), and that is a change of
     * configuration to announce (0-bis 14). A project file that declares none leaves the setting alone.
     */
    @Test
    fun `the declared compiler is written, announced once, and left alone when nothing is declared`() {
        val pasbuild = PasBuildState()
        val toolchain = PascalToolchainState()

        assertTrue(PasBuildImporter.applyToSettings(plan(defines = emptyList(), compiler = PascalCompilerKind.BLAISE), pasbuild, toolchain))
        assertEquals("BLAISE", toolchain.compilerKind)
        assertFalse("the same again changes nothing", PasBuildImporter.applyToSettings(plan(defines = emptyList(), compiler = PascalCompilerKind.BLAISE), pasbuild, toolchain))

        assertFalse(PasBuildImporter.applyToSettings(plan(defines = emptyList()), pasbuild, toolchain))
        assertEquals("the user's or the last import's choice stays", "BLAISE", toolchain.compilerKind)
    }

    @Test
    fun `the dependency sources the tool named are recorded, and a reload without them forgets them`() {
        val pasbuild = PasBuildState()
        val toolchain = PascalToolchainState()
        val sibling = base.resolveSibling("core/src/main/pascal")

        PasBuildImporter.applyToSettings(plan(libraries = listOf(sibling)), pasbuild, toolchain)
        assertEquals(listOf(sibling.toString()), pasbuild.contributedLibraryRoots)
        assertFalse("a library is indexed, not handed to the compiler: PasBuild does that", sibling.toString() in toolchain.unitPaths)

        PasBuildImporter.applyToSettings(plan(), pasbuild, toolchain)
        assertTrue(pasbuild.contributedLibraryRoots.isEmpty())
    }

    @Test
    fun `a first import fills the settings and records what it gave`() {
        val pasbuild = PasBuildState()
        val toolchain = PascalToolchainState()

        val changed = PasBuildImporter.applyToSettings(plan(profiles = listOf("debug")), pasbuild, toolchain)

        assertTrue("the defines changed: the conditional configuration must hear it", changed)
        assertEquals(listOf("APPDEF"), toolchain.defines)
        assertEquals(listOf(base.resolve("src/main/pascal").toString()), toolchain.unitPaths)
        assertEquals(base.resolve("src/main/pascal/Main.pas").toString(), toolchain.mainSourcePath)
        assertEquals(base.resolve("project.xml").toString(), pasbuild.projectFilePath)
        assertEquals(listOf("debug"), pasbuild.activeProfiles)
        assertEquals(base.resolve("target/demo").toString(), pasbuild.executablePath)
        assertEquals(listOf(base.resolve("target").toString()), pasbuild.contributedExcludedRoots)
        assertEquals(listOf("APPDEF"), pasbuild.contributedDefines)
    }

    @Test
    fun `a reload replaces what the import gave and keeps what was typed by hand`() {
        val pasbuild = PasBuildState()
        val toolchain = PascalToolchainState().apply {
            defines.add("MINE")
            unitPaths.add("/elsewhere/units")
        }
        PasBuildImporter.applyToSettings(plan(defines = listOf("APPDEF", "DEBUG")), pasbuild, toolchain)

        val changed = PasBuildImporter.applyToSettings(
            plan(defines = listOf("APPDEF", "RELEASE"), sources = listOf("pascal")),
            pasbuild,
            toolchain,
        )

        assertTrue(changed)
        assertEquals(listOf("MINE", "APPDEF", "RELEASE"), toolchain.defines)
        assertEquals(listOf("/elsewhere/units", base.resolve("pascal").toString()), toolchain.unitPaths)
    }

    @Test
    fun `a define the user already had is not the import's to remove later`() {
        val pasbuild = PasBuildState()
        val toolchain = PascalToolchainState().apply { defines.add("appdef") }

        PasBuildImporter.applyToSettings(plan(defines = listOf("APPDEF", "DEBUG")), pasbuild, toolchain)
        assertEquals("already present under another case: not added twice", listOf("appdef", "DEBUG"), toolchain.defines)

        PasBuildImporter.applyToSettings(plan(defines = emptyList()), pasbuild, toolchain)
        assertEquals(listOf("appdef"), toolchain.defines)
    }

    @Test
    fun `importing the same plan twice changes nothing and says so`() {
        val pasbuild = PasBuildState()
        val toolchain = PascalToolchainState()
        PasBuildImporter.applyToSettings(plan(), pasbuild, toolchain)

        val changed = PasBuildImporter.applyToSettings(plan(), pasbuild, toolchain)

        assertFalse("no reindex for an import that changed no define", changed)
        assertEquals(listOf("APPDEF"), toolchain.defines)
        assertEquals(1, toolchain.unitPaths.size)
    }

    @Test
    fun `a main source chosen by hand outranks the project file, one the import wrote follows it`() {
        val pasbuild = PasBuildState()
        val toolchain = PascalToolchainState().apply { mainSourcePath = "/mine/Other.pas" }
        PasBuildImporter.applyToSettings(plan(), pasbuild, toolchain)
        assertEquals("/mine/Other.pas", toolchain.mainSourcePath)

        val fresh = PascalToolchainState()
        val state = PasBuildState()
        PasBuildImporter.applyToSettings(plan(), state, fresh)
        PasBuildImporter.applyToSettings(plan(mainSource = "src/main/pascal/App.pas"), state, fresh)
        assertEquals(base.resolve("src/main/pascal/App.pas").toString(), fresh.mainSourcePath)
    }
}
