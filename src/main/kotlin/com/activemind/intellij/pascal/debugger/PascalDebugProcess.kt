package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.GdbEvaluation
import com.activemind.intellij.pascal.debugger.gdb.GdbExceptions
import com.activemind.intellij.pascal.debugger.gdb.PascalDebugConditions
import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues
import com.activemind.intellij.pascal.debugger.gdb.GdbFrame
import com.activemind.intellij.pascal.debugger.gdb.GdbStopEvent
import com.activemind.intellij.pascal.debugger.gdb.GdbStopReason
import com.activemind.intellij.pascal.debugger.gdb.PascalStepPolicy
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.execution.ui.ExecutionConsole
import com.intellij.openapi.diagnostic.Logger
import com.intellij.openapi.ui.MessageType
import com.intellij.xdebugger.XDebugProcess
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.breakpoints.XBreakpointHandler
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider
import com.intellij.xdebugger.frame.XSuspendContext
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * The XDebugger side of a GDB session (1.37.0; ADR-0003).
 *
 * Every user action becomes one MI command; every `*stopped` becomes a suspend context handed to the
 * session, except the ones the step policy answers with `-exec-finish` first — a step that landed in the
 * RTL is not shown, it is stepped out of (owner's decision: step into only the project's code).
 *
 * The listener callbacks arrive on the GDB thread; the `XDebugSession` methods called from them are
 * thread-safe by the platform's contract. Nothing here waits for GDB on the EDT: `stop()` asks and returns.
 */
