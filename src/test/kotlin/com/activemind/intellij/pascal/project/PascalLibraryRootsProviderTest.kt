package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * Exposing the Free Pascal sources to the IDE (CLAUDE.md §12.7).
 *
 * The tree is built here rather than taken from the machine, for the same reason detection is switched
 * off under test: a suite that indexed whatever the host has installed would pass or fail according to
 * whether `fpc-src` happens to be present.
 */
class PascalLibraryRootsProviderTest : BasePlatformTestCase() {

    private lateinit var sources: Path

    override fun setUp() {
        super.setUp()
        sources = Files.createTempDirectory("fpcsrc")
        listOf("rtl/inc", "rtl/objpas", "rtl/linux", "rtl/unix", "rtl/x86_64", "packages/fcl-base/src")
            .forEach { Files.createDirectories(sources.resolve(it)) }
    }

    override fun tearDown() {
        try {
            // The light project is shared: what one test recorded must not be another test's library.
            pasbuild().contributedLibraryRoots = mutableListOf()
            settings().fpcSourceDirectory = ""
            settings().compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.FPC
            settings().state.blaiseExecutablePath = ""
            PascalLibraryRoots.getInstance(project).refresh()
            sources.toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    private fun settings() = PascalToolchainSettings.getInstance(project)

    private fun pasbuild() = com.activemind.intellij.pascal.pasbuild.PasBuildSettings.getInstance(project).state

    /** What a PasBuild import recorded as dependency sources is a second library, apart from the RTL. */
    fun testDependencySourcesAreALibraryOfTheirOwn() {
        val dependency = Files.createDirectories(sources.resolve("dependency/src/main/pascal"))
        Files.writeString(dependency.resolve("Core.Math.pas"), "unit Core.Math;\ninterface\nimplementation\nend.\n")
        settings().fpcSourceDirectory = sources.toString()
        settings().state.targetOs = "linux"
        settings().state.targetCpu = "x86_64"
        pasbuild().contributedLibraryRoots = mutableListOf(dependency.toString(), sources.resolve("gone").toString())

        val libraries = PascalLibraryRootsProvider().getAdditionalProjectLibraries(project)

        assertEquals(2, libraries.size)
        val roots = libraries.map { library -> library.sourceRoots.map { it.path } }
        assertEquals("the directory that exists, not the one that has gone", listOf(dependency.toString()), roots[1])
        assertFalse(roots[0].toString(), dependency.toString() in roots[0])
        assertTrue(PascalLibraryRootsProvider().getRootsToWatch(project).any { it.path == dependency.toString() })

        val file = com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(dependency.resolve("Core.Math.pas"))
        assertTrue(
            "a dependency's file is read with the lenient configuration of a library file",
            PascalDefinesSettings.getInstance(project).isLibraryFile(file),
        )
    }

    /**
     * A project that builds with Blaise sees Blaise's sources (ADR-0004) — found from the file beside the
     * binary — and not Free Pascal's, even when those are configured: two `SysUtils` would answer.
     */
    fun testABlaiseProjectIndexesBlaisesSourcesAndNotFreePascals() {
        val home = Files.createDirectories(sources.resolve("blaise-home"))
        Files.createDirectories(home.resolve("rtl-src"))
        val stdlib = Files.createDirectories(home.resolve("stdlib-src"))
        Files.writeString(home.resolve("blaise.cfg"), "rtl-src=rtl-src\nunit-path=stdlib-src\n")
        Files.writeString(stdlib.resolve("sysutils.pas"), "unit SysUtils;\ninterface\nfunction IntToStr(V: Int64): string;\nimplementation\nend.\n")
        settings().fpcSourceDirectory = sources.toString()
        settings().state.targetOs = "linux"
        settings().state.targetCpu = "x86_64"
        settings().compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE
        settings().state.blaiseExecutablePath = home.resolve("blaise").toString()
        PascalLibraryRoots.getInstance(project).refresh()

        val library = PascalLibraryRootsProvider().getAdditionalProjectLibraries(project).single()

        assertEquals(listOf("stdlib-src", "rtl-src"), library.sourceRoots.map { it.name })
        assertEquals("Blaise Sources", (library as com.intellij.navigation.ItemPresentation).presentableText)

        myFixture.configureByText("App.pas", "program App;\nuses SysUtils;\nbegin\n  WriteLn(IntTo<caret>Str(1));\nend.\n")
        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertNotNull(target)
        assertEquals(stdlib.resolve("sysutils.pas").toString(), target!!.containingFile.virtualFile.path)
    }

    fun testWithoutAnImportThereIsNoDependencyLibrary() {
        settings().fpcSourceDirectory = sources.toString()

        assertEquals(1, PascalLibraryRootsProvider().getAdditionalProjectLibraries(project).size)
    }

    /** An unconfigured project must contribute nothing, not a guess. */
    fun testNoLibraryWithoutSources() {
        assertTrue(PascalLibraryRootsProvider().getAdditionalProjectLibraries(project).isEmpty())
    }

    fun testTheConfiguredSourcesBecomeALibrary() {
        settings().fpcSourceDirectory = sources.toString()
        settings().state.targetOs = "linux"
        settings().state.targetCpu = "x86_64"

        val libraries = PascalLibraryRootsProvider().getAdditionalProjectLibraries(project)

        assertEquals(1, libraries.size)
        val roots = libraries.single().sourceRoots.map { it.path }
        assertTrue(roots.toString(), roots.any { it.endsWith("rtl/inc") })
        assertTrue(roots.toString(), roots.any { it.endsWith("rtl/objpas") })
        assertTrue(roots.toString(), roots.any { it.endsWith("packages/fcl-base/src") })
    }

    /**
     * The order every caller uses: write the setting, then refresh. The witness is the platform's own
     * index, not this plugin's list — the list was right all along while the platform had heard nothing.
     */
    fun testSettingTheSourcesReachesThePlatformsIndex() {
        val unit = sources.resolve("rtl/inc/zzprobe.pp")
        Files.writeString(unit, "unit zzprobe;\ninterface\nimplementation\nend.\n")
        val file = com.intellij.openapi.vfs.LocalFileSystem.getInstance().refreshAndFindFileByNioFile(unit)!!
        val index = com.intellij.openapi.roots.ProjectFileIndex.getInstance(project)
        assertFalse(index.isInLibrary(file))

        settings().fpcSourceDirectory = sources.toString()
        settings().state.targetOs = "linux"
        settings().state.targetCpu = "x86_64"
        PascalLibraryRoots.getInstance(project).refresh()

        assertTrue("the platform indexes the sources as a library", index.isInLibrary(file))
    }

    /** Watching them is what keeps the index honest when a distribution updates the sources. */
    fun testTheRootsAreWatched() {
        settings().fpcSourceDirectory = sources.toString()

        assertTrue(PascalLibraryRootsProvider().getRootsToWatch(project).isNotEmpty())
    }

    /** A path that is not a source tree is not turned into an empty library that means nothing. */
    fun testAPathThatIsNotASourceTreeContributesNothing() {
        val elsewhere = Files.createTempDirectory("elsewhere")
        try {
            settings().fpcSourceDirectory = elsewhere.toString()

            assertTrue(PascalLibraryRootsProvider().getAdditionalProjectLibraries(project).isEmpty())
        } finally {
            elsewhere.toFile().deleteRecursively()
        }
    }
}
