package com.activemind.intellij.pascal.run

import com.intellij.execution.filters.OpenFileHyperlinkInfo
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * Clickable diagnostics (CLAUDE.md §15.11: "errore FPC cliccabile").
 *
 * A light platform test, because a hyperlink needs a real project and VFS. Parsing itself is covered
 * without a platform in `PascalCompilerOutputParserTest`.
 */
class PascalConsoleFilterTest : BasePlatformTestCase() {

    private fun filterFor(workingDirectory: Path?) = PascalConsoleFilter(project, workingDirectory)

    /**
     * A REAL file on disk, not `addFileToProject`.
     *
     * The fixture's files live in an in-memory filesystem, which `LocalFileSystem` cannot see — so a
     * fixture file would make this test fail while production worked. The filter deliberately uses the
     * cheap VFS lookup, since in a real IDE the project's files are already in the VFS; here the test
     * primes it with an explicit refresh.
     */
    private fun onDisk(name: String, text: String): Pair<Path, VirtualFile> {
        val directory = Files.createTempDirectory("pascal-console-filter")
        val file = directory.resolve(name)
        Files.writeString(file, text)
        val virtualFile = requireNotNull(LocalFileSystem.getInstance().refreshAndFindFileByNioFile(file))
        return directory to virtualFile
    }

    fun testLinksAnErrorWithLineAndColumnToTheFile() {
        val (directory, virtualFile) = onDisk("main.pas", "program Main;\nbegin\nend.")

        val line = "main.pas(2,3) Error: Boom"
        val result = filterFor(directory).applyFilter(line, line.length)

        assertNotNull("the diagnostic must become a hyperlink", result)
        val info = result!!.firstHyperlinkInfo as? OpenFileHyperlinkInfo
        assertNotNull("expected an open-file hyperlink", info)
        assertEquals(virtualFile, info!!.virtualFile)
    }

    /** The link covers only the position prefix, so the message text stays selectable. */
    fun testTheLinkSpansOnlyThePositionPrefix() {
        val (directory, _) = onDisk("main.pas", "program Main;\nbegin\nend.")

        val line = "main.pas(2,3) Error: Boom"
        val result = filterFor(directory).applyFilter(line, line.length)!!
        val item = result.resultItems.single()

        assertEquals(0, item.highlightStartOffset)
        assertEquals("main.pas(2,3)".length, item.highlightEndOffset)
    }

    fun testAMessageWithoutAPositionIsNotALink() {
        val line = "Fatal: Compilation aborted"
        assertNull("there is nothing to navigate to", filterFor(null).applyFilter(line, line.length))
    }

    fun testABannerLineIsNotALink() {
        val line = "Target OS: Linux for x86-64"
        assertNull(filterFor(null).applyFilter(line, line.length))
    }

    fun testARelativePathWithoutAWorkingDirectoryIsNotALink() {
        val line = "main.pas(2,3) Error: Boom"
        assertNull(
            "a relative path cannot be resolved without a working directory",
            filterFor(null).applyFilter(line, line.length),
        )
    }

    fun testAPathThatIsNotOnDiskIsNotALink() {
        val line = "/nowhere/absent.pas(1,1) Error: Boom"
        assertNull(filterFor(null).applyFilter(line, line.length))
    }
}
