package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.directives.PascalDefineState
import com.activemind.intellij.pascal.directives.PascalPredefinedSymbols
import com.activemind.intellij.pascal.toolchain.PascalLibrarySources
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
 * Import — or reload — a PasBuild project (ADR-0004).
 *
 * An action, never automatic: §27.4 forbids acting on a project's contents because it was opened, and
 * everything that will change is shown before it changes. `project.xml` is only ever read.
 */
class PasBuildImportAction : AnAction() {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(event: AnActionEvent) {
        event.presentation.isEnabled = event.project != null
    }

    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val service = PasBuildProjectService.getInstance(project)

        // The index query and the reads belong under a cancellable progress, off the EDT (§4.4).
        val candidates = underProgress(project) {
            service.findRootFiles().mapNotNull { file -> service.reactor(file)?.let { PasBuildCandidate(file, it) } }
        } ?: return

        if (candidates.isEmpty()) {
            notify(project, PascalBundle.message("pasbuild.import.none"))
            return
        }

        val settings = PasBuildSettings.getInstance(project)
        // The file imported last time comes first, so a reload is one click on Import.
        val ordered = candidates.sortedByDescending { it.reactor.root.projectFile.toString() == settings.state.projectFilePath }
        val dialog = PasBuildImportDialog(project, ordered, settings.state.activeProfiles) { candidate, profiles ->
            planFor(project, candidate.reactor, profiles)
        }
        if (!dialog.showAndGet()) return

        val plan = dialog.plan()
        val fingerprint = underProgress(project) { service.fingerprintOf(dialog.candidate.file) }
        PasBuildImporter.apply(project, plan, fingerprint)
        notify(project, PascalBundle.message("pasbuild.import.done", plan.sourceRoots.size))
    }

    private fun <T> underProgress(project: Project, work: () -> T): T? =
        runCatching {
            ProgressManager.getInstance().runProcessWithProgressSynchronously<T, Exception>(
                { ReadAction.nonBlocking(work).inSmartMode(project).executeSynchronously() },
                PascalBundle.message("pasbuild.import.progress"),
                true,
                project,
            )
        }.getOrNull()

    private fun notify(project: Project, message: String) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP)
            .createNotification(PascalBundle.message("pasbuild.import.title"), message, NotificationType.INFORMATION)
            .notify(project)
    }

    companion object {
        const val ID = "Pascal.ImportPasBuildProject"
        private const val NOTIFICATION_GROUP = "Object Pascal"

        /** The plan for the project's configured target: its symbols decide the conditional paths. */
        fun planFor(project: Project, reactor: PasBuildReactor, profiles: List<String>): PasBuildImportPlan {
            val toolchain = PascalToolchainSettings.getInstance(project)
            val os = toolchain.state.targetOs.trim().lowercase().ifEmpty { PascalLibrarySources.hostOs() }
            val cpu = toolchain.state.targetCpu.trim().lowercase().ifEmpty { PascalLibrarySources.hostCpu() }
            val target = PascalPredefinedSymbols.forTarget(os, cpu, toolchain.mode, strict = true)
            return PasBuildImport.plan(
                reactor = reactor,
                activeProfiles = profiles,
                isDefined = { symbol -> target.stateOf(symbol) == PascalDefineState.DEFINED },
                windows = os.startsWith("win"),
            )
        }
    }
}
