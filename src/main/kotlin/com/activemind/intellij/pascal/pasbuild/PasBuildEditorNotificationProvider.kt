package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.openapi.fileEditor.FileEditor
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.project.ProjectManager
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.openapi.vfs.newvfs.BulkFileListener
import com.intellij.openapi.vfs.newvfs.events.VFileEvent
import com.intellij.ui.EditorNotificationPanel
import com.intellij.ui.EditorNotificationProvider
import com.intellij.ui.EditorNotifications
import java.nio.file.Path
import java.nio.file.Paths
import java.util.function.Function
import javax.swing.JComponent

/** What the banner on a `project.xml` has to say. */
enum class PasBuildFileStatus {
    /** Not a PasBuild file, not part of what was imported, or imported and unchanged. */
    NONE,

    /** A PasBuild project file in a project where none was imported. */
    NOT_IMPORTED,

    /** A file of the imported reactor, which no longer says what it said at import time. */
    CHANGED,
}

/**
 * A banner on a PasBuild `project.xml`: "import" when nothing was, "reload" when the reactor changed
 * since (ADR-0004).
 *
 * It **offers**; the import stays the user's click (§27.4). Deciding reads the file — and, in an
 * imported project, the files of that one reactor by their declared paths — through the VFS: no
 * process, no index, nothing scanned, so it also answers in dumb mode.
 */
class PasBuildEditorNotificationProvider : EditorNotificationProvider, DumbAware {

    override fun collectNotificationData(project: Project, file: VirtualFile): Function<in FileEditor, out JComponent?>? {
        val status = statusOf(project, file)
        if (status == PasBuildFileStatus.NONE) return null
        return Function { editor ->
            EditorNotificationPanel(editor, EditorNotificationPanel.Status.Info).apply {
                val changed = status == PasBuildFileStatus.CHANGED
                text = PascalBundle.message(if (changed) "pasbuild.banner.changed" else "pasbuild.banner.notImported")
                createActionLabel(
                    PascalBundle.message(if (changed) "pasbuild.banner.reload" else "pasbuild.banner.import"),
                    Runnable { PasBuildImportAction.start(project) },
                )
            }
        }
    }

    companion object {

        fun statusOf(project: Project, file: VirtualFile): PasBuildFileStatus {
            if (file.name != PasBuildProject.FILE_NAME || file.isDirectory || !file.isValid) return PasBuildFileStatus.NONE

            val state = PasBuildSettings.getInstance(project).state
            val imported = state.projectFilePath.takeIf { it.isNotEmpty() }
                ?.let { file.fileSystem.findFileByPath(it.replace('\\', '/')) }
            if (imported == null) {
                val isPasBuild = runCatching { PasBuildProjectReader.read(VfsUtilCore.loadText(file)) }.getOrNull() != null
                return if (isPasBuild) PasBuildFileStatus.NOT_IMPORTED else PasBuildFileStatus.NONE
            }

            val service = PasBuildProjectService.getInstance(project)
            val reactor = service.reactor(imported) ?: return PasBuildFileStatus.NONE
            val path: Path = Paths.get(file.path).toAbsolutePath().normalize()
            // Another PasBuild project in the same tree is not this import's business.
            if (reactor.modules.none { it.projectFile == path }) return PasBuildFileStatus.NONE
            return if (service.fingerprintOf(imported) != state.importedFingerprint) PasBuildFileStatus.CHANGED else PasBuildFileStatus.NONE
        }
    }
}

/**
 * Re-asks for the banners when a `project.xml` is written, created or removed: the platform refreshes
 * them when a file is opened, not when a *sibling* module's file changes on disk.
 */
class PasBuildProjectFileListener : BulkFileListener {

    override fun after(events: List<VFileEvent>) {
        if (events.none { it.path.endsWith("/" + PasBuildProject.FILE_NAME) }) return
        ProjectManager.getInstance().openProjects.filterNot { it.isDisposed }.forEach { project ->
            EditorNotifications.getInstance(project).updateAllNotifications()
        }
    }
}