class PascalDebugProcess(
    session: XDebugSession,
    private val launch: PascalDebugLaunch,
    private val stepPolicy: PascalStepPolicy,
) : XDebugProcess(session), GdbClient.Listener {

    val client: GdbClient get() = launch.client

    private val breakpointHandler = PascalBreakpointHandler(this)
    private val exceptionHandler = PascalExceptionBreakpointHandler(this)
    private val editorsProvider = PascalDebuggerEditorsProvider()
    private val stopping = AtomicBoolean()
    private var finishOutBudget = stepPolicy.newBudget()

    init {
        launch.relay.attach(this)
    }

    override fun getEditorsProvider(): XDebuggerEditorsProvider = editorsProvider

    override fun getBreakpointHandlers(): Array<XBreakpointHandler<*>> = arrayOf(breakpointHandler, exceptionHandler)

    override fun doGetProcessHandler(): ProcessHandler = launch.consoleHandler

    /** The platform creates a console but does not attach it to the handler (1.40.1): done here. */
    override fun createConsole(): ExecutionConsole =
        PascalDebugConsole.create(session.project, processHandler, launch.program.workingDirectory)

    /**
     * The platform registers the breakpoints before this is called; since 1.41.0 a registration rewrites its
     * condition under a read action first, so the run waits for the registrations in flight (ten seconds at
     * most) and only then `-exec-run` — the queue keeps everything after it in order.
     */
    override fun sessionInitialized() {
        if (launch.tty == null) {
            session.reportMessage(PascalBundle.message("debug.console.noPty"), MessageType.WARNING)
        }
        CompletableFuture.allOf(breakpointHandler.whenRegistered(), exceptionHandler.whenRegistered())
            .orTimeout(10, TimeUnit.SECONDS)
            .whenComplete { _, _ -> exec("-exec-run") }
    }

    override fun startStepOver(context: XSuspendContext?) = exec("-exec-next")

    override fun startStepInto(context: XSuspendContext?) = exec("-exec-step")

    override fun startStepOut(context: XSuspendContext?) = exec("-exec-finish")

    override fun resume(context: XSuspendContext?) = exec("-exec-continue")

    override fun startPausing() {
        client.send("-exec-interrupt").whenComplete { _, error -> error?.let { report(it) } }
    }

    /** A temporary breakpoint and a continue (1.41.0): `-exec-until` would also stop when the frame returns. */
    override fun runToPosition(position: XSourcePosition, context: XSuspendContext?) {
        val location = "${position.file.path}:${position.line + 1}"
        client.send("-break-insert -t -f " + GdbClient.quote(location)).whenComplete { _, error ->
            if (error != null) report(error) else exec("-exec-continue")
        }
    }

    /**
     * Called by the platform on the EDT; must not wait. `-gdb-exit` makes GDB kill the program (`confirm`
     * is off); the client destroys GDB itself if it lingers, and the pty holder goes with it.
     */
    override fun stop() {
        if (!stopping.compareAndSet(false, true)) return
        client.exit().whenComplete { _, _ ->
            launch.tty?.close()
            if (!launch.consoleHandler.isProcessTerminated) launch.consoleHandler.destroyProcess()
        }
    }

    private fun exec(command: String) {
        finishOutBudget = stepPolicy.newBudget()
        client.send(command).whenComplete { _, error -> error?.let { report(it) } }
    }

    private fun report(error: Throwable) {
        val message = error.message ?: error.javaClass.simpleName
        session.reportError(message)
    }

    // ---- GdbClient.Listener, on the GDB thread ----

    override fun onStopped(event: GdbStopEvent) {
        when (val reason = event.reason) {
            is GdbStopReason.Exited -> {
                launch.consoleHandler.notifyTextAvailable(
                    "\n" + PascalBundle.message("debug.program.exited", reason.exitCode?.toString() ?: "?") + "\n",
                    ProcessOutputTypes.SYSTEM,
                )
                session.stop()
            }

            is GdbStopReason.BreakpointHit -> {
                val raised = reason.number?.let(exceptionHandler::breakpointFor)
                if (raised != null) {
                    onExceptionRaised(raised, event)
                    return
                }
                val hit = reason.number?.let(breakpointHandler::registrationFor)
                val context = suspendContext(event)
                if (hit == null) {
                    session.positionReached(context) // Run to Cursor's temporary breakpoint, or one GDB forgot
                } else {
                    val (breakpoint, registration) = hit
                    val threadId = event.threadId ?: "1"
                    conditionHolds(breakpoint, registration, threadId).thenCompose { holds ->
                        if (!holds) {
                            resume(context)
                            CompletableFuture.completedFuture(null)
                        } else {
                            logValue(registration, threadId).thenAccept { logged ->
                                if (!session.breakpointReached(breakpoint, logged, context)) resume(context)
                            }
                        }
                    }.whenComplete { _, error -> error?.let { report(it) } }
                }
            }

            is GdbStopReason.SignalReceived -> {
                if (reason.name != "SIGINT") {
                    session.reportMessage(
                        PascalBundle.message("debug.program.signal", reason.name ?: "?", reason.meaning ?: ""),
                        MessageType.ERROR,
                    )
                }
                session.positionReached(suspendContext(event))
            }

            else -> {
                if (reason.isStepStop && stepPolicy.shouldFinishOut(event.frame) && finishOutBudget-- > 0) {
                    client.send("-exec-finish").whenComplete { _, error -> error?.let { report(it) } }
                } else {
                    session.positionReached(suspendContext(event))
                }
            }
        }
    }

    override fun onRunning() = Unit

    override fun onInferiorExited(exitCode: Int?) = Unit

    override fun onGdbExited() {
        if (stopping.get()) return
        session.reportError(PascalBundle.message("debug.error.gdbDied"))
        session.stop()
    }

    override fun onInferiorOutput(text: String) {
        launch.consoleHandler.notifyTextAvailable(text + "\n", ProcessOutputTypes.STDOUT)
    }

    override fun onConsoleStream(text: String) {
        if (LOG.isDebugEnabled) LOG.debug("gdb: ${text.trimEnd()}")
    }

    override fun onLogStream(text: String) {
        if (LOG.isDebugEnabled) LOG.debug("gdb log: $text")
    }

    /**
     * A condition GDB could not take (a string comparison) is decided here on every hit (1.41.0). One that
     * cannot be evaluated is reported once per breakpoint and then stops anyway: a stop too many beats one
     * missed while the user is looking for the bug.
     */
    private fun conditionHolds(
        breakpoint: com.intellij.xdebugger.breakpoints.XLineBreakpoint<*>,
        registration: PascalBreakpointHandler.Registration,
        threadId: String,
    ): CompletableFuture<Boolean> {
        val condition = registration.pluginCondition ?: return CompletableFuture.completedFuture(true)
        return GdbEvaluation.substitute(client, threadId, 0, condition, registration.conditionExternals)
            .handle { substituted, error -> substituted to error }
            .thenCompose { (substituted, error) ->
                if (error != null) {
                    CompletableFuture.completedFuture(PascalDebugConditions.Verdict(false, error.cause?.message ?: error.message))
                } else {
                    PascalDebugConditions.evaluate(substituted) { expression -> evaluateInTopFrame(threadId, expression) }
                }
            }
            .thenApply { verdict ->
                if (verdict.error != null) {
                    if (!registration.conditionErrorReported) {
                        registration.conditionErrorReported = true
                        session.reportMessage(
                            PascalBundle.message("debug.breakpoint.conditionError", breakpoint.line + 1, verdict.error),
                            MessageType.WARNING,
                        )
                    }
                    true
                } else {
                    verdict.holds
                }
            }
    }

    /** "Evaluate and log": the value the platform prints with the breakpoint's message, or the error text. */
    private fun logValue(registration: PascalBreakpointHandler.Registration, threadId: String): CompletableFuture<String?> {
        val expression = registration.logExpression ?: return CompletableFuture.completedFuture(null)
        return GdbEvaluation.evaluate(client, threadId, 0, expression, registration.logExternals).handle { value, error ->
            if (error != null) error.cause?.message ?: error.message
            else PascalGdbValues.cleanString(value) ?: value
        }
    }

    /**
     * The program stopped in `fpc_raiseexception` (1.42.0): the exception is described, and the stop is shown
     * at the first frame that is the user's — the RTL frames above it (the raise routine, and the RTL routine
     * that raised, for an `EConvertError` from `StrToInt`) are not listed: they have no source here and the
     * raise site is what the user wants to see. The description goes to the console with the stop and to a
     * balloon; the exception object heads the Variables view of that frame.
     */
    private fun onExceptionRaised(breakpoint: com.intellij.xdebugger.breakpoints.XBreakpoint<*>, event: GdbStopEvent) {
        val threadId = event.threadId ?: "1"
        val frames = client.send("-stack-list-frames --thread $threadId")
            .thenApply { result -> result.results.list("stack")?.tuples().orEmpty().map(GdbFrame::from) }
            .handle { list, _ -> list.orEmpty().ifEmpty { listOfNotNull(event.frame) } }
        GdbExceptions.describe(client, threadId).thenCombine(frames) { raised, stack -> raised to stack }
            .thenAccept { (raised, stack) ->
                val shown = stack.indexOfFirst { !stepPolicy.shouldFinishOut(it) }.takeIf { it >= 0 }
                    ?: (if (stack.size > 1) 1 else 0)
                val frame = stack.getOrNull(shown) ?: event.frame ?: GdbFrame(0, null, null, null, null, null)
                val top = PascalStackFrame(this, threadId, frame, raised)
                val context = PascalSuspendContext(PascalExecutionStack(this, threadId, top, hiddenTopFrames = shown))
                val what = listOfNotNull(
                    raised.className ?: PascalBundle.message("debug.exception.unknownClass"),
                    raised.message?.takeIf { it.isNotEmpty() },
                ).joinToString(": ")
                val where = frame.file?.let { file -> frame.line?.let { "$file:$it" } ?: file } ?: PascalBundle.message("debug.frame.noSource")
                val text = PascalBundle.message("debug.exception.raised", what, where)
                launch.consoleHandler.notifyTextAvailable("\n$text\n", ProcessOutputTypes.SYSTEM)
                if (session.breakpointReached(breakpoint, what, context)) {
                    session.reportMessage(text, MessageType.WARNING)
                } else {
                    resume(context)
                }
            }
            .whenComplete { _, error -> error?.let { report(it) } }
    }

    private fun evaluateInTopFrame(threadId: String, expression: String): CompletableFuture<String> =
        client.send("-data-evaluate-expression --thread $threadId --frame 0 ${GdbClient.quote(expression)}")
            .thenApply { it.results.string("value") ?: "" }

    private fun suspendContext(event: GdbStopEvent): PascalSuspendContext {
        val threadId = event.threadId ?: "1"
        val frame = event.frame ?: GdbFrame(0, null, null, null, null, null)
        return PascalSuspendContext(PascalExecutionStack(this, threadId, PascalStackFrame(this, threadId, frame)))
    }

    companion object {
        private val LOG = Logger.getInstance(PascalDebugProcess::class.java)
    }
}
