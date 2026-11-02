package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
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
    private val editorsProvider = PascalDebuggerEditorsProvider()
    private val stopping = AtomicBoolean()
    private var finishOutBudget = stepPolicy.newBudget()

    init {
        launch.relay.attach(this)
    }

    override fun getEditorsProvider(): XDebuggerEditorsProvider = editorsProvider

    override fun getBreakpointHandlers(): Array<XBreakpointHandler<*>> = arrayOf(breakpointHandler)

    override fun doGetProcessHandler(): ProcessHandler = launch.consoleHandler

    /** The platform creates a console but does not attach it to the handler (1.40.1): done here. */
    override fun createConsole(): ExecutionConsole =
        PascalDebugConsole.create(session.project, processHandler, launch.program.workingDirectory)

    /** Breakpoints are registered before this is called, and the command queue keeps that order. */
    override fun sessionInitialized() {
        if (launch.tty == null) {
            session.reportMessage(PascalBundle.message("debug.console.noPty"), MessageType.WARNING)
        }
        exec("-exec-run")
    }

    override fun startStepOver(context: XSuspendContext?) = exec("-exec-next")

    override fun startStepInto(context: XSuspendContext?) = exec("-exec-step")

    override fun startStepOut(context: XSuspendContext?) = exec("-exec-finish")

    override fun resume(context: XSuspendContext?) = exec("-exec-continue")

    override fun startPausing() {
        client.send("-exec-interrupt").whenComplete { _, error -> error?.let { report(it) } }
    }

    override fun runToPosition(position: XSourcePosition, context: XSuspendContext?) {
        session.reportMessage(PascalBundle.message("debug.runToCursor.notYet"), MessageType.WARNING)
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
                val breakpoint = reason.number?.let(breakpointHandler::breakpointFor)
                val context = suspendContext(event)
                if (breakpoint == null) {
                    session.positionReached(context)
                } else if (!session.breakpointReached(breakpoint, null, context)) {
                    resume(context)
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

    private fun suspendContext(event: GdbStopEvent): PascalSuspendContext {
        val threadId = event.threadId ?: "1"
        val frame = event.frame ?: GdbFrame(0, null, null, null, null, null)
        return PascalSuspendContext(PascalExecutionStack(this, threadId, PascalStackFrame(this, threadId, frame)))
    }

    companion object {
        private val LOG = Logger.getInstance(PascalDebugProcess::class.java)
    }
}
