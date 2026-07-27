package com.activemind.intellij.pascal.lazarus

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Finding the Lazarus projects in an IDE project (CLAUDE.md §16.6).
 *
 * Discovery must not scan the file tree — §4.3 and §18.2 forbid that for anything that runs on demand —
 * and re-reading must reflect an edited file, since the whole point of the import is to follow a project
 * that someone else is still editing.
 */
class LazarusProjectServiceTest : BasePlatformTestCase() {

    private val service: LazarusProjectService
        get() = LazarusProjectService.getInstance(project)

    fun testProjectFilesAreFound() {
        myFixture.addFileToProject("app/demo.lpi", MINIMAL)
        myFixture.addFileToProject("other/tool.lpi", MINIMAL)
        myFixture.addFileToProject("app/demo.lpr", "program Demo; begin end.")

        val found = service.findProjectFiles().map { it.name }.sorted()

        assertEquals(listOf("demo.lpi", "tool.lpi"), found)
    }

    fun testAProjectWithNoLazarusFilesFindsNone() {
        myFixture.addFileToProject("demo.lpr", "program Demo; begin end.")
        assertTrue(service.findProjectFiles().isEmpty())
    }

    fun testTheFileIsParsedIntoTheModel() {
        val file = myFixture.addFileToProject("app/demo.lpi", MINIMAL).virtualFile

        val read = service.read(file)

        assertEquals("demo", read?.title)
        assertEquals("demo.lpr", read?.mainUnit?.fileName)
    }

    fun testAFileThatIsNotALazarusProjectReadsAsNothing() {
        val file = myFixture.addFileToProject("app/broken.lpi", "<CONFIG><ProjectOptions>").virtualFile
        assertNull(service.read(file))
    }

    /** The cache must follow the file, or an import would apply yesterday's paths. */
    fun testReadingAgainAfterAnEditSeesTheEdit() {
        val file = myFixture.addFileToProject("app/demo.lpi", MINIMAL)
        assertEquals("demo", service.read(file.virtualFile)?.title)

        com.intellij.openapi.application.WriteAction.run<RuntimeException> {
            com.intellij.openapi.vfs.VfsUtil.saveText(file.virtualFile, MINIMAL.replace("demo", "renamed"))
        }

        assertEquals("renamed", service.read(file.virtualFile)?.title)
    }

    private companion object {
        val MINIMAL = """
            <?xml version="1.0" encoding="UTF-8"?>
            <CONFIG>
              <ProjectOptions>
                <Version Value="12"/>
                <General><Title Value="demo"/><MainUnit Value="0"/></General>
                <Units Count="1"><Unit0><Filename Value="demo.lpr"/></Unit0></Units>
              </ProjectOptions>
            </CONFIG>
        """.trimIndent()
    }
}
