package com.activemind.intellij.pascal.run

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.pasbuild.PasBuildProgramBuilder
import com.activemind.intellij.pascal.toolchain.PascalBuildRequest
import com.activemind.intellij.pascal.toolchain.PascalCommandLineBuilder
import com.activemind.intellij.pascal.toolchain.PascalCompilerDriver
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalProgramHeader
import com.activemind.intellij.pascal.resolve.PascalUnitResolver
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiManager
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.util.PsiTreeUtil
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.CapturingProcessHandler
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessOutput
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Key
import com.intellij.platform.ide.progress.runWithModalProgressBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.job
import kotlinx.coroutines.withContext
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.coroutineContext

/** What a build produced and what the launcher needs to run it: Run and Debug both start from here. */
class PascalBuiltProgram(
    val executable: Path,
    val workingDirectory: Path,
    val programArguments: String,
)

/**
 * The build step shared by Run and Debug (CLAUDE.md §15.7; 1.37.0).
 *
 * The platform calls both `startProcess` and a runner's `doExecute` **on the EDT**, under the write-intent
 * lock. Waiting for a process from there logs an error since the 2026.1 cycle (§0-bis point 5) and freezes
 * the UI for the whole build, so the compiler is waited for inside a modal progress instead: the wait
 * itself happens on a background dispatcher, while the EDT only shows the dialog and stays responsive to
 * Cancel.
 *
 * One implementation for two executors, because two would drift: the fields the run state once dropped
 * (search paths, output directories, defines — `docs/HISTORY.md`) would otherwise have to be remembered
 * twice. The only difference between the two builds is [PascalBuildRequest.debugInfo].
 */
object PascalProgramBuild {

    /**
     * Saves, compiles when the configuration asks for it, and verifies that the executable exists.
     *
     * A failed build surfaces as an [ExecutionException] carrying the compiler's diagnostics, so a failed
     * build leaves no process running and the message reaches the user through the platform's own channel.
     */
    @Throws(ExecutionException::class)
    fun build(configuration: PascalRunConfiguration, debugInfo: Boolean): PascalBuiltProgram {
        // Who builds is the configuration's choice (ADR-0004); what follows is fpc invoked directly.
        if (configuration.buildWithPasBuild) return PasBuildProgramBuilder.build(configuration, debugInfo)

        val request = requestFor(configuration, debugInfo)

        // Save first: fpc reads from disk and would otherwise compile a stale file (§4.4).
        saveAllDocuments()

        if (configuration.buildBeforeRun) {
            compile(configuration, request)
        }

        val executable = driverOf(configuration).expectedExecutable(request)
        if (!Files.isRegularFile(executable)) {
            throw ExecutionException(PascalBundle.message("run.build.failed"))
        }
        return PascalBuiltProgram(
            executable = executable,
            workingDirectory = request.workingDirectory ?: executable.parent,
            programArguments = configuration.programArguments,
        )
    }

    /**
     * The build the project is actually configured for (CLAUDE.md §15.2).
     *
     * Every field comes from [PascalBuildRequest.fromSettings]; building the request here field by field
     * is what once left the search paths, output directories and defines behind, so that the compiler was
     * invoked with the mode and the main source alone. Those fields are not decoration: the new project
     * wizard writes the source directory and the output directories, and the Lazarus import writes the
     * unit, include and library paths plus the defines and the target.
     *
     * A relative output directory is resolved against the working directory before it is used. fpc would
     * resolve it that way anyway, against the working directory it is given; making it explicit is what
     * lets [PascalCommandLineBuilder.expectedExecutable] look in the same place the compiler wrote to.
     */
    fun requestFor(configuration: PascalRunConfiguration, debugInfo: Boolean): PascalBuildRequest {
        val settings = PascalToolchainSettings.getInstance(configuration.project)
        val mainSource = Path.of(configuration.mainSourcePath)
        val workingDirectory = workingDirectoryFor(configuration)
        return PascalBuildRequest
            .fromSettings(settings.state, mainSource, configuration.mode)
            .apply {
                this.workingDirectory = workingDirectory
                this.debugInfo = debugInfo
                outputUnitDirectory = outputUnitDirectory?.against(workingDirectory)
                outputExecutableDirectory = outputExecutableDirectory?.against(workingDirectory)
            }
    }

