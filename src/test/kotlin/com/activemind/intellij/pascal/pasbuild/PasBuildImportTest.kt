package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path
import java.nio.file.Paths

/** The plan is decided from an in-memory reactor and an injected "is a directory": no disk, no platform. */
class PasBuildImportTest {

    private val base: Path = Paths.get("/work/app").toAbsolutePath()

    private fun file(relative: String): Path = base.resolve(relative).normalize()

    private fun reactor(vararg files: Pair<String, String>): PasBuildReactor {
        val content = files.associate { (path, xml) -> file(path) to xml.trimIndent() }
        return PasBuildReactorReader.read(file("project.xml")) { content[it] } ?: error("the fixture did not read")
    }

    private fun plan(
        reactor: PasBuildReactor,
        profiles: List<String> = emptyList(),
        directories: Set<String>? = null,
        isDefined: (String) -> Boolean? = { null },
        windows: Boolean = false,
    ): PasBuildImportPlan {
        val existing = directories?.map(::file)?.toSet()
        return PasBuildImport.plan(reactor, profiles, isDefined, windows) { existing == null || it in existing }
    }

    private val single = """
        <project>
          <name>demo</name>
          <build>
            <mainSource>Main.pas</mainSource>
            <executableName>demo</executableName>
            <defines><define>APPDEF</define></defines>
          </build>
          <profiles>
            <profile><id>debug</id><defines><define>DEBUG</define><define>appdef</define></defines></profile>
          </profiles>
        </project>
    """

    @Test
    fun `an application gives a source root, a test root, an excluded target and its entry point`() {
        val plan = plan(reactor("project.xml" to single))

        assertEquals(listOf(file("src/main/pascal")), plan.sourceRoots)
        assertEquals(listOf(file("src/test/pascal")), plan.testRoots)
        assertEquals(listOf(file("target")), plan.excludedRoots)
        assertEquals(file("src/main/pascal/Main.pas"), plan.mainSource)
        assertEquals("what `pasbuild resolve` reports as output.executable", file("target/demo"), plan.executable)
        assertEquals(listOf("APPDEF"), plan.defines)
        assertTrue(plan.warnings.toString(), plan.warnings.isEmpty())
        assertFalse(plan.isEmpty)
    }

    @Test
    fun `a directory that does not exist is not a root, but target is excluded before the first build`() {
        val plan = plan(reactor("project.xml" to single), directories = setOf("src/main/pascal"))

        assertEquals(listOf(file("src/main/pascal")), plan.sourceRoots)
        assertTrue("no src/test/pascal on disk", plan.testRoots.isEmpty())
        assertEquals(listOf(file("target")), plan.excludedRoots)
    }

    @Test
    fun `an active profile adds its defines once, whatever the case`() {
        val plan = plan(reactor("project.xml" to single), profiles = listOf("Debug"))

        assertEquals(listOf("APPDEF", "DEBUG"), plan.defines)
        assertEquals(listOf("Debug"), plan.activeProfiles)
    }

    @Test
    fun `a profile nobody declares is reported and dropped`() {
        val plan = plan(reactor("project.xml" to single), profiles = listOf("release"))

        assertTrue(plan.activeProfiles.isEmpty())
        assertEquals(1, plan.warnings.size)
        assertTrue(plan.warnings.single(), plan.warnings.single().contains("release"))
    }

    @Test
    fun `the executable carries exe on Windows`() {
        assertEquals(file("target/demo.exe"), plan(reactor("project.xml" to single), windows = true).executable)
    }

    @Test
    fun `a reactor contributes every module and no root for the aggregator`() {
        val reactor = reactor(
            "project.xml" to """
                <project><name>multi</name><build><packaging>pom</packaging></build>
                  <modules><module>core</module><module>app</module></modules>
                  <profiles><profile><id>debug</id><defines><define>DEBUG</define></defines></profile></profiles>
                </project>""",
            "core/project.xml" to "<project><name>core</name><build><packaging>library</packaging></build></project>",
            "app/project.xml" to """
                <project><name>app</name>
                  <build><mainSource>App.pas</mainSource><executableName>app</executableName></build>
                  <moduleDependencies><module>../core</module></moduleDependencies>
                </project>""",
        )

        val plan = plan(reactor, profiles = listOf("debug"))

        assertEquals(listOf(file("core/src/main/pascal"), file("app/src/main/pascal")), plan.sourceRoots)
        assertEquals(listOf(file("core/target"), file("app/target")), plan.excludedRoots)
        assertEquals(file("app/src/main/pascal/App.pas"), plan.mainSource)
        assertEquals(file("app/target/app"), plan.executable)
        assertEquals("a profile of the aggregator applies to its modules", listOf("DEBUG"), plan.defines)
        assertTrue(plan.warnings.toString(), plan.warnings.isEmpty())
    }

