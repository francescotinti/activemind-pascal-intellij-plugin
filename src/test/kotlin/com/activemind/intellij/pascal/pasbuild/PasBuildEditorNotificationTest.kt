package com.activemind.intellij.pascal.pasbuild

import com.intellij.openapi.application.runWriteAction
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider

/**
 * The banner on a PasBuild `project.xml`: it offers the import, it never performs it (§27.4).
 *
 * The provider is taken from the extension point — a class nobody registered would pass a test that
 * constructs it by hand.
 */
class PasBuildEditorNotificationTest : BasePlatformTestCase() {

    override fun tearDown() {
        try {
            // The light project is shared: an "imported" project must not outlive its test.
            PasBuildSettings.getInstance(project).loadState(PasBuildState())
        } catch (e: Throwable) {
            addSuppressedException(e)
        } finally {
            super.tearDown()
        }
    }

    private val application = "<project><name>demo</name><build><mainSource>Main.pas</mainSource></build></project>"

    private fun provider(): PasBuildEditorNotificationProvider =
        EditorNotificationProvider.EP_NAME.getExtensions(project).filterIsInstance<PasBuildEditorNotificationProvider>().single()

    private fun bannerOn(file: VirtualFile): String? {
        val editor = FileEditorManager.getInstance(project).openFile(file, false).first()
        val panel = provider().collectNotificationData(project, file)?.apply(editor) as EditorNotificationPanel?
        return panel?.text
    }

    private fun markImported(root: VirtualFile) {
        val service = PasBuildProjectService.getInstance(project)
        val state = PasBuildSettings.getInstance(project).state
        state.projectFilePath = service.reactor(root)!!.root.projectFile.toString()
        state.importedFingerprint = service.fingerprintOf(root)!!
    }

    private fun rewrite(file: VirtualFile, text: String) = runWriteAction { VfsUtil.saveText(file, text) }

    fun testAPasBuildFileThatWasNeverImportedOffersTheImport() {
        val file = myFixture.addFileToProject("project.xml", application).virtualFile

        assertEquals(PasBuildFileStatus.NOT_IMPORTED, PasBuildEditorNotificationProvider.statusOf(project, file))
        assertTrue(bannerOn(file).orEmpty(), bannerOn(file).orEmpty().contains("PasBuild"))
    }

    fun testAnotherToolsProjectXmlAndAnyOtherFileAreLeftAlone() {
        val maven1 = myFixture.addFileToProject("legacy/project.xml", "<project><pomVersion>3</pomVersion><name>old</name></project>").virtualFile
        val other = myFixture.addFileToProject("settings.xml", application).virtualFile

        assertEquals(PasBuildFileStatus.NONE, PasBuildEditorNotificationProvider.statusOf(project, maven1))
        assertEquals(PasBuildFileStatus.NONE, PasBuildEditorNotificationProvider.statusOf(project, other))
        assertNull(bannerOn(maven1))
    }

    fun testAnImportedFileIsQuietUntilItChanges() {
        val file = myFixture.addFileToProject("project.xml", application).virtualFile
        markImported(file)

        assertEquals(PasBuildFileStatus.NONE, PasBuildEditorNotificationProvider.statusOf(project, file))
        assertNull(bannerOn(file))

        rewrite(file, application.replace("Main.pas", "Other.pas"))

        assertEquals(PasBuildFileStatus.CHANGED, PasBuildEditorNotificationProvider.statusOf(project, file))
        assertTrue(bannerOn(file).orEmpty(), bannerOn(file).orEmpty().contains("changed"))
    }

    fun testAChangeInAModuleShowsOnEveryFileOfTheReactor() {
        val root = myFixture.addFileToProject(
            "project.xml",
            "<project><name>all</name><build><packaging>pom</packaging></build><modules><module>core</module></modules></project>",
        ).virtualFile
        val core = myFixture.addFileToProject("core/project.xml", "<project><name>core</name><build><packaging>library</packaging></build></project>").virtualFile
        markImported(root)
        assertEquals(PasBuildFileStatus.NONE, PasBuildEditorNotificationProvider.statusOf(project, core))

        rewrite(core, "<project><name>core</name><build><packaging>library</packaging><defines><define>NEW</define></defines></build></project>")

        assertEquals(PasBuildFileStatus.CHANGED, PasBuildEditorNotificationProvider.statusOf(project, core))
        assertEquals(PasBuildFileStatus.CHANGED, PasBuildEditorNotificationProvider.statusOf(project, root))
    }

    fun testAPasBuildFileOutsideTheImportedReactorIsNotNagged() {
        val imported = myFixture.addFileToProject("one/project.xml", application).virtualFile
        val stranger = myFixture.addFileToProject("two/project.xml", application).virtualFile
        markImported(imported)
        // The imported one is due for a reload: without this the stranger would be quiet for the wrong reason.
        rewrite(imported, application.replace("Main.pas", "Other.pas"))
        assertEquals(PasBuildFileStatus.CHANGED, PasBuildEditorNotificationProvider.statusOf(project, imported))

        assertEquals(PasBuildFileStatus.NONE, PasBuildEditorNotificationProvider.statusOf(project, stranger))
    }

    /** A comment or a reformat is not a change of what was imported. */
    fun testWhitespaceIsNotAChange() {
        val file = myFixture.addFileToProject("project.xml", application).virtualFile
        markImported(file)

        rewrite(file, "<!-- a note -->\n" + application.replace("<build>", "\n  <build>"))

        assertEquals(PasBuildFileStatus.NONE, PasBuildEditorNotificationProvider.statusOf(project, file))
    }
}