    /**
     * The file of a unit a compiler blamed by name: through the unit index, like a `uses` entry; the main
     * source when the name is its program's, which no unit index holds. Null rather than a guess.
     */
    private fun fileOfUnit(configuration: PascalRunConfiguration, unit: String): Path? = runCatching {
        ReadAction.computeBlocking<Path?, RuntimeException> {
            val project = configuration.project
            val found = PascalUnitResolver.findUnit(project, unit, GlobalSearchScope.allScope(project))?.virtualFile
                ?: mainProgramNamed(configuration, unit)
            found?.takeIf { it.isInLocalFileSystem }?.toNioPath()
        }
    }.getOrNull()

    private fun mainProgramNamed(configuration: PascalRunConfiguration, name: String): VirtualFile? {
        val main = LocalFileSystem.getInstance().findFileByNioFile(Path.of(configuration.mainSourcePath)) ?: return null
        val file = PsiManager.getInstance(configuration.project).findFile(main) as? PascalFile ?: return null
        val header = PsiTreeUtil.getChildOfType(file, PascalProgramHeader::class.java) ?: return null
        return main.takeIf { header.name.equals(name, ignoreCase = true) }
    }

    private fun driverOf(configuration: PascalRunConfiguration): PascalCompilerDriver =
        PascalCompilerDriver.forProject(configuration.project)

    /** The configured directory, otherwise the main source's own. */
    fun workingDirectoryFor(configuration: PascalRunConfiguration): Path {
        val configured = configuration.workingDirectory.trim()
        if (configured.isNotEmpty()) return Path.of(configured)
        return Path.of(configuration.mainSourcePath).parent ?: Path.of(".")
    }

    /** Program arguments are split, never interpreted — the same rule as the compiler's (§27.1). */
    fun splitArguments(raw: String): List<String> =
        raw.split(Regex("\\s+")).filter { it.isNotBlank() }

    private fun Path.against(base: Path): Path = if (isAbsolute) this else base.resolve(this)

    /**
     * Runs the compiler and turns a failure into an ExecutionException carrying its diagnostics.
     *
     * The modal progress is what moves the wait off the calling thread: its body runs on a background
     * dispatcher whatever the caller was, which is the whole point, since the caller here is the EDT.
     * It also buys the Cancel button §15.9 asks for.
     */
    private fun compile(configuration: PascalRunConfiguration, request: PascalBuildRequest) {
        request.outputExecutableDirectory?.let { Files.createDirectories(it) }
        request.outputUnitDirectory?.let { Files.createDirectories(it) }

        val driver = driverOf(configuration)
        val commandLine = driver.commandLineFor(request)
        val output = runUnderProgress(configuration.project, PascalBundle.message("run.build.progress"), commandLine)
        if (output.exitCode == 0) return

        val diagnostics = (output.stdoutLines.asSequence() + output.stderrLines.asSequence())
            .mapNotNull(driver::parseDiagnostic)
            .filter { it.severity.isFailure }
            .toList()

        val detail = diagnostics.joinToString("\n") { message -> driver.describe(message) { fileOfUnit(configuration, it) } }
            .ifBlank { output.stdout.ifBlank { output.stderr } }
        throw ExecutionException(PascalBundle.message("run.build.failed") + "\n" + detail)
    }

    /**
     * A build tool's process under a modal, cancellable progress: every builder waits the same way.
     *
     * @param outputLimit when given, the process is killed once it has written this many characters: for
     *   a tool whose whole answer is read and parsed (§27.1), where a build's log would simply scroll.
     */
    fun runUnderProgress(
        project: Project,
        title: String,
        commandLine: GeneralCommandLine,
        outputLimit: Int? = null,
    ): ProcessOutput = runWithModalProgressBlocking(project, title) { runCompiler(commandLine, outputLimit) }

    /** Save first: a build tool reads from disk and would otherwise compile a stale file (§4.4). */
    fun saveDocuments() = saveAllDocuments()

    /**
     * Waits for the compiler off the EDT, killing it if the user cancels.
     *
     * The guard is not paranoia: the platform's own check is disabled in headless environments, so
     * without it a regression would go unnoticed by the tests and be found only by a user's log.
     */
    private suspend fun runCompiler(commandLine: GeneralCommandLine, outputLimit: Int? = null): ProcessOutput {
        val handler = CapturingProcessHandler(commandLine)
        if (outputLimit != null) {
            val written = AtomicInteger()
            handler.addProcessListener(object : ProcessListener {
                override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                    if (written.addAndGet(event.text.length) > outputLimit) handler.destroyProcess()
                }
            })
        }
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

    private fun saveAllDocuments() {
        ApplicationManager.getApplication().invokeAndWait {
            FileDocumentManager.getInstance().saveAllDocuments()
        }
    }
}
