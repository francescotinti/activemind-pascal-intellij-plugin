package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbBreakpoint
import com.activemind.intellij.pascal.debugger.gdb.GdbExceptions
import com.intellij.openapi.ui.MessageType
import com.intellij.xdebugger.breakpoints.XBreakpoint
import com.intellij.xdebugger.breakpoints.XBreakpointHandler
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * The exception breakpoint ↔ GDB's breakpoint on `fpc_raiseexception` (1.42.0). Registered and removed like
 * a line breakpoint, before the run or while it runs; the platform has no verified/invalid state for a
 * breakpoint without a line, so a routine GDB cannot find is reported once instead.
 */
class PascalExceptionBreakpointHandler(
    private val process: PascalDebugProcess,
) : XBreakpointHandler<XBreakpoint<XBreakpointProperties<*>>>(PascalExceptionBreakpointType::class.java) {

    private val numbers = ConcurrentHashMap<XBreakpoint<*>, Int>()
    private val byNumber = ConcurrentHashMap<Int, XBreakpoint<XBreakpointProperties<*>>>()
    private val inFlight = CopyOnWriteArrayList<CompletableFuture<Void>>()

    fun breakpointFor(number: Int): XBreakpoint<XBreakpointProperties<*>>? = byNumber[number]

    fun whenRegistered(): CompletableFuture<Void> = CompletableFuture.allOf(*inFlight.toTypedArray())

    override fun registerBreakpoint(breakpoint: XBreakpoint<XBreakpointProperties<*>>) {
        val done = CompletableFuture<Void>()
        inFlight.add(done)
        done.whenComplete { _, _ -> inFlight.remove(done) }
        process.client.send(GdbExceptions.INSERT_COMMAND).whenComplete { result, error ->
            val info = result?.results?.tuple("bkpt")?.let(GdbBreakpoint::from)
            when {
                error != null -> process.session.reportMessage(
                    PascalBundle.message("debug.exception.notRegistered", error.message ?: ""), MessageType.WARNING,
                )
                info == null -> process.session.reportMessage(
                    PascalBundle.message("debug.exception.notRegistered", GdbExceptions.RAISE_ROUTINE), MessageType.WARNING,
                )
                else -> {
                    numbers[breakpoint] = info.number
                    byNumber[info.number] = breakpoint
                    if (info.pending) {
                        process.session.reportMessage(PascalBundle.message("debug.exception.noRoutine"), MessageType.WARNING)
                    }
                }
            }
            done.complete(null)
        }
    }

    override fun unregisterBreakpoint(breakpoint: XBreakpoint<XBreakpointProperties<*>>, temporary: Boolean) {
        val number = numbers.remove(breakpoint) ?: return
        byNumber.remove(number)
        process.client.send("-break-delete $number")
    }
}
