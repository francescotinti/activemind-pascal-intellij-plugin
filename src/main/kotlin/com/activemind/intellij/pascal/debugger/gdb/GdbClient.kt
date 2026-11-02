package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.debugger.mi.MiParser
import com.activemind.intellij.pascal.debugger.mi.MiRecord
import com.activemind.intellij.pascal.debugger.mi.MiResultClass
import com.activemind.intellij.pascal.debugger.mi.MiStreamKind
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.openapi.util.Key
import java.io.IOException
import java.nio.file.Path
import java.util.ArrayDeque
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger

/**
 * A GDB/MI client over a process handler (1.37.0; ADR-0003).
 *
 * The protocol is strictly sequential — one command, one `^` answer, then the `(gdb)` prompt — with
 * asynchronous `*stopped`/`*running` records in between. So the client owns one thread ("Pascal GDB")
 * that holds every piece of state: the queue of commands not yet written, the one command in flight,
 * the line buffers, the [state]. Callers on any thread get a [CompletableFuture] per command and the
 * [Listener] callbacks, which are delivered on the GDB thread; the XDebugger API is thread-safe for that.
 *
 * Nothing is held back while the inferior runs: GDB answers `^error,msg="Selected thread is running."`
 * to what it cannot do, and `-exec-interrupt`, `-break-*` and `-gdb-exit` work in `mi-async` mode. The
 * caller reports the error; the UI offers the stepping actions only while paused anyway.
 *
 * The handler is a parameter, not a construction: production passes a `KillableProcessHandler` on the
 * real gdb, the unit tests a `FakeGdb` that replays recorded transcripts.
 */
