package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.debugger.mi.MiRecord
import com.activemind.intellij.pascal.debugger.mi.MiValue

/**
 * The GDB facts the debugger reads out of MI records (1.37.0).
 *
 * Plain values with a `from(tuple)` each, so the adapters in layer E never touch an MI tuple by key and
 * the shapes GDB prints are pinned in one place (`MiParserTest` pins the records, these pin the reading).
 */
data class GdbFrame(
    val level: Int,
    val address: String?,
    val function: String?,
    val file: String?,
    val fullName: String?,
    val line: Int?,
) {
    companion object {
        fun from(tuple: MiValue.Tuple): GdbFrame = GdbFrame(
            level = tuple.int("level") ?: 0,
            address = tuple.string("addr"),
            function = tuple.string("func"),
            file = tuple.string("file"),
            fullName = tuple.string("fullname"),
            line = tuple.int("line"),
        )
    }
}

sealed interface GdbStopReason {
    data class BreakpointHit(val number: Int?) : GdbStopReason
    object EndSteppingRange : GdbStopReason
    object FunctionFinished : GdbStopReason
    object LocationReached : GdbStopReason
    data class SignalReceived(val name: String?, val meaning: String?) : GdbStopReason

    /** `exited-normally` is code 0; `exited` carries the code; `exited-signalled` has none. */
    data class Exited(val exitCode: Int?) : GdbStopReason
    data class Other(val reason: String?) : GdbStopReason

    /** A stop after a step: the one kind the step policy may answer with another `-exec-finish`. */
    val isStepStop: Boolean
        get() = this is EndSteppingRange || this is FunctionFinished || this is LocationReached
}

data class GdbStopEvent(val reason: GdbStopReason, val frame: GdbFrame?, val threadId: String?) {
    companion object {
        /** GDB prints `exit-code` in octal — `Halt(10)` arrives as `"012"`. */
        fun from(record: MiRecord.ExecAsync): GdbStopEvent {
            val results = record.results
            val reason = when (val name = results.string("reason")) {
                "breakpoint-hit" -> GdbStopReason.BreakpointHit(results.int("bkptno"))
                "end-stepping-range" -> GdbStopReason.EndSteppingRange
                "function-finished" -> GdbStopReason.FunctionFinished
                "location-reached" -> GdbStopReason.LocationReached
                "signal-received" -> GdbStopReason.SignalReceived(results.string("signal-name"), results.string("signal-meaning"))
                "exited-normally" -> GdbStopReason.Exited(0)
                "exited" -> GdbStopReason.Exited(results.int("exit-code", radix = 8))
                "exited-signalled" -> GdbStopReason.Exited(null)
                else -> GdbStopReason.Other(name)
            }
            return GdbStopEvent(
                reason = reason,
                frame = results.tuple("frame")?.let(GdbFrame::from),
                threadId = results.string("thread-id"),
            )
        }
    }
}

/**
 * What `-break-insert` answered. A `pending` breakpoint found no code; GDB keeps it in case a library
 * loads later, which never happens for a statically linked fpc program, so the handler treats it as invalid.
 */
data class GdbBreakpoint(val number: Int, val line: Int?, val fullName: String?, val pending: Boolean) {
    companion object {
        fun from(bkpt: MiValue.Tuple): GdbBreakpoint? {
            val number = bkpt.int("number") ?: return null
            val firstLocation = bkpt.list("locations")?.tuples()?.firstOrNull()
            return GdbBreakpoint(
                number = number,
                line = bkpt.int("line") ?: firstLocation?.int("line"),
                fullName = bkpt.string("fullname") ?: firstLocation?.string("fullname"),
                pending = bkpt["pending"] != null || bkpt.string("addr") == "<PENDING>",
            )
        }
    }
}

/** One entry of `-stack-list-variables --simple-values`; aggregates come without a value. */
data class GdbVariable(val name: String, val isArgument: Boolean, val type: String?, val value: String?) {
    companion object {
        fun listFrom(result: MiRecord.Result): List<GdbVariable> =
            result.results.list("variables")?.tuples()?.mapNotNull { tuple ->
                val name = tuple.string("name") ?: return@mapNotNull null
                GdbVariable(
                    name = name,
                    isArgument = tuple.string("arg") == "1",
                    type = tuple.string("type"),
                    value = tuple.string("value"),
                )
            }.orEmpty()
    }
}

/** A `^error` from GDB, with its message. */
class GdbException(message: String) : Exception(message)
