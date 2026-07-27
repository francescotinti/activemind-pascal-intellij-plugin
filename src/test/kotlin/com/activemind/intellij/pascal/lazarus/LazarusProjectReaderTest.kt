package com.activemind.intellij.pascal.lazarus

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reading a Lazarus `.lpi` (CLAUDE.md §16.3).
 *
 * The shapes below are taken from the 485 `.lpi` files shipped with Lazarus 4.8, not invented: both
 * spellings of repeated elements occur in that corpus (`<Unit0>` … and plain `<Unit>` …), `MainUnit`
 * really is an index rather than a name, and paths really do arrive with Windows separators on a Linux
 * machine — with `PathDelim` declaring which separator was used, in all 485 files consistently.
 *
 * Everything here is read-only. §16.7 forbids writing these files until a round-trip story exists.
 */
class LazarusProjectReaderTest {

    private fun read(xml: String): LazarusProject =
        LazarusProjectReader.read(xml) ?: error("the reader returned nothing")

    // ------------------------------------------------------------------ basics

    @Test
    fun `reads the title`() {
        val project = read(
            """
            <?xml version="1.0" encoding="UTF-8"?>
            <CONFIG>
              <ProjectOptions>
                <Version Value="12"/>
                <General>
                  <Title Value="jpegexample"/>
                </General>
              </ProjectOptions>
            </CONFIG>
            """.trimIndent()
        )
        assertEquals("jpegexample", project.title)
    }

    @Test
    fun `the main unit is resolved through the index it is stored as`() {
        val project = read(
            """
            <CONFIG><ProjectOptions>
              <General><MainUnit Value="1"/></General>
              <Units Count="2">
                <Unit0><Filename Value="helper.pas"/><UnitName Value="Helper"/></Unit0>
                <Unit1><Filename Value="demo.lpr"/><IsPartOfProject Value="True"/></Unit1>
              </Units>
            </ProjectOptions></CONFIG>
            """.trimIndent()
        )
        assertEquals("demo.lpr", project.mainUnit?.fileName)
    }

    /** §16.3: "do not rely on the numeric unit indices without validating them". */
    @Test
    fun `an out-of-range main unit index yields no main unit rather than a wrong one`() {
        val project = read(
            """
            <CONFIG><ProjectOptions>
              <General><MainUnit Value="7"/></General>
              <Units Count="1"><Unit0><Filename Value="demo.lpr"/></Unit0></Units>
            </ProjectOptions></CONFIG>
            """.trimIndent()
        )
        assertNull("index 7 addresses nothing", project.mainUnit)
        assertEquals("the units themselves are still read", 1, project.units.size)
    }

    /** Lazarus 4.x writes repeated elements without an index; older files number them. */
    @Test
    fun `both spellings of the unit list are read`() {
        val project = read(
            """
            <CONFIG><ProjectOptions>
              <Units Count="2">
                <Unit><Filename Value="a.pas"/><UnitName Value="A"/></Unit>
                <Unit><Filename Value="b.pas"/><UnitName Value="B"/></Unit>
              </Units>
            </ProjectOptions></CONFIG>
            """.trimIndent()
        )
        assertEquals(listOf("a.pas", "b.pas"), project.units.map { it.fileName })
        assertEquals(listOf("A", "B"), project.units.map { it.unitName })
    }

    // ------------------------------------------------------------------ paths

    @Test
    fun `search paths are split and translated to the local separator`() {
        val project = read(
            """
            <CONFIG>
              <ProjectOptions><PathDelim Value="\"/></ProjectOptions>
              <CompilerOptions>
                <SearchPaths>
                  <OtherUnitFiles Value="..\..\src;..\..\src\ctrl"/>
                  <IncludeFiles Value="inc"/>
                  <Libraries Value="lib\win32"/>
                  <UnitOutputDirectory Value="lib\$(TargetCPU)-$(TargetOS)"/>
                </SearchPaths>
              </CompilerOptions>
            </CONFIG>
            """.trimIndent()
        )
        val sep = java.io.File.separator
        assertEquals(
            listOf("..${sep}..${sep}src", "..${sep}..${sep}src${sep}ctrl"),
            project.options.unitPaths,
        )
        assertEquals(listOf("inc"), project.options.includePaths)
        assertEquals(listOf("lib${sep}win32"), project.options.libraryPaths)
    }

    @Test
    fun `a forward-slash project is left alone`() {
        val project = read(
            """
            <CONFIG>
              <ProjectOptions><PathDelim Value="/"/></ProjectOptions>
              <CompilerOptions><SearchPaths><OtherUnitFiles Value="../src;../shared"/></SearchPaths></CompilerOptions>
            </CONFIG>
            """.trimIndent()
        )
        val sep = java.io.File.separator
        assertEquals(listOf("..${sep}src", "..${sep}shared"), project.options.unitPaths)
    }

    @Test
    fun `empty path entries are dropped rather than becoming the current directory`() {
        val project = read(
            """
            <CONFIG><CompilerOptions><SearchPaths>
              <OtherUnitFiles Value="src;;;other;"/>
            </SearchPaths></CompilerOptions></CONFIG>
            """.trimIndent()
        )
        assertEquals(listOf("src", "other"), project.options.unitPaths)
    }

    // ------------------------------------------------------------------ macros

    /** §16.4: an unknown macro is preserved, never guessed at. */
    @Test
    fun `unknown macros are preserved verbatim and reported`() {
        val project = read(
            """
            <CONFIG><CompilerOptions><SearchPaths>
              <OtherUnitFiles Value="$(SomethingNobodyInventoried)/units"/>
            </SearchPaths></CompilerOptions></CONFIG>
            """.trimIndent()
        )
        assertTrue(
            "the path must survive unexpanded: ${project.options.unitPaths}",
            project.options.unitPaths.single().contains("$(SomethingNobodyInventoried)"),
        )
        assertEquals(setOf("SomethingNobodyInventoried"), project.unknownMacros)
    }

