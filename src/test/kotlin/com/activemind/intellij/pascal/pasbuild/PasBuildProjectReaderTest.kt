package com.activemind.intellij.pascal.pasbuild

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The shapes are the ones `pasbuild` 1.11.1 accepted on this machine (docs/HISTORY.md, 2026-12-07). */
class PasBuildProjectReaderTest {

    private fun read(xml: String): PasBuildProject =
        PasBuildProjectReader.read(xml.trimIndent()) ?: error("the fixture did not read")

    @Test
    fun `an application with everything declared`() {
        val project = read(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <project>
              <name>demo</name>
              <version>1.2.0</version>
              <compilers>
                <compiler><name>fpc</name><minimumVersion>3.2.2</minimumVersion></compiler>
                <compiler><name>Blaise</name></compiler>
              </compilers>
              <build>
                <mainSource>Main.pas</mainSource>
                <executableName>demo-cli</executableName>
                <outputDirectory>out</outputDirectory>
                <defines><define>APPDEF</define><define> UseCThreads </define></defines>
                <compilerOptions><option>-vh</option></compilerOptions>
                <unitPaths>
                  <path condition="UNIX">core/x11</path>
                  <path>core/common</path>
                </unitPaths>
                <includePaths><path condition="WINDOWS">inc/win</path></includePaths>
              </build>
              <test><testSource>TestRunner.pas</testSource></test>
              <dependencies>
                <dependency><name>fpgui-framework</name><version>1.0.0</version></dependency>
              </dependencies>
            </project>
            """,
        )

        assertEquals("demo", project.name)
        assertEquals("1.2.0", project.version)
        assertEquals(PasBuildProjectType.APPLICATION, project.type)
        assertEquals("Main.pas", project.mainSource)
        assertEquals("demo-cli", project.executableName)
        assertEquals("out", project.outputDirectory)
        assertEquals(listOf("APPDEF", "UseCThreads"), project.defines)
        assertEquals(listOf("-vh"), project.compilerOptions)
        assertEquals(
            listOf(PasBuildPath("core/x11", "UNIX"), PasBuildPath("core/common", null)),
            project.unitPaths,
        )
        assertEquals(listOf(PasBuildPath("inc/win", "WINDOWS")), project.includePaths)
        assertEquals(
            listOf(PasBuildCompiler("fpc", "3.2.2"), PasBuildCompiler("Blaise", null)),
            project.compilers,
        )
        assertEquals("TestRunner.pas", project.testSource)
        assertEquals(listOf(PasBuildDependency("fpgui-framework", "1.0.0")), project.dependencies)
        assertFalse(project.manualUnitPaths)
    }

    @Test
    fun `what is not declared takes PasBuild's conventions`() {
        val project = read("<project><name>lib</name><build><packaging>library</packaging></build></project>")

        assertEquals(PasBuildProjectType.LIBRARY, project.type)
        assertEquals("src/main/pascal", project.sourceDirectory)
        assertEquals("src/test/pascal", project.testSourceDirectory)
        assertEquals("target", project.outputDirectory)
        assertEquals("the project name, as `pasbuild resolve` reports for a library", "lib", project.executableName)
        assertNull(project.mainSource)
        assertTrue(project.profiles.isEmpty())
        assertTrue(project.modules.isEmpty())
    }

    @Test
    fun `the type is read under both spellings and an unknown word is an application`() {
        assertEquals(
            PasBuildProjectType.LIBRARY,
            read("<project><build><projectType>library</projectType></build></project>").type,
        )
        assertEquals(PasBuildProjectType.POM, read("<project><build><packaging> POM </packaging></build></project>").type)
        assertEquals(
            PasBuildProjectType.APPLICATION,
            read("<project><build><packaging>bundle</packaging></build></project>").type,
        )
    }

    @Test
    fun `an aggregator lists its modules in order and a module its dependencies`() {
        val root = read(
            """
            <project>
              <name>multi</name>
              <build><packaging>pom</packaging></build>
              <modules><module>core</module><module>apps/editor</module></modules>
            </project>
            """,
        )
        assertEquals(listOf("core", "apps/editor"), root.modules)

        val app = read(
            """
            <project>
              <name>app</name>
              <build><mainSource>App.pas</mainSource></build>
              <moduleDependencies><module>../core</module></moduleDependencies>
            </project>
            """,
        )
        assertEquals(listOf("../core"), app.moduleDependencies)
    }

    @Test
    fun `profiles carry their defines and options and are found in any case`() {
        val project = read(
            """
            <project>
              <build><mainSource>Main.pas</mainSource></build>
              <profiles>
                <profile>
                  <id>debug</id>
                  <defines><define>DEBUG</define></defines>
                  <compilerOptions><option>-g</option><option>-gw3</option><option>-O-</option></compilerOptions>
                </profile>
                <profile><id>release</id></profile>
                <profile><defines><define>ORPHAN</define></defines></profile>
              </profiles>
            </project>
            """,
        )

        assertEquals("a profile without an id cannot be selected", listOf("debug", "release"), project.profiles.map { it.id })
        val debug = project.profile("DEBUG")
        assertNotNull(debug)
        assertEquals(listOf("DEBUG"), debug!!.defines)
        assertEquals(listOf("-g", "-gw3", "-O-"), debug.compilerOptions)
        assertNull(project.profile("missing"))
    }

    @Test
    fun `a custom source directory and manual unit paths`() {
        val project = read(
            """
            <project>
              <build>
                <mainSource>Demo.pas</mainSource>
                <sourceDirectory>.</sourceDirectory>
                <manualUnitPaths>Yes</manualUnitPaths>
              </build>
            </project>
            """,
        )
        assertEquals(".", project.sourceDirectory)
        assertTrue(project.manualUnitPaths)
    }

    @Test
    fun `the test source directory is read under test, where PasBuild reads it`() {
        val honoured = read("<project><test><testSourceDirectory>tests</testSourceDirectory></test></project>")
        assertEquals("tests", honoured.testSourceDirectory)

        val ignored = read("<project><build><testSourceDirectory>tests</testSourceDirectory></build></project>")
        assertEquals("PasBuild ignores it there, so must the editor", "src/test/pascal", ignored.testSourceDirectory)
    }

    // ------------------------------------------------------------------ not ours, or not safe

    @Test
    fun `an xml file that is not a PasBuild project is not claimed`() {
        assertNull("another root", PasBuildProjectReader.read("<settings><compilers/></settings>"))
        assertNull(
            "a project.xml of some other tool: none of PasBuild's elements",
            PasBuildProjectReader.read("<project><pomVersion>3</pomVersion><name>old</name></project>"),
        )
    }

    @Test
    fun `malformed input gives nothing instead of throwing`() {
        assertNull(PasBuildProjectReader.read("<project><build>"))
        assertNull(PasBuildProjectReader.read(""))
    }

    /** §27.2: the payload reads a local file if external entities are resolved. */
    @Test
    fun `an external entity is refused rather than expanded`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE project [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <project><name>&xxe;</name><build><mainSource>Main.pas</mainSource></build></project>
        """.trimIndent()
        assertNull(PasBuildProjectReader.read(xml))
    }

    @Test
    fun `a doctype alone is refused`() {
        val xml = """<!DOCTYPE project SYSTEM "http://example.invalid/p.dtd"><project><build/></project>"""
        assertNull(PasBuildProjectReader.read(xml))
    }
}
