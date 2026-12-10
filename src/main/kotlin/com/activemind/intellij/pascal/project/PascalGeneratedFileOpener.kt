package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.pasbuild.PasBuildImporter
import com.intellij.openapi.application.EDT
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.fileEditor.OpenFileDescriptor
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

    /**
     * The module the wizard asked for, if it asked for one.
     *
     * Recorded rather than acted on for the same reason as [path], and for a sharper one: creating a
     * module while `setupProject` runs writes the `.iml` and then fails with
     * `Cannot find module entity for ModuleId(...)`, because the workspace model has no entity behind
     * the module bridge yet. The files appear on disk and the module does not exist — which is exactly
     * what it looks like when nothing works and nothing is reported.
     */
    @Volatile
    var moduleRequest: Pair<Path, Path?>? = null

    /**
     * The `project.xml` the wizard wrote for a PasBuild layout: imported once the module exists, for the
     * same reason the module itself waits (ADR-0004).
     */
    @Volatile
    var pasBuildProjectFile: Path? = null

    /**
     * Set when the wizard chose the compiler, the mode or anything else the editor reads files with: every
     * such write goes through `PascalDefinesSettings.configurationChanged()` (CLAUDE.md 0-bis 14), and that
     * needs the project open too.
     */
    @Volatile
    var configurationChanged: Boolean = false

    companion object {
        fun getInstance(project: Project): PascalPendingFile = project.service()
    }
}

/**
 * Finishes what the new-project wizard could not: creates the module, then opens the generated file.
 *
 * A startup activity rather than `StartupManager.runAfterOpened`, which is marked internal and therefore
 * ruled out by CLAUDE.md §0.6.
 */
class PascalGeneratedFileOpener : ProjectActivity {

    override suspend fun execute(project: Project) {
        val pending = PascalPendingFile.getInstance(project)

        // The module first: everything else in the project is invisible to the IDE until it has a
        // content root, so this is what decides whether the project that just appeared is usable.
        pending.moduleRequest?.let { (root, sources) ->
            pending.moduleRequest = null
            PascalProjectModule.ensureExists(project, root, sources)
        }

        // The compiler the wizard chose decides how every file is read: say so before anything is read
        // with the default one. For a project that is seconds old the reindex costs nothing.
        if (pending.configurationChanged) {
            pending.configurationChanged = false
            withContext(Dispatchers.EDT) {
                if (!project.isDisposed) PascalDefinesSettings.getInstance(project).configurationChanged()
            }
        }

        // The wizard's own file, just written at the user's request: read, never run (§27.4).
        pending.pasBuildProjectFile?.let { projectFile ->
            pending.pasBuildProjectFile = null
            withContext(Dispatchers.EDT) {
                if (!project.isDisposed) PasBuildImporter.importFromDisk(project, projectFile)
            }
        }

        val path = pending.path ?: return
        pending.path = null

        val file = LocalFileSystem.getInstance().refreshAndFindFileByNioFile(path) ?: return
        withContext(Dispatchers.EDT) {
            if (!project.isDisposed) {
                // `FileEditorManager.openFile(file, focus)` and its siblings are deprecated in 2026.3 and the
                // replacement there is a suspend overload the 2026.2 SDK does not have. `OpenFileDescriptor`
                // navigates through the platform's own `FileNavigator` on both.
                OpenFileDescriptor(project, file).navigate(true)
            }
        }
    }
}