    // ------------------------------------------------------------------ options

    @Test
    fun `defines are read out of the custom options`() {
        val project = read(
            """
            <CONFIG><CompilerOptions><Other>
              <CustomOptions Value="-gt -dWithSynBiDi -dUseCThreads -O2"/>
            </Other></CompilerOptions></CONFIG>
            """.trimIndent()
        )
        assertEquals(listOf("WithSynBiDi", "UseCThreads"), project.options.defines)
        assertEquals(
            "the original text is kept, because the rest of it matters to the build",
            "-gt -dWithSynBiDi -dUseCThreads -O2",
            project.options.customOptions,
        )
    }

    @Test
    fun `target, syntax mode and code generation are read`() {
        val project = read(
            """
            <CONFIG><CompilerOptions>
              <Target><Filename Value="bin/demo"/></Target>
              <Parsing><SyntaxOptions><SyntaxMode Value="Delphi"/></SyntaxOptions></Parsing>
              <CodeGeneration><TargetOS Value="win32"/><TargetCPU Value="i386"/></CodeGeneration>
            </CompilerOptions></CONFIG>
            """.trimIndent()
        )
        assertEquals("bin/demo", project.options.targetFileName)
        assertEquals("Delphi", project.options.syntaxMode)
        assertEquals("win32", project.options.targetOs)
        assertEquals("i386", project.options.targetCpu)
    }

    @Test
    fun `required packages are listed`() {
        val project = read(
            """
            <CONFIG><ProjectOptions><RequiredPackages Count="2">
              <Item1><PackageName Value="LCL"/></Item1>
              <Item2><PackageName Value="pascalscript"/></Item2>
            </RequiredPackages></ProjectOptions></CONFIG>
            """.trimIndent()
        )
        assertEquals(listOf("LCL", "pascalscript"), project.requiredPackages)
    }

    // ------------------------------------------------------------------ build modes

    @Test
    fun `build modes override the project options they specify and inherit the rest`() {
        val project = read(
            """
            <CONFIG>
              <ProjectOptions>
                <BuildModes Count="2">
                  <Item1 Name="default" Default="True"/>
                  <Item2 Name="Release">
                    <CompilerOptions>
                      <SearchPaths><UnitOutputDirectory Value="lib/release"/></SearchPaths>
                      <Other><CustomOptions Value="-dRELEASE"/></Other>
                    </CompilerOptions>
                  </Item2>
                </BuildModes>
              </ProjectOptions>
              <CompilerOptions>
                <SearchPaths><OtherUnitFiles Value="src"/><UnitOutputDirectory Value="lib/default"/></SearchPaths>
              </CompilerOptions>
            </CONFIG>
            """.trimIndent()
        )
        assertEquals(listOf("default", "Release"), project.buildModes.map { it.name })
        assertEquals("default", project.defaultBuildMode?.name)

        val release = project.buildModes.single { it.name == "Release" }
        assertEquals("the mode overrides what it states", "lib/release", release.options.unitOutputDirectory)
        assertEquals("and inherits what it does not", listOf("src"), release.options.unitPaths)
        assertEquals(listOf("RELEASE"), release.options.defines)
    }

    @Test
    fun `a project without build modes reports none rather than inventing one`() {
        val project = read("""<CONFIG><ProjectOptions><General><Title Value="x"/></General></ProjectOptions></CONFIG>""")
        assertTrue(project.buildModes.isEmpty())
        assertNull(project.defaultBuildMode)
    }

    // ------------------------------------------------------------------ safety

    /** §27.2: external entities must not be resolved. The payload below reads a local file if they are. */
    @Test
    fun `an external entity is refused rather than expanded`() {
        val xml = """
            <?xml version="1.0"?>
            <!DOCTYPE CONFIG [ <!ENTITY xxe SYSTEM "file:///etc/passwd"> ]>
            <CONFIG><ProjectOptions><General><Title Value="&xxe;"/></General></ProjectOptions></CONFIG>
        """.trimIndent()

        val project = LazarusProjectReader.read(xml)

        assertTrue(
            "nothing may be read from disk: ${project?.title}",
            project == null || project.title?.contains("root:") != true,
        )
    }

    @Test
    fun `a doctype alone is refused, since a project file has no use for one`() {
        val xml = """
            <!DOCTYPE CONFIG SYSTEM "http://example.invalid/lpi.dtd">
            <CONFIG><ProjectOptions><General><Title Value="x"/></General></ProjectOptions></CONFIG>
        """.trimIndent()
        assertNull("a DOCTYPE is the vector; refuse the file", LazarusProjectReader.read(xml))
    }

    @Test
    fun `malformed xml yields nothing instead of throwing`() {
        assertNull(LazarusProjectReader.read("<CONFIG><ProjectOptions>"))
        assertNull(LazarusProjectReader.read(""))
        assertNull(LazarusProjectReader.read("not xml at all"))
    }

    @Test
    fun `a file missing everything optional still reads`() {
        val project = read("<CONFIG/>")
        assertNull(project.title)
        assertNull(project.mainUnit)
        assertTrue(project.units.isEmpty())
        assertTrue(project.options.unitPaths.isEmpty())
        assertFalse("nothing unknown was seen", project.unknownMacros.isNotEmpty())
    }

    @Test
    fun `the format version is reported so an unfamiliar file can be treated with care`() {
        val project = read("""<CONFIG><ProjectOptions><Version Value="12"/></ProjectOptions></CONFIG>""")
        assertEquals(12, project.formatVersion)
        assertNotNull(project)
    }
}
