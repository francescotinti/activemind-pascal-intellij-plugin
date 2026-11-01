package com.activemind.intellij.pascal.lazarus

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.progress.ProgressManager
import com.intellij.openapi.project.Project

/**
 * Import the settings of a Lazarus project (CLAUDE.md §16, §27.4).
 *
 * Deliberately an action rather than anything automatic. §27.4 forbids acting on a project's contents just
 * because it was opened, and §16.6 requires the import to be cancellable and never destructive — so
 * nothing happens until someone asks, and everything that will change is shown before it changes.
 *
 * The Lazarus files themselves are only ever read (§16.7).
 */
class LazarusImportAction : AnAction() {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(event: AnActionEvent) {
        event.presentation.isEnabled = event.project != null
    }

    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return

        // Finding the files queries an index and reading them touches disk: both belong under a
        // cancellable progress, off the EDT (§4.4, §16.6).
        val candidates = underProgress(project) {
            val service = LazarusProjectService.getInstance(project)
            service.findProjectFiles().mapNotNull { file ->
                service.read(file)?.let { LazarusCandidate(file, it) }
            }
        } ?: return

        if (candidates.isEmpty()) {
            notify(project, PascalBundle.message("lazarus.import.none"), NotificationType.INFORMATION)
            return
        }

        val dialog = LazarusImportDialog(project, candidates)
        if (!dialog.showAndGet()) return

        val plan = dialog.plan()
        plan.applyTo(PascalToolchainSettings.getInstance(project).state)
        // The plan may have changed defines and target: the roots the target selects and the conditional
        // configuration both have to hear it now, not at the next project open.
        com.activemind.intellij.pascal.project.PascalLibraryRoots.getInstance(project).refresh()
        com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project).configurationChanged()
        notify(project, PascalBundle.message("lazarus.import.done"), NotificationType.INFORMATION)
    }

    private fun <T> underProgress(project: Project, work: () -> T): T? =
        runCatching {
            ProgressManager.getInstance().runProcessWithProgressSynchronously<T, Exception>(
                {
                    // In smart mode because discovery reads the filename index, which is unavailable
                    // while the IDE is indexing (§11.6).
                    ReadAction.nonBlocking(work).inSmartMode(project).executeSynchronously()
                },
                PascalBundle.message("lazarus.import.progress"),
                true,
                project,
            )
        }.getOrNull()

    private fun notify(project: Project, message: String, type: NotificationType) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP)
            .createNotification(PascalBundle.message("lazarus.import.title"), message, type)
            .notify(project)
    }

    private companion object {
        const val NOTIFICATION_GROUP = "Object Pascal"
    }
}
