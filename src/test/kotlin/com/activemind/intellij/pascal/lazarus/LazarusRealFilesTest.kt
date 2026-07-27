package com.activemind.intellij.pascal.lazarus

import org.junit.Assume.assumeTrue
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * The reader against a real Lazarus installation (CLAUDE.md §16.8: fixtures of representative versions).
 *
 * Hand-written fixtures only prove the reader handles the shapes I thought of. These are the shapes
 * Lazarus actually writes, across every format version it has left lying in its own tree.
 *
 * Skipped when no Lazarus is installed, so the ordinary suite never depends on it (§22.1).
 */
class LazarusRealFilesTest {

    private val lazarusHome: File? = listOf("/usr/lib64/lazarus", "/usr/lib/lazarus", "/usr/share/lazarus")
        .map(::File)
        .firstOrNull { it.isDirectory }

    @Test
    fun `every project file Lazarus ships is read without throwing`() {
        val home = lazarusHome
        assumeTrue("no Lazarus installation found", home != null)

        val files = home!!.walkTopDown().filter { it.extension == "lpi" }.toList()
        assumeTrue("installation carries no project files", files.size > 20)

        val unreadable = mutableListOf<String>()
        var withTitle = 0
        var withMainUnit = 0
        val versions = sortedSetOf<Int>()
        val unknownMacros = sortedSetOf<String>()

        for (file in files) {
            val project = LazarusProjectReader.read(file.readText())
            if (project == null) {
                unreadable += file.name
                continue
            }
            if (project.title != null) withTitle++
            if (project.mainUnit != null) withMainUnit++
            project.formatVersion?.let(versions::add)
            unknownMacros += project.unknownMacros
        }

        println("lazarus: ${files.size} .lpi, versions $versions, $withTitle titled, $withMainUnit with a main unit")
        if (unknownMacros.isNotEmpty()) println("macros not in the inventory: $unknownMacros")

        assertTrue("unreadable project files: $unreadable", unreadable.isEmpty())
        assertTrue("a main unit should be found in most projects", withMainUnit > files.size / 4)
        assertTrue("several format versions should be represented", versions.size >= 3)
    }

    @Test
    fun `every package file Lazarus ships is read without throwing`() {
        val home = lazarusHome
        assumeTrue("no Lazarus installation found", home != null)

        val files = home!!.walkTopDown().filter { it.extension == "lpk" }.toList()
        assumeTrue("installation carries no package files", files.size > 20)

        // A .lpk is a different document with the same syntax; the reader must decline it rather than
        // return a hollow project, and must never throw on it.
        val crashed = files.filter {
            runCatching { LazarusProjectReader.read(it.readText()) }.isFailure
        }
        assertTrue("threw on: ${crashed.map { it.name }}", crashed.isEmpty())
    }
}