    @Test
    fun `a reactor of libraries has no entry point`() {
        val plan = plan(reactor("project.xml" to "<project><name>lib</name><build><packaging>library</packaging></build></project>"))

        assertNull(plan.mainSource)
        assertNull(plan.executable)
        assertEquals(listOf(file("src/main/pascal")), plan.sourceRoots)
    }

    @Test
    fun `with several applications the first is the one Run starts, and the others are named`() {
        val reactor = reactor(
            "project.xml" to "<project><build><packaging>pom</packaging></build><modules><module>a</module><module>b</module></modules></project>",
            "a/project.xml" to "<project><name>a</name><build><mainSource>A.pas</mainSource></build></project>",
            "b/project.xml" to "<project><name>b</name><build><mainSource>B.pas</mainSource></build></project>",
        )

        val plan = plan(reactor)

        assertEquals(file("a/src/main/pascal/A.pas"), plan.mainSource)
        assertTrue(plan.warnings.single(), plan.warnings.single().contains("b"))
    }

    @Test
    fun `a source directory of dot is the only root of its module`() {
        val plan = plan(
            reactor("project.xml" to "<project><build><mainSource>Demo.pas</mainSource><sourceDirectory>.</sourceDirectory></build></project>"),
        )

        assertEquals(listOf(base), plan.sourceRoots)
        assertEquals("nested under the source root: still a test root", listOf(file("src/test/pascal")), plan.testRoots)
        assertEquals(listOf(file("target")), plan.excludedRoots)
        assertEquals(file("Demo.pas"), plan.mainSource)
    }

    @Test
    fun `a conditional path whose condition does not hold is reported, one that holds is not`() {
        val reactor = reactor(
            "project.xml" to """
                <project><build><packaging>library</packaging>
                  <defines><define>CUSTOM</define></defines>
                  <unitPaths>
                    <path condition="UNIX">core/x11</path>
                    <path condition="WINDOWS">core/gdi</path>
                    <path condition="CUSTOM">core/custom</path>
                    <path>core/common</path>
                  </unitPaths></build></project>""",
        )

        val plan = plan(reactor, isDefined = { symbol -> when (symbol) { "UNIX" -> true; else -> false } })

        assertEquals(1, plan.warnings.size)
        assertTrue(plan.warnings.single(), plan.warnings.single().contains("gdi"))
        assertTrue(plan.warnings.single(), plan.warnings.single().contains("WINDOWS"))
    }

    /** PasBuild builds with the first compiler `project.xml` declares (measured, 1.11.1); so does the import. */
    @Test
    fun `the compiler proposed is the first one declared`() {
        fun declaring(vararg names: String) = plan(
            reactor(
                "project.xml" to "<project><name>app</name><compilers>" +
                    names.joinToString("") { "<compiler><name>$it</name></compiler>" } +
                    "</compilers><build><mainSource>Main.pas</mainSource></build></project>",
            ),
        )

        assertEquals(PascalCompilerKind.BLAISE, declaring("Blaise", "fpc").compiler)
        assertEquals(PascalCompilerKind.FPC, declaring("fpc", "blaise").compiler)
        assertEquals("a name the plugin does not know is skipped", PascalCompilerKind.BLAISE, declaring("turbo", "blaise").compiler)
        assertNull("nothing declared, nothing proposed: the project's setting stays", declaring().compiler)
        assertEquals(emptyList<String>(), declaring("blaise").warnings)
    }

    @Test
    fun `a module that cannot be built with the proposed compiler is said`() {
        val reactor = reactor(
            "project.xml" to """
                <project><name>all</name><build><packaging>pom</packaging></build>
                  <modules><module>a</module><module>b</module></modules></project>""",
            "a/project.xml" to "<project><name>a</name><compilers><compiler><name>blaise</name></compiler></compilers><build><packaging>library</packaging></build></project>",
            "b/project.xml" to "<project><name>b</name><compilers><compiler><name>fpc</name></compiler></compilers><build><packaging>library</packaging></build></project>",
        )

        val plan = plan(reactor)

        assertEquals("the first module that declares one decides", PascalCompilerKind.BLAISE, plan.compiler)
        val warning = plan.warnings.single()
        assertTrue(warning, warning.contains("'b'") && warning.contains("fpc") && warning.contains("Blaise"))
    }

    @Test
    fun `external dependencies and a compiler the plugin does not know are said, not hidden`() {
        val reactor = reactor(
            "project.xml" to """
                <project><name>app</name>
                  <compilers><compiler><name>turbo</name></compiler></compilers>
                  <build><mainSource>Main.pas</mainSource></build>
                  <dependencies><dependency><name>fpgui-framework</name><version>1.0.0</version></dependency></dependencies>
                </project>""",
        )

        val warnings = plan(reactor).warnings

        assertEquals(2, warnings.size)
        assertTrue(warnings.toString(), warnings.any { it.contains("fpgui-framework") })
        assertTrue(warnings.toString(), warnings.any { it.contains("turbo") })
    }

