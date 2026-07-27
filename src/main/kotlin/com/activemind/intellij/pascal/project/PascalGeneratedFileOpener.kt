package com.activemind.intellij.pascal.project

import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.FileEditorManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity
import com.intellij.openapi.vfs.LocalFileSystem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path

/**
 * Remembers the file a new project should open with, until there is a window to open it in.
 *
 * The wizard's `setupProject` runs while the project is still being created — its editor manager does
 * not exist yet, and asking it to open a file there fails outright. So the wizard leaves the path here
 * and [PascalGeneratedFileOpener] picks it up once the project is open.
 */
@Service(Service.Level.PROJECT)
class PascalPendingFile {
    @Volatile
    var path: Path? = null

    companion object {
        fun getInstance(project: Project): PascalPendingFile = project.service()
    }
}

/**
 * Opens the file the new-project wizard generated, once there is somewhere to open it.
 *
 * A startup activity rather than `StartupManager.runAfterOpened`, which is marked internal and therefore
 * ruled out by CLAUDE.md §0.6.
 */
class PascalGeneratedFileOpener : ProjectActivity {

    override suspend fun execute(project: Project) {
        val pending = PascalPendingFile.getInstance(project)
        val path = pending.path ?: return
        pending.path = null

        val file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path) ?: return
        withContext(Dispatchers.EDT) {
            if (!project.isDisposed) {
                FileEditorManager.getInstance(project).openFile(file, true)
            }
        }
    }
}
