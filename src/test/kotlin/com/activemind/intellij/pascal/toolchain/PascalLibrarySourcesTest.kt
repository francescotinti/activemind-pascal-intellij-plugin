package com.activemind.intellij.pascal.toolchain

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Choosing which of the FPC sources apply (CLAUDE.md §12.7, §15.3).
 *
 * The tree is built here rather than read from the machine: the selection rules must hold on a Windows
 * or macOS target from a Linux test run, and a test that depended on the local fpc installation would
 * assert nothing on a machine without one.
 */
class PascalLibrarySourcesTest {

    private lateinit var root: Path

    @Before
    fun setUp() {
        root = Files.createTempDirectory("fpcsrc")
        listOf(
            "rtl/inc", "rtl/objpas", "rtl/objpas/sysutils", "rtl/linux", "rtl/unix", "rtl/win",
            "rtl/x86_64", "rtl/aarch64", "rtl/atari", "rtl/amicommon",
            "packages/fcl-base/src", "packages/fcl-json/src", "packages/x11/src", "packages/gtk2/src",
        ).forEach { Files.createDirectories(root.resolve(it)) }
    }

    @After
    fun tearDown() {
        root.toFile().deleteRecursively()
    }

    private fun namesFor(os: String, cpu: String): List<String> =
        PascalLibrarySources.rootsFor(root, os, cpu).map { root.relativize(it).toString().replace('\\', '/') }

    @Test
    fun `a linux target gets its own directory, the unix family and the cpu`() {
        val names = namesFor("linux", "x86_64")

        assertTrue(names.toString(), names.containsAll(listOf("rtl/linux", "rtl/unix", "rtl/x86_64")))
        assertTrue(names.toString(), names.containsAll(listOf("rtl/inc", "rtl/objpas")))
    }

    /**
     * The reason the filtering exists: twenty platforms ship a `sysutils.pp`, and indexing the tree
     * whole would let any of them answer for the one in use.
     */
    @Test
    fun `no other platform is indexed`() {
        val names = namesFor("linux", "x86_64")

        assertTrue(names.toString(), names.none { it.startsWith("rtl/atari") })
        assertTrue(names.toString(), names.none { it.startsWith("rtl/amicommon") })
        assertTrue(names.toString(), names.none { it.startsWith("rtl/aarch64") })
        assertTrue(names.toString(), names.none { it.startsWith("rtl/win") })
    }

    @Test
    fun `a windows target gets the win family instead`() {
        val names = namesFor("win64", "x86_64")

        assertTrue(names.toString(), names.contains("rtl/win"))
        assertTrue(names.toString(), names.none { it == "rtl/unix" })
    }

    /** An unknown target still gets the platform-independent directories rather than nothing. */
    @Test
    fun `an unrecognised target degrades to the shared directories`() {
        val names = namesFor("msdos", "i8086")

        assertTrue(names.toString(), names.containsAll(listOf("rtl/inc", "rtl/objpas")))
        assertTrue(names.toString(), names.none { it == "rtl/unix" || it == "rtl/win" })
    }

    /** Only `fcl-*`: the C-library bindings are a cost every user would pay for a few users' benefit. */
    @Test
    fun `only the fcl packages are indexed`() {
        val names = namesFor("linux", "x86_64")

        assertTrue(names.toString(), names.containsAll(listOf("packages/fcl-base/src", "packages/fcl-json/src")))
        assertTrue(names.toString(), names.none { it.startsWith("packages/x11") || it.startsWith("packages/gtk2") })
    }

    /** A directory that is named but absent must be dropped, not passed on as a root that cannot exist. */
    @Test
    fun `directories that do not exist are dropped`() {
        assertTrue(PascalLibrarySources.rootsFor(root.resolve("nowhere"), "linux", "x86_64").isEmpty())
    }

    @Test
    fun `an empty target falls back to the host rather than producing nothing`() {
        val names = namesFor("", "")

        assertTrue(names.toString(), names.containsAll(listOf("rtl/inc", "rtl/objpas")))
    }

    @Test
    fun `a tree is recognised where it lies`() {
        assertEquals(root, PascalLibrarySources.resolveTree(root))
    }

    /** A Lazarus install nests the tree under the compiler version; Fedora does not. Both are trees. */
    @Test
    fun `a tree nested under a version directory is recognised`() {
        val outer = Files.createTempDirectory("fpcsrc-versioned")
        try {
            val inner = outer.resolve("3.2.2")
            Files.createDirectories(inner.resolve("rtl/inc"))

            assertEquals(inner, PascalLibrarySources.resolveTree(outer))
        } finally {
            outer.toFile().deleteRecursively()
        }
    }

    @Test
    fun `a directory that is not a source tree is not mistaken for one`() {
        val other = Files.createTempDirectory("not-fpcsrc")
        try {
            Files.createDirectories(other.resolve("documents"))
            assertNull(PascalLibrarySources.resolveTree(other))
        } finally {
            other.toFile().deleteRecursively()
        }
    }
}
