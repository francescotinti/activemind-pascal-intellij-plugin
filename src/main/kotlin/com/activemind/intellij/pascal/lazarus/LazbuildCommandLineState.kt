package com.activemind.intellij.pascal.lazarus

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.run.PascalConsoleFilter
import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.process.KillableProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import java.nio.file.Path

/**
 * Runs `lazbuild` and shows its output (CLAUDE.md §16.5, §15.9).
 *
 * Unlike the fpc configuration there is no second process: lazbuild *is* the process, so it gets the
 * process handler directly and Stop kills it — including its children, which matters because lazbuild
 * spawns fpc.
 *
 * lazbuild reports compiler diagnostics in fpc's own format, so the existing console filter makes them
 * clickable with no extra work.
 */
class LazbuildCommandLineState(
    private val configuration: LazbuildRunConfiguration,
    environment: ExecutionEnvironment,
) : CommandLineState(environment) {

    init {
        // lazbuild runs fpc with the project's directory as its base, so that is what a relative path in
        // a diagnostic is relative to.
        val base = runCatching { Path.of(configuration.projectFilePath).parent }.getOrNull()
        addConsoleFilters(PascalConsoleFilter(configuration.project, base))
    }

    override fun startProcess(): ProcessHandler {
        val lazbuild = configuration.resolveLazbuild()
            ?: throw ExecutionException(PascalBundle.message("lazbuild.error.noLazbuild"))
        val projectFile = Path.of(configuration.projectFilePath)

        // lazbuild reads from disk, so unsaved editors would otherwise be built stale (§4.4).
        saveAllDocuments()

        val request = LazbuildRequest(
            lazbuild = lazbuild,
            projectFile = projectFile,
            buildMode = configuration.buildMode,
            buildAll = configuration.buildAll,
            targetOs = configuration.targetOs,
            targetCpu = configuration.targetCpu,
            widgetSet = configuration.widgetSet,
            extraArguments = configuration.extraArguments,
            workingDirectory = projectFile.parent,
        )

        val handler = KillableProcessHandler(LazbuildCommandLineBuilder.commandLineFor(request))
        handler.setShouldKillProcessSoftly(false)
        ProcessTerminatedListener.attach(handler, configuration.project)
        return handler
    }

    private fun saveAllDocuments() {
        ApplicationManager.getApplication().invokeAndWait {
            FileDocumentManager.getInstance().saveAllDocuments()
        }
    }
}
