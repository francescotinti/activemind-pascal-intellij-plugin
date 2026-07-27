package com.activemind.intellij.pascal.run

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.toolchain.PascalBuildRequest
import com.activemind.intellij.pascal.toolchain.PascalCommandLineBuilder
import com.activemind.intellij.pascal.toolchain.PascalCompilerOutputParser
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.execution.process.KillableProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessOutput
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.platform.ide.progress.runWithModalProgressBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import kotlin.coroutines.coroutineContext

/**
 * Compiles with fpc, then runs the produced executable (CLAUDE.md §15.7).
 *
 * The platform calls `startProcess` **on the EDT**, under the write-intent lock. Waiting for a process
 * from there logs an error since the 2026.1 cycle (§0-bis point 3) and freezes the UI for the whole
 * build, so the compiler is waited for inside a modal progress instead: the wait itself happens on a
 * background dispatcher, while the EDT only shows the dialog and stays responsive to Cancel.
 *
 * Only the executable gets a process handler. The compiler's output is captured and reported as a
 * failure with its diagnostics, so a failed build leaves no process running.
 */
class PascalCommandLineState(
    private val configuration: PascalRunConfiguration,
    environment: ExecutionEnvironment,
) : CommandLineState(environment) {

    /** Widened from `protected` so the build/run sequence can be driven from a test. */
    public override fun startProcess(): ProcessHandler {
        val project = configuration.project
        val settings = PascalToolchainSettings.getInstance(project)

        val mainSource = Path.of(configuration.mainSourcePath)
        val request = buildRequest(settings, mainSource)

        // Save first: fpc reads from disk and would otherwise compile a stale file (§4.4).
        saveAllDocuments()

        if (configuration.buildBeforeRun) {
            compile(request)
        }

        val executable = PascalCommandLineBuilder.expectedExecutable(request)
        if (!Files.isRegularFile(executable)) {
            throw ExecutionException(PascalBundle.message("run.build.failed"))
        }

        val runCommandLine = GeneralCommandLine(executable.toString())
            .withParameters(splitArguments(configuration.programArguments))
            .withWorkingDirectory(request.workingDirectory ?: executable.parent)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)

        // Killable so Stop actually terminates it, and the whole tree with it, leaving no orphan (§15.9).
        return KillableProcessHandler(runCommandLine).also { it.setShouldKillProcessSoftly(false) }
    }

    /**
     * The build the project is actually configured for (CLAUDE.md §15.2).
     *
     * Every field comes from [PascalBuildRequest.fromSettings]; building the request here field by field
     * is what once left the search paths, output directories and defines behind, so that the compiler
     * was invoked with the mode and the main source alone. Those fields are not decoration: the new
     * project wizard writes the source directory and the output directories, and the Lazarus import
     * writes the unit, include and library paths plus the defines and the target — an import that
     * changes nothing about the build is not an import.
     *
     * A relative output directory is resolved against the working directory before it is used. fpc
     * would resolve it that way anyway, against the working directory it is given; making it explicit
     * is what lets [PascalCommandLineBuilder.expectedExecutable] look in the same place the compiler
     * wrote to, instead of resolving it against the IDE's own current directory and reporting a
     * successful build as a failure.
     */
    private fun buildRequest(settings: PascalToolchainSettings, mainSource: Path): PascalBuildRequest {
        val workingDirectory = workingDirectoryFor(mainSource)
        return PascalBuildRequest
            .fromSettings(settings.state, mainSource, configuration.mode)
            .apply {
                this.workingDirectory = workingDirectory
                outputUnitDirectory = outputUnitDirectory?.against(workingDirectory)
                outputExecutableDirectory = outputExecutableDirectory?.against(workingDirectory)
            }
    }

    private fun Path.against(base: Path?): Path =
        if (isAbsolute || base == null) this else base.resolve(this)

    /**
     * Runs the compiler and turns a failure into an ExecutionException carrying its diagnostics.
     *
     * The modal progress is what moves the wait off the calling thread: its body runs on a background
     * dispatcher whatever the caller was, which is the whole point, since the caller here is the EDT.
     * It also buys the Cancel button §15.9 asks for.
     */
    private fun compile(request: PascalBuildRequest) {
        request.outputExecutableDirectory?.let { Files.createDirectories(it) }
        request.outputUnitDirectory?.let { Files.createDirectories(it) }

        val commandLine = PascalCommandLineBuilder.commandLineFor(request)
        val output = runWithModalProgressBlocking(
            configuration.project,
            PascalBundle.message("run.build.progress"),
        ) {
            runCompiler(commandLine)
        }
        if (output.exitCode == 0) return

        val diagnostics = PascalCompilerOutputParser
            .parseAll(output.stdoutLines.asSequence() + output.stderrLines.asSequence())
            .filter { it.severity.isFailure }

        val detail = diagnostics.joinToString("\n") { it.rawLine }
            .ifBlank { output.stdout.ifBlank { output.stderr } }
        throw ExecutionException(PascalBundle.message("run.build.failed") + "\n" + detail)
    }

    /**
     * Waits for the compiler off the EDT, killing it if the user cancels.
     *
     * The guard is not paranoia: the platform's own check is disabled in headless environments, so
     * without it a regression would go unnoticed by the tests and be found only by a user's log.
     */
    private suspend fun runCompiler(commandLine: GeneralCommandLine): ProcessOutput {
        val handler = CapturingProcessHandler(commandLine)
        val killOnCancel = coroutineContext.job.invokeOnCompletion { cause ->
            if (cause != null) handler.destroyProcess()
        }
        return try {
            withContext(Dispatchers.IO) {
                check(!ApplicationManager.getApplication().isDispatchThread) {
                    "the compiler must not be waited for on the EDT"
                }
                handler.runProcess()
            }
        } finally {
            killOnCancel.dispose()
        }
    }

    private fun workingDirectoryFor(mainSource: Path): Path? {
        val configured = configuration.workingDirectory.trim()
        if (configured.isNotEmpty()) return Path.of(configured)
        return mainSource.parent
    }

    /** Program arguments are split, never interpreted — the same rule as the compiler's (§27.1). */
    private fun splitArguments(raw: String): List<String> =
        raw.split(Regex("\\s+")).filter { it.isNotBlank() }

    private fun saveAllDocuments() {
        ApplicationManager.getApplication().invokeAndWait {
            FileDocumentManager.getInstance().saveAllDocuments()
        }
    }

    override fun createConsole(executor: com.intellij.execution.Executor) =
        super.createConsole(executor)?.also { console ->
            console.addMessageFilter(
                PascalConsoleFilter(
                    configuration.project,
                    workingDirectoryFor(Path.of(configuration.mainSourcePath)),
                )
            )
        }
}