class GdbClient(
    private val handler: ProcessHandler,
    private val listener: Listener,
    private val executor: ExecutorService = Executors.newSingleThreadExecutor { runnable ->
        Thread(runnable, THREAD_NAME).apply { isDaemon = true }
    },
) {
    interface Listener {
        fun onStopped(event: GdbStopEvent)
        fun onRunning()

        /** `=thread-group-exited`; informational — the `*stopped,reason="exited…"` record drives the session. */
        fun onInferiorExited(exitCode: Int?)
        fun onGdbExited()

        /** A line that is not MI: the program's own output when it shares GDB's stdout (no pty). */
        fun onInferiorOutput(text: String)

        /** `~` console stream: GDB's own prose ("Breakpoint 1, …"). */
        fun onConsoleStream(text: String)

        /** `&` log stream and stderr: warnings worth a log line, never the user's console. */
        fun onLogStream(text: String)
    }

    enum class State { STARTING, STOPPED, RUNNING, EXITED }

    @Volatile
    var state: State = State.STARTING
        private set

    val isRunning: Boolean get() = state == State.RUNNING

    /** Completed on the first `(gdb)` prompt; failed if gdb dies before printing one. */
    val ready: CompletableFuture<Void> = CompletableFuture()

    private val tokens = AtomicInteger()
    private val queue = ArrayDeque<Pending>()
    private var inFlight: Pending? = null
    private val stdoutBuffer = StringBuilder()
    private val exitRequested = AtomicBoolean()
    private val terminated = AtomicBoolean()

    /** The outcome of one command of a batch: the record, or GDB's error message. */
    data class Outcome(val result: MiRecord.Result?, val error: String?)

    /**
     * One queue entry: a batch of commands written one after the other with nothing of anyone else in
     * between — what a `-gdb-set language c` … `-gdb-set language auto` bracket needs. A plain [send] is a
     * batch of one.
     */
    private class Pending(val commands: List<String>, val future: CompletableFuture<List<Outcome>>) {
        var index = 0
        var token = 0
        val outcomes = ArrayList<Outcome>(commands.size)
    }

    /** Attaches to the handler and starts it. Call once. */
    fun start() {
        handler.addProcessListener(object : ProcessListener {
            override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                val text = event.text
                executor.execute { consume(text, outputType) }
            }

            override fun processTerminated(event: ProcessEvent) {
                executor.execute { onTerminated() }
            }
        })
        handler.startNotify()
    }

    /**
     * Writes `token-command` when its turn comes. Completes with the `^done`/`^running`/`^connected`/`^exit`
     * record, or exceptionally with a [GdbException] carrying GDB's message on `^error`.
     */
    fun send(command: String): CompletableFuture<MiRecord.Result> =
        sendBatch(listOf(command)).thenApply { outcomes ->
            val outcome = outcomes.single()
            outcome.result ?: throw GdbException(outcome.error ?: "gdb error")
        }

    /**
     * Writes [commands] consecutively, with no other command interleaved, and answers every outcome —
     * an error does not stop the batch, so a `language auto` at the end is always sent (1.41.1).
     */
    fun sendBatch(commands: List<String>): CompletableFuture<List<Outcome>> {
        val future = CompletableFuture<List<Outcome>>()
        if (commands.isEmpty()) {
            future.complete(emptyList())
            return future
        }
        val pending = Pending(commands, future)
        executor.execute {
            if (terminated.get()) {
                future.completeExceptionally(GdbException("gdb exited"))
            } else {
                queue.add(pending)
                pump()
            }
        }
        return future
    }

    /**
     * `-gdb-exit`, which also kills the inferior when `confirm` is off; if gdb has not gone within three
     * seconds, the handler destroys it — and with a `KillableProcessHandler` the whole tree, so no program
     * is left behind (SPEC §19.6: no orphan process). Idempotent.
     */
    fun exit(): CompletableFuture<Void> {
        val done = CompletableFuture<Void>()
        if (!exitRequested.compareAndSet(false, true)) {
            done.complete(null)
            return done
        }
        executor.execute {
            if (!terminated.get()) {
                runCatching { write("-gdb-exit") }
            }
        }
        Thread({
            try {
                if (!terminated.get() && !handler.waitFor(EXIT_GRACE_MILLIS)) {
                    handler.destroyProcess()
                    handler.waitFor(EXIT_GRACE_MILLIS)
                }
            } finally {
                executor.execute { onTerminated() }
                executor.shutdown()
                done.complete(null)
            }
        }, "$THREAD_NAME exit").apply { isDaemon = true }.start()
        return done
    }

    // ---- GDB thread only below this line ----

    private fun pump() {
        if (inFlight != null) return
        val next = queue.poll() ?: return
        inFlight = next
        writeCurrent(next)
    }

    /** Writes the batch's current command; a write failure ends the batch with that error. */
    private fun writeCurrent(pending: Pending) {
        pending.token = tokens.incrementAndGet()
        try {
            write("${pending.token}${pending.commands[pending.index]}")
        } catch (e: IOException) {
            inFlight = null
            pending.future.completeExceptionally(GdbException("cannot write to gdb: ${e.message}"))
            pump()
        }
    }

    private fun write(line: String) {
        val input = handler.processInput ?: throw IOException("gdb has no input")
        input.write((line + "\n").toByteArray(Charsets.UTF_8))
        input.flush()
    }

    private fun consume(text: String, outputType: Key<*>) {
        when {
            outputType === ProcessOutputTypes.STDOUT -> {
                stdoutBuffer.append(text)
                var newline = stdoutBuffer.indexOf("\n")
                while (newline >= 0) {
                    val line = stdoutBuffer.substring(0, newline)
                    stdoutBuffer.delete(0, newline + 1)
                    dispatch(MiParser.parseLine(line))
                    newline = stdoutBuffer.indexOf("\n")
                }
            }
            outputType === ProcessOutputTypes.STDERR -> listener.onLogStream(text.trimEnd())
            // SYSTEM: the handler's own "process started/finished" lines — not GDB's.
        }
    }

    private fun dispatch(record: MiRecord) {
        when (record) {
            is MiRecord.Result -> onResult(record)
            is MiRecord.ExecAsync -> onExecAsync(record)
            is MiRecord.NotifyAsync -> onNotifyAsync(record)
            is MiRecord.StatusAsync -> Unit
            is MiRecord.Stream -> when (record.kind) {
                MiStreamKind.CONSOLE -> listener.onConsoleStream(record.text)
                MiStreamKind.TARGET -> listener.onInferiorOutput(record.text.trimEnd('\n'))
                MiStreamKind.LOG -> listener.onLogStream(record.text.trimEnd())
            }
            MiRecord.Prompt -> {
                if (state == State.STARTING) {
                    state = State.STOPPED
                    ready.complete(null)
                }
            }
            is MiRecord.Unparsed -> if (record.line.isNotEmpty()) listener.onInferiorOutput(record.line)
        }
    }

    private fun onResult(record: MiRecord.Result) {
        val current = inFlight ?: return
        if (record.token != null && record.token != current.token) return
        current.outcomes.add(
            if (record.resultClass == MiResultClass.ERROR) Outcome(null, record.errorMessage ?: "gdb error")
            else Outcome(record, null),
        )
        current.index++
        if (current.index < current.commands.size) {
            writeCurrent(current)
            return
        }
        inFlight = null
        current.future.complete(current.outcomes)
        pump()
    }

    private fun onExecAsync(record: MiRecord.ExecAsync) {
        when (record.asyncClass) {
            "running" -> {
                state = State.RUNNING
                listener.onRunning()
            }
            "stopped" -> {
                val event = GdbStopEvent.from(record)
                state = if (event.reason is GdbStopReason.Exited) State.EXITED else State.STOPPED
                listener.onStopped(event)
            }
        }
    }

    private fun onNotifyAsync(record: MiRecord.NotifyAsync) {
        if (record.asyncClass == "thread-group-exited") {
            listener.onInferiorExited(record.results.int("exit-code", radix = 8))
        }
    }

    private fun onTerminated() {
        if (!terminated.compareAndSet(false, true)) return
        state = State.EXITED
        val reason = GdbException("gdb exited")
        inFlight?.future?.completeExceptionally(reason)
        inFlight = null
        while (true) {
            val pending = queue.poll() ?: break
            pending.future.completeExceptionally(reason)
        }
        ready.completeExceptionally(reason)
        listener.onGdbExited()
    }

    companion object {
        const val THREAD_NAME = "Pascal GDB"
        private const val EXIT_GRACE_MILLIS = 3_000L

        /** `gdb --interpreter=mi -nx -q`: current MI, no `.gdbinit` (it could change the protocol), no banner. */
        fun commandLine(gdb: Path, workingDirectory: Path): GeneralCommandLine =
            GeneralCommandLine(gdb.toString(), "--interpreter=mi", "-nx", "-q")
                .withWorkingDirectory(workingDirectory)
                .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)

        /** A c-string argument for MI: paths with spaces, quotes or backslashes stay one argument. */
        fun quote(argument: String): String =
            "\"" + argument.replace("\\", "\\\\").replace("\"", "\\\"") + "\""
    }
}
