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
            // The light project is shared, and since refresh() reaches the platform so would this library.
            settings().fpcSourceDirectory = ""
            PascalLibraryRoots.getInstance(project).refresh()
            sources.toFile().deleteRecursively()
        } finally {
            super.tearDown()
        }
    }

    private fun settings() = PascalToolchainSettings.getInstance(project)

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
