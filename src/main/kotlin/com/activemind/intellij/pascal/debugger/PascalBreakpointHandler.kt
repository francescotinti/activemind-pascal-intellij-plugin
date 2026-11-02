package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbBreakpoint
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.intellij.icons.AllIcons
import com.intellij.openapi.vfs.VfsUtilCore
import com.intellij.xdebugger.breakpoints.XBreakpointHandler
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import java.util.concurrent.ConcurrentHashMap

/**
 * Pascal line breakpoints ↔ GDB breakpoint numbers (1.37.0).
 *
 * The platform registers every enabled breakpoint before the program starts and again whenever one is
 * added or re-enabled, and unregisters on removal or disabling; both work while the program runs, because
 * `-break-insert` and `-break-delete` are accepted in `mi-async` mode. GDB answers with the line it really
 * placed the breakpoint on; when that differs from the requested line the marker's tooltip says so (moving
 * the marker itself is a later slice). A `pending` answer means GDB found no code for that file and line:
 * one retry by basename covers a DWARF path spelled differently from the editor's, then it is invalid.
 */
class PascalBreakpointHandler(
    private val process: PascalDebugProcess,
) : XBreakpointHandler<XLineBreakpoint<XBreakpointProperties<*>>>(PascalLineBreakpointType::class.java) {

    private val numbers = ConcurrentHashMap<XLineBreakpoint<*>, Int>()
    private val byNumber = ConcurrentHashMap<Int, XLineBreakpoint<*>>()

    fun breakpointFor(number: Int): XLineBreakpoint<*>? = byNumber[number]

    override fun registerBreakpoint(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>) {
        val path = VfsUtilCore.urlToPath(breakpoint.fileUrl)
        insert(breakpoint, "$path:${breakpoint.line + 1}", retryWithBasename = true)
    }

    override fun unregisterBreakpoint(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>, temporary: Boolean) {
        val number = numbers.remove(breakpoint) ?: return
        byNumber.remove(number)
        process.client.send("-break-delete $number")
    }

    private fun insert(breakpoint: XLineBreakpoint<XBreakpointProperties<*>>, location: String, retryWithBasename: Boolean) {
        process.client.send("-break-insert -f " + GdbClient.quote(location)).whenComplete { result, error ->
            if (error != null) {
                process.session.setBreakpointInvalid(breakpoint, error.message ?: "")
                return@whenComplete
            }
            val info = result.results.tuple("bkpt")?.let(GdbBreakpoint::from)
            if (info == null) {
                process.session.setBreakpointInvalid(breakpoint, PascalBundle.message("debug.breakpoint.noCode"))
                return@whenComplete
            }
            if (info.pending) {
                process.client.send("-break-delete ${info.number}")
                if (retryWithBasename) {
                    val basename = location.substringBeforeLast(':').substringAfterLast('/')
                    insert(breakpoint, "$basename:${breakpoint.line + 1}", retryWithBasename = false)
                } else {
                    process.session.setBreakpointInvalid(breakpoint, PascalBundle.message("debug.breakpoint.noCode"))
                }
                return@whenComplete
            }
            numbers[breakpoint] = info.number
            byNumber[info.number] = breakpoint
            val requestedLine = breakpoint.line + 1
            if (info.line != null && info.line != requestedLine) {
                process.session.updateBreakpointPresentation(
                    breakpoint,
                    AllIcons.Debugger.Db_verified_breakpoint,
                    PascalBundle.message("debug.breakpoint.moved", info.line),
                )
            } else {
                process.session.setBreakpointVerified(breakpoint)
            }
        }
    }
}
