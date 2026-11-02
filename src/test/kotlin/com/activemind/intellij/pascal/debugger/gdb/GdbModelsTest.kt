package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.debugger.mi.MiParser
import com.activemind.intellij.pascal.debugger.mi.MiRecord
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reading GDB's records by key (1.37.0). The lines are recorded from GDB 18.1. */
class GdbModelsTest {

    private fun stop(line: String) = GdbStopEvent.from(MiParser.parseLine(line) as MiRecord.ExecAsync)

    @Test
    fun aBreakpointHitNamesItsBreakpointAndFrame() {
        val event = stop("""*stopped,reason="breakpoint-hit",disp="keep",bkptno="2",frame={addr="0x4004fa",func="Sum",args=[{name="Values",value="..."}],file="demo.pas",fullname="/tmp/demo.pas",line="25",arch="i386:x86-64"},thread-id="1",stopped-threads="all",core="13"""")
        assertEquals(GdbStopReason.BreakpointHit(2), event.reason)
        assertEquals(GdbFrame(0, "0x4004fa", "Sum", "demo.pas", "/tmp/demo.pas", 25), event.frame)
        assertEquals("1", event.threadId)
        assertFalse(event.reason.isStepStop)
    }

    @Test
    fun everyStepReasonIsAStepStop() {
        assertEquals(GdbStopReason.EndSteppingRange, stop("""*stopped,reason="end-stepping-range",frame={addr="0x1",func="f",line="3"},thread-id="1"""").reason)
        assertEquals(GdbStopReason.FunctionFinished, stop("""*stopped,reason="function-finished",frame={addr="0x1",func="f",line="3"},gdb-result-var="${'$'}1",return-value="0",thread-id="1"""").reason)
        assertEquals(GdbStopReason.LocationReached, stop("""*stopped,reason="location-reached",frame={addr="0x1",func="f",line="3"},thread-id="1"""").reason)
        assertTrue(GdbStopReason.EndSteppingRange.isStepStop)
        assertTrue(GdbStopReason.FunctionFinished.isStepStop)
    }

    @Test
    fun aSignalCarriesNameAndMeaning() {
        val event = stop("""*stopped,reason="signal-received",signal-name="SIGINT",signal-meaning="Interrupt",frame={addr="0x1",func="${'$'}main",args=[],file="loop.pas",fullname="/tmp/loop.pas",line="7",arch="i386:x86-64"},thread-id="1",stopped-threads="all"""")
        assertEquals(GdbStopReason.SignalReceived("SIGINT", "Interrupt"), event.reason)
    }

    @Test
    fun exitCodesAreOctalAndNormalExitIsZero() {
        assertEquals(GdbStopReason.Exited(0), stop("""*stopped,reason="exited-normally"""").reason)
        assertEquals(GdbStopReason.Exited(10), stop("""*stopped,reason="exited",exit-code="012"""").reason)
        assertEquals(GdbStopReason.Exited(null), stop("""*stopped,reason="exited-signalled",signal-name="SIGSEGV"""").reason)
        assertNull(stop("""*stopped,reason="exited-normally"""").frame)
    }

    @Test
    fun anUnknownReasonIsKeptAsText() {
        assertEquals(GdbStopReason.Other("watchpoint-trigger"), stop("""*stopped,reason="watchpoint-trigger",frame={addr="0x1",func="f",line="3"}""").reason)
        assertEquals(GdbStopReason.Other(null), stop("""*stopped""").reason)
    }

    @Test
    fun aBreakpointReadsItsNumberAndTheLineGdbChose() {
        val record = MiParser.parseLine("""^done,bkpt={number="1",type="breakpoint",disp="keep",enabled="y",addr="0x400532",func="${'$'}main",file="demo.pas",fullname="/tmp/demo.pas",line="37",thread-groups=["i1"],times="0",original-location="demo.pas:30"}""") as MiRecord.Result
        val breakpoint = GdbBreakpoint.from(record.results.tuple("bkpt")!!)!!
        assertEquals(GdbBreakpoint(1, 37, "/tmp/demo.pas", pending = false), breakpoint)
    }

    @Test
    fun aPendingBreakpointIsRecognised() {
        val record = MiParser.parseLine("""^done,bkpt={number="3",type="breakpoint",disp="keep",enabled="y",addr="<PENDING>",pending="nowhere.pas:9",times="0",original-location="nowhere.pas:9"}""") as MiRecord.Result
        val breakpoint = GdbBreakpoint.from(record.results.tuple("bkpt")!!)!!
        assertTrue(breakpoint.pending)
        assertNull(breakpoint.line)
    }

    @Test
    fun aMultiLocationBreakpointUsesItsFirstLocation() {
        val record = MiParser.parseLine("""^done,bkpt={number="2",type="breakpoint",disp="keep",enabled="y",addr="<MULTIPLE>",times="0",original-location="x.pas:5",locations=[{number="2.1",enabled="y",addr="0x1",func="A",file="x.pas",fullname="/p/x.pas",line="5"}]}""") as MiRecord.Result
        assertEquals(GdbBreakpoint(2, 5, "/p/x.pas", pending = false), GdbBreakpoint.from(record.results.tuple("bkpt")!!))
    }

    @Test
    fun variablesKeepArgumentFlagTypeAndOptionalValue() {
        val record = MiParser.parseLine("""^done,variables=[{name="Values",arg="1",type="array of LONGINT"},{name="${'$'}highVALUES",arg="1",type="INT64",value="2"},{name="I",type="LONGINT",value="0"}]""") as MiRecord.Result
        val variables = GdbVariable.listFrom(record)
        assertEquals(
            listOf(
                GdbVariable("Values", true, "array of LONGINT", null),
                GdbVariable("\$highVALUES", true, "INT64", "2"),
                GdbVariable("I", false, "LONGINT", "0"),
            ),
            variables,
        )
        assertTrue(GdbVariable.listFrom(MiParser.parseLine("^done") as MiRecord.Result).isEmpty())
    }
}
