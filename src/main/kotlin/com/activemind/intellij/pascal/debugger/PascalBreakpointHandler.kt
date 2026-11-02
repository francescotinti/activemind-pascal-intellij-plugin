package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbBreakpoint
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.GdbEvaluation
import com.activemind.intellij.pascal.debugger.gdb.PascalDebugConditions
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.xdebugger.XDebuggerManager
import com.intellij.xdebugger.breakpoints.XBreakpointHandler
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import com.intellij.xdebugger.breakpoints.XLineBreakpointType
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Pascal line breakpoints ↔ GDB breakpoint numbers (1.37.0; conditions, log and temporary breakpoints 1.41.0).
 *
 * The platform registers every enabled breakpoint before the program starts and again whenever one is
 * added, re-enabled or edited, and unregisters on removal, disabling or editing; both work while the
 * program runs, because `-break-insert` and `-break-delete` are accepted in `mi-async` mode. GDB answers
 * with the line it really placed the breakpoint on; when that differs from the requested line the marker is
 * moved there (1.40.0). A `pending` answer means GDB found no code for that file and line: one retry by
 * basename covers a DWARF path spelled differently from the editor's, then it is invalid.
 *
 * A condition is rewritten through the PSI like an Evaluate expression and then goes to GDB
 * (`-break-condition`) when it has no string literal; otherwise — GDB cannot compare an fpc string — it is
 * kept here and decided by [PascalDebugConditions] on every hit (`PascalDebugProcess`). The rewrite is a
 * read action on a pooled thread, so a registration is asynchronous: [whenRegistered] is what
 * `sessionInitialized` waits for before `-exec-run`, so no breakpoint is missed at start.
 */
