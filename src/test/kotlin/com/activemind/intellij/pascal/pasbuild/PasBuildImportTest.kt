package com.activemind.intellij.pascal.pasbuild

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

        val plan = plan(reactor, isDefined = { symbol -> when (symbol) { "UNIX" -> true; "WINDOWS" -> false; else -> null } })

        assertEquals(1, plan.warnings.size)
        assertTrue(plan.warnings.single(), plan.warnings.single().contains("gdi"))
        assertTrue(plan.warnings.single(), plan.warnings.single().contains("WINDOWS"))
    }

    @Test
    fun `external dependencies and a compiler other than fpc are said, not hidden`() {
        val reactor = reactor(
            "project.xml" to """
                <project><name>app</name>
                  <compilers><compiler><name>blaise</name></compiler></compilers>
                  <build><mainSource>Main.pas</mainSource></build>
                  <dependencies><dependency><name>fpgui-framework</name><version>1.0.0</version></dependency></dependencies>
                </project>""",
        )

        val warnings = plan(reactor).warnings

        assertEquals(2, warnings.size)
        assertTrue(warnings.toString(), warnings.any { it.contains("fpgui-framework") })
        assertTrue(warnings.toString(), warnings.any { it.contains("blaise") })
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
}
