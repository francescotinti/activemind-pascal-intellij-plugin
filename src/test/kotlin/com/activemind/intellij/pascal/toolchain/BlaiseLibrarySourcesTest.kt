package com.activemind.intellij.pascal.toolchain

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/**
 * Where Blaise's own sources are (ADR-0004): the `blaise.cfg` beside the binary, read as the compiler reads
 * it — `unit-path=` (repeatable) and `rtl-src=`, one per line, relative to the file — and no process run.
 * The distribution's own file (0.16.2) is the first fixture.
 */
class BlaiseLibrarySourcesTest {

    private val home: Path = Files.createTempDirectory("blaise-home").toRealPath()
    private val blaise: Path = home.resolve("blaise")

    @After
    fun cleanUp() {
        home.toFile().deleteRecursively()
    }

    private fun directories(vararg names: String) = names.forEach { Files.createDirectories(home.resolve(it)) }

    private fun config(text: String) = Files.writeString(home.resolve("blaise.cfg"), text)

    @Test
    fun `the distribution's file gives the standard library and then the RTL`() {
        directories("rtl-src", "stdlib-src")
        config(
            "# Blaise compiler configuration.  Relative paths resolve against this file's\n" +
                "# directory, so the compiler finds its RTL + stdlib source wherever extracted.\n" +
                "rtl-src=rtl-src\nunit-path=stdlib-src\n",
        )

        assertEquals(listOf(home.resolve("stdlib-src"), home.resolve("rtl-src")), BlaiseLibrarySources.rootsFor(blaise))
    }

    @Test
    fun `unit paths repeat, may be absolute, and keep their order`() {
        val outside = Files.createTempDirectory("blaise-extra").toRealPath()
        try {
            directories("a", "b", "rtl-src")
            config("unit-path = b\r\nunit-path=$outside\nunit-path=a\nunit-path=b\n")

            assertEquals(
                listOf(home.resolve("b"), outside, home.resolve("a"), home.resolve("rtl-src")),
                BlaiseLibrarySources.rootsFor(blaise),
            )
        } finally {
            outside.toFile().deleteRecursively()
        }
    }

    @Test
    fun `without a file the RTL is the directory beside the binary`() {
        directories("rtl-src", "stdlib-src")

        assertEquals(listOf(home.resolve("rtl-src")), BlaiseLibrarySources.rootsFor(blaise))
    }

    @Test
    fun `a directory that is not there is not a root`() {
        directories("stdlib-src")
        config("rtl-src=moved-away\nunit-path=stdlib-src\nunit-path=typo\n")

        assertEquals(listOf(home.resolve("stdlib-src")), BlaiseLibrarySources.rootsFor(blaise))
    }

    @Test
    fun `what is not one of its keys is skipped`() {
        directories("stdlib-src", "cache", "rtl-src")
        config("rtl-cache=cache\nUNIT-PATH=cache\nunit-path=stdlib-src\nnonsense\n=x\nunit-path=\n#unit-path=cache\n")

        assertEquals(listOf(home.resolve("stdlib-src"), home.resolve("rtl-src")), BlaiseLibrarySources.rootsFor(blaise))
    }

    @Test
    fun `a file too large to be a configuration is not read`() {
        directories("stdlib-src", "rtl-src")
        config("unit-path=stdlib-src\n" + "#".repeat(BlaiseLibrarySources.MAX_CONFIG_BYTES))

        assertEquals(listOf(home.resolve("rtl-src")), BlaiseLibrarySources.rootsFor(blaise))
    }

    @Test
    fun `the roots are bounded`() {
        val names = (1..BlaiseLibrarySources.MAX_ROOTS + 20).map { "u$it" }
        directories(*names.toTypedArray())
        config(names.joinToString("\n") { "unit-path=$it" })

        assertEquals(BlaiseLibrarySources.MAX_ROOTS, BlaiseLibrarySources.rootsFor(blaise).size)
    }

    @Test
    fun `no executable, no roots`() {
        assertEquals(emptyList<Path>(), BlaiseCompilerDriver.librarySourceRoots(PascalToolchainState(), detect = true))
    }
}
