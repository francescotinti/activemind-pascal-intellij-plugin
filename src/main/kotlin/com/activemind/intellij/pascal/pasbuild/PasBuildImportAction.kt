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
import com.intellij.ui.EditorNotifications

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
        start(event.project ?: return)
    }

    /** The import, from the menu or from the banner on a `project.xml`: one path, on the EDT. */
    private fun import(project: Project) {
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
        val pasbuild = PasBuildExecutable.resolve(settings.state.pasbuildExecutablePath)
        val dialog = PasBuildImportDialog(project, ordered, settings.state.activeProfiles, pasbuild != null) { candidate, profiles ->
            planFor(project, candidate.reactor, profiles)
        }
        if (!dialog.showAndGet()) return

        val shown = dialog.plan()
        val profiles = dialog.profiles()
        // The one process of an import, and only because the dialog said it would run (§27.4).
        val outcome = if (dialog.askPasBuild && pasbuild != null) {
            // On behalf of the compiler the import is about to set, not the one set before it.
            val toolchain = PascalToolchainSettings.getInstance(project)
            val compiler = PasBuildCompilerChoice.executableFor(toolchain.state, shown.compiler ?: toolchain.compilerKind)
            runCatching { PasBuildResolve.run(project, pasbuild, shown.projectFile, profiles, compiler) }
                .getOrElse { PasBuildResolveOutcome.Failed(it.message ?: it.javaClass.simpleName) }
        } else {
            null
        }
        val plan = when (outcome) {
            is PasBuildResolveOutcome.Resolved -> underProgress(project) {
                planFor(project, dialog.candidate.reactor, profiles, outcome.resolved)
            } ?: shown
            else -> shown
        }
        val failure = (outcome as? PasBuildResolveOutcome.Failed)?.reason

        val fingerprint = underProgress(project) { service.fingerprintOf(dialog.candidate.file) }
        PasBuildImporter.apply(project, plan, fingerprint)
        notify(
            project,
            PasBuildImportSummary.outcome(shown, plan, failure),
            if (failure == null) NotificationType.INFORMATION else NotificationType.WARNING,
        )
        // The banner on project.xml asked for exactly this.
        EditorNotifications.getInstance(project).updateAllNotifications()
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

    private fun notify(project: Project, message: String, type: NotificationType = NotificationType.INFORMATION) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup(NOTIFICATION_GROUP)
            .createNotification(PascalBundle.message("pasbuild.import.title"), message, type)
            .notify(project)
    }

    companion object {
        const val ID = "Pascal.ImportPasBuildProject"
        private const val NOTIFICATION_GROUP = "Object Pascal"

        fun start(project: Project) = PasBuildImportAction().import(project)

        /** The plan for the project's configured target: its symbols decide the conditional paths. */
        fun planFor(
            project: Project,
            reactor: PasBuildReactor,
            profiles: List<String>,
            resolved: PasBuildResolved? = null,
        ): PasBuildImportPlan {
            val toolchain = PascalToolchainSettings.getInstance(project)
            val os = toolchain.state.targetOs.trim().lowercase().ifEmpty { PascalLibrarySources.hostOs() }
            val cpu = toolchain.state.targetCpu.trim().lowercase().ifEmpty { PascalLibrarySources.hostCpu() }
            val target = toolchain.driver.conditionalConfiguration(os, cpu, toolchain.mode, strict = true)
            return PasBuildImport.plan(
                reactor = reactor,
                activeProfiles = profiles,
                isDefined = { symbol -> target.stateOf(symbol) == PascalDefineState.DEFINED },
                windows = os.startsWith("win"),
                resolved = resolved,
            )
        }
    }
}
