package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.GdbStartup
import com.activemind.intellij.pascal.debugger.gdb.GdbStopEvent
import com.activemind.intellij.pascal.debugger.gdb.PascalInferiorTty
import com.activemind.intellij.pascal.run.PascalBuiltProgram
import com.activemind.intellij.pascal.run.PascalRunConfiguration
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.ExecutionException
import com.intellij.execution.process.KillableProcessHandler
import com.intellij.execution.process.NopProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.project.Project
import com.intellij.platform.ide.progress.runWithModalProgressBlocking
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.nio.file.Path
import java.util.concurrent.TimeUnit

/** Everything the debug process needs once GDB is up: the client, the two handlers, the program. */
class PascalDebugLaunch(
    val client: GdbClient,
    val gdbHandler: KillableProcessHandler,
    val tty: PascalInferiorTty?,
    /** What the debug console is attached to: the pty holder, or a no-op handler without a pty. */
    val consoleHandler: ProcessHandler,
    val program: PascalBuiltProgram,
    val relay: GdbListenerRelay,
)

/**
 * The client's listener before the debug process exists.
 *
 * GDB is started and configured under a modal progress, and only then does the platform create the
 * session and the [PascalDebugProcess] that wants the events. Anything GDB says in between — it dying,
 * mostly — is kept and replayed to the target when it arrives, so no event is lost in the gap.
 */
class GdbListenerRelay : GdbClient.Listener {
    private val lock = Any()
    private var target: GdbClient.Listener? = null
    private val backlog = ArrayList<(GdbClient.Listener) -> Unit>()

    fun attach(listener: GdbClient.Listener) {
        val replay: List<(GdbClient.Listener) -> Unit>
        synchronized(lock) {
            target = listener
            replay = ArrayList(backlog)
            backlog.clear()
        }
        replay.forEach { it(listener) }
    }

    private fun deliver(event: (GdbClient.Listener) -> Unit) {
        val listener = synchronized(lock) {
            target ?: run { backlog.add(event); return }
        }
        event(listener)
    }

    override fun onStopped(event: GdbStopEvent) = deliver { it.onStopped(event) }
    override fun onRunning() = deliver { it.onRunning() }
    override fun onInferiorExited(exitCode: Int?) = deliver { it.onInferiorExited(exitCode) }
    override fun onGdbExited() = deliver { it.onGdbExited() }
    override fun onInferiorOutput(text: String) = deliver { it.onInferiorOutput(text) }
    override fun onConsoleStream(text: String) = deliver { it.onConsoleStream(text) }
    override fun onLogStream(text: String) = deliver { it.onLogStream(text) }
}

/**
 * Starts GDB on a built program (1.37.0; ADR-0003).
 *
 * Called from the runner, on the EDT, so the waiting — for the pty holder, for GDB's first prompt, for
 * each startup command — happens under the same modal progress the compile uses, on the IO dispatcher.
 * A failure tears down both processes before it is reported: a half-started debugger is worse than none.
 */
object PascalDebugLauncher {

    private const val STARTUP_TIMEOUT_SECONDS = 15L

    @Throws(ExecutionException::class)
    fun launch(project: Project, gdb: Path, program: PascalBuiltProgram): PascalDebugLaunch =
        runWithModalProgressBlocking(project, PascalBundle.message("debug.progress.starting")) {
            withContext(Dispatchers.IO) {
                check(!ApplicationManager.getApplication().isDispatchThread) { "GDB must not be started on the EDT" }
                doLaunch(gdb, program)
            }
        }

    private fun doLaunch(gdb: Path, program: PascalBuiltProgram): PascalDebugLaunch {
        val tty = PascalInferiorTty.open(program.workingDirectory)
        val consoleHandler: ProcessHandler = tty?.handler ?: NopProcessHandler()
        val gdbHandler = KillableProcessHandler(GdbClient.commandLine(gdb, program.workingDirectory))
            .also { it.setShouldKillProcessSoftly(false) }
        val relay = GdbListenerRelay()
        val client = GdbClient(gdbHandler, relay)
        try {
            client.start()
            client.ready.get(STARTUP_TIMEOUT_SECONDS, TimeUnit.SECONDS)
            GdbStartup.configure(
                client,
                GdbStartup.commands(program.executable, program.workingDirectory, program.programArguments, tty?.devicePath),
                timeoutSeconds = STARTUP_TIMEOUT_SECONDS,
            )
        } catch (e: Exception) {
            tty?.close()
            client.exit()
            val reason = (e as? java.util.concurrent.ExecutionException)?.cause?.message ?: e.message ?: e.javaClass.simpleName
            throw ExecutionException(PascalBundle.message("debug.error.gdbFailed", reason))
        }
        return PascalDebugLaunch(client, gdbHandler, tty, consoleHandler, program, relay)
    }

    /**
     * Where the user's code lives, for the step policy: the project, the program's own directory, and
     * the unit and include paths the build is configured with. No read action: paths only.
     */
    fun projectRoots(project: Project, configuration: PascalRunConfiguration, program: PascalBuiltProgram): List<Path> {
        val settings = PascalToolchainSettings.getInstance(project).state
        val roots = mutableListOf<Path>()
        project.basePath?.let { roots.add(Path.of(it)) }
        runCatching { Path.of(configuration.mainSourcePath).parent }.getOrNull()?.let { roots.add(it) }
        roots.add(program.workingDirectory)
        (settings.unitPaths + settings.includePaths)
            .mapNotNull { it.trim().takeIf(String::isNotEmpty) }
            .mapNotNull { runCatching { Path.of(it) }.getOrNull() }
            .forEach { roots.add(if (it.isAbsolute) it else program.workingDirectory.resolve(it)) }
        return roots.distinct()
    }
}