    @Test
    fun `a module that could not be read is a warning of the plan`() {
        val reactor = reactor(
            "project.xml" to "<project><build><packaging>pom</packaging></build><modules><module>gone</module></modules></project>",
        )

        val plan = plan(reactor)

        assertTrue(plan.isEmpty)
        assertTrue(plan.warnings.single(), plan.warnings.single().contains("gone"))
    }

    // --- refined by `pasbuild resolve` ---------------------------------------------------------

    private val outside: Path = Paths.get("/elsewhere").toAbsolutePath()

    private fun resolvedModule(
        directory: Path = base,
        defines: List<String> = emptyList(),
        unitPaths: List<Path> = emptyList(),
        dependencies: List<PasBuildResolvedDependency> = emptyList(),
        source: String = "src/main/pascal",
        executable: String? = "target/demo",
    ) = PasBuildResolvedModule(
        name = "demo",
        directory = directory,
        type = PasBuildProjectType.APPLICATION,
        defines = defines,
        unitPaths = unitPaths,
        dependencies = dependencies,
        sourceDirectory = directory.resolve(source),
        testSourceDirectory = directory.resolve("src/test/pascal"),
        outputDirectory = directory.resolve("target"),
        executable = executable?.let(directory::resolve),
    )

    private fun refined(
        reactor: PasBuildReactor,
        module: PasBuildResolvedModule,
        withSources: Set<Path> = emptySet(),
    ): PasBuildImportPlan =
        PasBuildImport.plan(
            reactor = reactor,
            isDirectory = { true },
            resolved = PasBuildResolved(listOf(module)),
            holdsSources = { it in withSources },
        )

    @Test
    fun `without the tool's answer no library is promised`() {
        assertTrue(plan(reactor("project.xml" to single)).libraryRoots.isEmpty())
    }

    @Test
    fun `the tool's defines, directories and executable replace the estimate`() {
        val module = resolvedModule(defines = listOf("APPDEF", "FROMTOOL"), source = "source", executable = "bin/demo.exe")

        val plan = refined(reactor("project.xml" to single), module)

        assertEquals(listOf("APPDEF", "FROMTOOL"), plan.defines)
        assertEquals(listOf(file("source")), plan.sourceRoots)
        assertEquals(file("bin/demo.exe"), plan.executable)
        assertEquals("the entry point follows the tool's source directory", file("source/Main.pas"), plan.mainSource)
    }

    @Test
    fun `a unit path outside the project that holds sources becomes a library root, once`() {
        val sources = outside.resolve("lib/src")
        val compiled = outside.resolve("repo/core/1.0.0/units")
        val module = resolvedModule(unitPaths = listOf(file("src/main/pascal"), sources, compiled, sources, file("target/units")))

        val plan = refined(reactor("project.xml" to single), module, withSources = setOf(sources, file("src/main/pascal")))

        assertEquals("not the compiled units, and nothing of the project itself", listOf(sources), plan.libraryRoots)
    }

    @Test
    fun `a local dependency's source directory outside the project is a library root, and covers what is under it`() {
        val sibling = outside.resolve("core/src/main/pascal")
        val module = resolvedModule(
            unitPaths = listOf(sibling.resolve("util")),
            dependencies = listOf(PasBuildResolvedDependency("core", "1.0.0", "local", sibling)),
        )

        val plan = refined(reactor("project.xml" to single), module, withSources = setOf(sibling.resolve("util")))

        assertEquals(listOf(sibling), plan.libraryRoots)
        assertTrue(plan.warnings.toString(), plan.warnings.isEmpty())
    }

    @Test
    fun `a dependency that comes as compiled units is named, with what that means`() {
        val xml = single.replace("</project>", "<dependencies><dependency><name>core</name><version>1.0.0</version></dependency></dependencies></project>")
        val module = resolvedModule(
            unitPaths = listOf(outside.resolve("repo/core/1.0.0/units")),
            dependencies = listOf(PasBuildResolvedDependency("core", "1.0.0", "external", null)),
        )

        val plan = refined(reactor("project.xml" to xml), module)

        assertTrue(plan.libraryRoots.isEmpty())
        val warning = plan.warnings.single()
        assertTrue(warning, warning.contains("core") && warning.contains("1.0.0") && warning.contains("compiled"))
    }

    @Test
    fun `a module the tool did not answer for keeps its estimate`() {
        val elsewhere = resolvedModule(directory = outside.resolve("other"))

        val plan = refined(reactor("project.xml" to single), elsewhere)

        assertEquals(listOf(file("src/main/pascal")), plan.sourceRoots)
        assertEquals(file("target/demo"), plan.executable)
    }
}