class PascalBreakpointHandler(
    private val process: PascalDebugProcess,
) : XBreakpointHandler<XLineBreakpoint<XBreakpointProperties<*>>>(PascalLineBreakpointType::class.java) {

    /** What GDB and the plugin hold for one breakpoint. */
    class Registration(
        val number: Int,
        /** A condition GDB could not take: decided here on each hit, after [conditionExternals] are evaluated. */
        val pluginCondition: String?,
        val conditionExternals: List<GdbEvaluation.External>,
        /** "Evaluate and log": the rewritten expression, evaluated on each hit and passed to the platform. */
        val logExpression: String?,
        val logExternals: List<GdbEvaluation.External>,
    ) {
        @Volatile
        var conditionErrorReported: Boolean = false
    }

    private class Prepared(
        val gdbCondition: String?,
        val pluginCondition: String?,
        val conditionExternals: List<GdbEvaluation.External>,
        val logExpression: String?,
        val logExternals: List<GdbEvaluation.External>,
    )

    private val registrations = ConcurrentHashMap<XLineBreakpoint<*>, Registration>()
    private val byNumber = ConcurrentHashMap<Int, Pair<XLineBreakpoint<XBreakpointProperties<*>>, Registration>>()
    private val inFlight = CopyOnWriteArrayList<CompletableFuture<Void>>()

    fun registrationFor(number: Int): Pair<XLineBreakpoint<XBreakpointProperties<*>>, Registration>? = byNumber[number]

    /** Completes when every registration started so far has reached GDB (or failed). */
    fun whenRegistered(): CompletableFuture<Void> = CompletableFuture.allOf(*inFlight.toTypedArray())

    override fun registerBreakpoint(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>) {
        val done = CompletableFuture<Void>()
        inFlight.add(done)
        done.whenComplete { _, _ -> inFlight.remove(done) }
        ApplicationManager.getApplication().executeOnPooledThread {
            val prepared = try {
                ReadAction.computeBlocking<Prepared?, RuntimeException> { prepare(breakpoint) }
            } catch (e: Exception) {
                process.session.setBreakpointInvalid(breakpoint, e.message ?: e.javaClass.simpleName)
                null
            }
            if (prepared == null) {
                done.complete(null)
                return@executeOnPooledThread
            }
            val path = VfsUtilCore.urlToPath(breakpoint.fileUrl)
            insert(breakpoint, prepared, "$path:${breakpoint.line + 1}", retryWithBasename = true)
                .whenComplete { _, _ -> done.complete(null) }
        }
    }

    override fun unregisterBreakpoint(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>, temporary: Boolean) {
        val registration = registrations.remove(breakpoint) ?: return
        byNumber.remove(registration.number)
        // A temporary breakpoint GDB has already deleted answers ^error here: nothing to do about it.
        process.client.send("-break-delete ${registration.number}")
    }

    /** The condition and log expression as GDB will see them; null when a refusal made the breakpoint invalid. */
    private fun prepare(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>): Prepared? {
        val project = process.session.project
        val anchor = PascalFrameContexts.anchorFor(project, breakpoint.sourcePosition)
        val condition = breakpoint.conditionExpression?.expression?.trim()?.takeIf { it.isNotEmpty() }
        val logText = breakpoint.logExpressionObject?.expression?.trim()?.takeIf { it.isNotEmpty() }

        var gdbCondition: String? = null
        var pluginCondition: String? = null
        var conditionExternals: List<GdbEvaluation.External> = emptyList()
        if (condition != null) {
            when (val rewritten = PascalDebugExpressions.rewrite(project, condition, anchor)) {
                is PascalDebugExpressions.Result.Refused -> {
                    process.session.setBreakpointInvalid(breakpoint, PascalBundle.message("debug.breakpoint.conditionRefused", rewritten.reason))
                    return null
                }
                is PascalDebugExpressions.Result.Gdb ->
                    // GDB keeps the condition only when it can evaluate it alone: no string literal, no call
                    // into another unit (both are the plugin's on each hit).
                    if (PascalDebugConditions.needsPluginSide(rewritten.text) || rewritten.externalCalls.isNotEmpty()) {
                        pluginCondition = rewritten.text
                        conditionExternals = rewritten.externals
                    } else {
                        gdbCondition = rewritten.text
                    }
            }
        }
        var logExternals: List<GdbEvaluation.External> = emptyList()
        val logExpression = logText?.let { text ->
            when (val rewritten = PascalDebugExpressions.rewrite(project, text, anchor)) {
                is PascalDebugExpressions.Result.Gdb -> { logExternals = rewritten.externals; rewritten.text }
                // A refused log expression is not worth an invalid breakpoint: its first argument is logged.
                is PascalDebugExpressions.Result.Refused -> rewritten.arguments.firstOrNull() ?: text
            }
        }
        return Prepared(gdbCondition, pluginCondition, conditionExternals, logExpression, logExternals)
    }

    private fun insert(
        breakpoint: XLineBreakpoint<XBreakpointProperties<*>>,
        prepared: Prepared,
        location: String,
        retryWithBasename: Boolean,
    ): CompletableFuture<Void> {
        val done = CompletableFuture<Void>()
        val temporary = if (breakpoint.isTemporary) "-t " else ""
        process.client.send("-break-insert $temporary-f " + GdbClient.quote(location)).whenComplete { result, error ->
            if (error != null) {
                process.session.setBreakpointInvalid(breakpoint, error.message ?: "")
                done.complete(null)
                return@whenComplete
            }
            val info = result.results.tuple("bkpt")?.let(GdbBreakpoint::from)
            if (info == null) {
                process.session.setBreakpointInvalid(breakpoint, PascalBundle.message("debug.breakpoint.noCode"))
                done.complete(null)
                return@whenComplete
            }
            if (info.pending) {
                process.client.send("-break-delete ${info.number}")
                if (retryWithBasename) {
                    val basename = location.substringBeforeLast(':').substringAfterLast('/')
                    insert(breakpoint, prepared, "$basename:${breakpoint.line + 1}", retryWithBasename = false)
                        .whenComplete { _, _ -> done.complete(null) }
                } else {
                    process.session.setBreakpointInvalid(breakpoint, PascalBundle.message("debug.breakpoint.noCode"))
                    done.complete(null)
                }
                return@whenComplete
            }
            val conditioned = prepared.gdbCondition?.let { condition ->
                process.client.send("-break-condition ${info.number} $condition").handle { _, conditionError ->
                    conditionError?.let { it.cause?.message ?: it.message }
                }
            } ?: CompletableFuture.completedFuture(null)
            conditioned.thenAccept { conditionError ->
                if (conditionError != null) {
                    process.client.send("-break-delete ${info.number}")
                    process.session.setBreakpointInvalid(breakpoint, PascalBundle.message("debug.breakpoint.conditionRefused", conditionError))
                    done.complete(null)
                    return@thenAccept
                }
                val registration = Registration(info.number, prepared.pluginCondition, prepared.conditionExternals, prepared.logExpression, prepared.logExternals)
                registrations[breakpoint] = registration
                byNumber[info.number] = breakpoint to registration
                val requestedLine = breakpoint.line + 1
                if (info.line != null && info.line != requestedLine) {
                    relocate(breakpoint, info.line - 1)
                } else {
                    process.session.setBreakpointVerified(breakpoint)
                }
                done.complete(null)
            }
        }
        return done
    }

    /**
     * Moves the marker to the line GDB placed the breakpoint on (1.40.0): a breakpoint on a line without code
     * — a declaration, a blank line before `begin` — lands on the next line with code, and the user should see
     * it there, not read it in a tooltip. The platform has no "set line": the breakpoint is removed and one is
     * added at the real line with the same state, under a write action on the EDT. The platform then
     * unregisters the old one (its GDB breakpoint is deleted) and registers the new one, which GDB verifies on
     * the line it asked for — so the move happens once. A breakpoint already on that line absorbs the move.
     */
    private fun relocate(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>, newLine: Int) {
        val project = process.session.project
        ApplicationManager.getApplication().invokeLater {
            WriteAction.run<RuntimeException> {
                val manager = XDebuggerManager.getInstance(project).breakpointManager
                val alreadyThere = manager.getBreakpoints(PascalLineBreakpointType::class.java)
                    .any { it !== breakpoint && it.fileUrl == breakpoint.fileUrl && it.line == newLine }
                if (!alreadyThere) {
                    @Suppress("UNCHECKED_CAST")
                    val type = breakpoint.type as XLineBreakpointType<XBreakpointProperties<*>>
                    val moved = manager.addLineBreakpoint(type, breakpoint.fileUrl, newLine, breakpoint.properties)
                    moved.isEnabled = breakpoint.isEnabled
                    moved.suspendPolicy = breakpoint.suspendPolicy
                    moved.conditionExpression = breakpoint.conditionExpression
                    moved.logExpressionObject = breakpoint.logExpressionObject
                    moved.isLogMessage = breakpoint.isLogMessage
                    moved.isTemporary = breakpoint.isTemporary
                }
                manager.removeBreakpoint(breakpoint)
            }
        }
    }
}
