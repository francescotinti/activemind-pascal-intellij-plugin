package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.debugger.mi.MiRecord
import com.activemind.intellij.pascal.debugger.mi.MiResultClass
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * The client's state machine against a replayed GDB (1.37.0).
 *
 * What is under test is the discipline the protocol demands — one command in flight, tokens matched,
 * `*stopped` delivered as an event, pending commands failed when gdb dies — not GDB itself, which the
 * opt-in `PascalGdbIntegrationTest` covers.
 */
class GdbClientTest {

    private class RecordingListener : GdbClient.Listener {
        val stops = CopyOnWriteArrayList<GdbStopEvent>()
        val running = CopyOnWriteArrayList<Unit>()
        val inferiorExits = CopyOnWriteArrayList<Int?>()
        val gdbExited = CompletableFuture<Void>()
        val inferiorOutput = CopyOnWriteArrayList<String>()
        val console = CopyOnWriteArrayList<String>()
        val log = CopyOnWriteArrayList<String>()
        val firstStop = CompletableFuture<GdbStopEvent>()

        override fun onStopped(event: GdbStopEvent) { stops.add(event); firstStop.complete(event) }
        override fun onRunning() { running.add(Unit) }
        override fun onInferiorExited(exitCode: Int?) { inferiorExits.add(exitCode) }
        override fun onGdbExited() { gdbExited.complete(null) }
        override fun onInferiorOutput(text: String) { inferiorOutput.add(text) }
        override fun onConsoleStream(text: String) { console.add(text) }
        override fun onLogStream(text: String) { log.add(text) }
    }

    private lateinit var gdb: FakeGdb
    private lateinit var listener: RecordingListener
    private lateinit var client: GdbClient

    @Before
    fun start() {
        gdb = FakeGdb()
        listener = RecordingListener()
        client = GdbClient(gdb, listener)
        client.start()
        gdb.emit("""=thread-group-added,id="i1"""")
        gdb.prompt()
        client.ready.get(5, TimeUnit.SECONDS)
    }

    @After
    fun stop() {
        client.exit().get(10, TimeUnit.SECONDS)
    }

    private fun <T> CompletableFuture<T>.await(): T = get(5, TimeUnit.SECONDS)

    @Test
    fun thePromptMakesTheClientReady() {
        assertEquals(GdbClient.State.STOPPED, client.state)
        assertTrue(client.ready.isDone)
    }

    @Test
    fun aCommandIsWrittenWithItsTokenAndAnsweredByToken() {
        gdb.on("-gdb-set confirm off", "^done")
        val result = client.send("-gdb-set confirm off").await()
        assertEquals(MiResultClass.DONE, result.resultClass)
        assertEquals(listOf("-gdb-set confirm off"), gdb.commands)
        assertEquals(result.token, 1)
    }

    @Test
    fun commandsGoOutOneAtATimeInOrder() {
        gdb.on("-first", "^done")
        gdb.on("-second", "^done")
        val first = client.send("-first")
        val second = client.send("-second")
        second.await()
        assertTrue(first.isDone)
        assertEquals(listOf("-first", "-second"), gdb.commands)
    }

    @Test
    fun anErrorBecomesAGdbExceptionWithTheMessage() {
        gdb.on("-data-evaluate-expression Nope", """^error,msg="No symbol \"Nope\" in current context."""")
        try {
            client.send("-data-evaluate-expression Nope").await()
            fail("expected a failure")
        } catch (e: ExecutionException) {
            val cause = e.cause
            assertTrue(cause is GdbException)
            assertEquals("No symbol \"Nope\" in current context.", cause?.message)
        }
        // The queue goes on after an error.
        gdb.on("-after", "^done")
        assertEquals(MiResultClass.DONE, client.send("-after").await().resultClass)
    }

    @Test
    fun runningAndStoppedDriveTheStateAndTheListener() {
        gdb.on("-exec-continue", "^running", """*running,thread-id="all"""")
        val result = client.send("-exec-continue").await()
        assertEquals(MiResultClass.RUNNING, result.resultClass)
        waitUntil { listener.running.isNotEmpty() }
        assertEquals(GdbClient.State.RUNNING, client.state)
        assertTrue(client.isRunning)

        gdb.emit("""*stopped,reason="breakpoint-hit",disp="keep",bkptno="1",frame={addr="0x1",func="${'$'}main",args=[],file="demo.pas",fullname="/tmp/demo.pas",line="48",arch="i386:x86-64"},thread-id="1",stopped-threads="all"""")
        val stop = listener.firstStop.await()
        assertEquals(GdbStopReason.BreakpointHit(1), stop.reason)
        assertEquals(48, stop.frame?.line)
        assertEquals(GdbClient.State.STOPPED, client.state)
    }

    @Test
    fun theInferiorExitingIsAnExitedStop() {
        gdb.emit("""=thread-group-exited,id="i1",exit-code="012"""", """*stopped,reason="exited",exit-code="012"""")
        val stop = listener.firstStop.await()
        assertEquals(GdbStopReason.Exited(10), stop.reason)
        assertEquals(GdbClient.State.EXITED, client.state)
        waitUntil { listener.inferiorExits.isNotEmpty() }
        assertEquals(listOf<Int?>(10), listener.inferiorExits)
    }

    @Test
    fun streamsAndProgramOutputReachTheRightCallbacks() {
        gdb.emit("""~"Breakpoint 1, ${'$'}main () at demo.pas:48\n"""", """&"warning: something\n"""", "Rex has 4 legs")
        waitUntil { listener.inferiorOutput.isNotEmpty() && listener.console.isNotEmpty() && listener.log.isNotEmpty() }
        assertEquals("Breakpoint 1, \$main () at demo.pas:48\n", listener.console.single())
        assertEquals("warning: something", listener.log.single())
        assertEquals("Rex has 4 legs", listener.inferiorOutput.single())
    }

    /** A process handler may deliver half a line; the client must wait for the newline. */
    @Test
    fun aSplitChunkIsReassembledIntoLines() {
        gdb.on("-x") // nothing replayed: the answer is delivered by hand, in two pieces
        val future = client.send("-x")
        waitUntil { gdb.commands.contains("-x") }
        gdb.emitRaw("1^done,val")
        gdb.emitRaw("ue=\"20\"\n")
        assertEquals("20", future.await().results.string("value"))
    }

    @Test
    fun whenGdbDiesEveryPendingCommandFails() {
        gdb.on("-slow") // no replay at all: the command stays in flight
        val inFlight = client.send("-slow")
        val queued = client.send("-next")
        gdb.terminate(1)
        listener.gdbExited.await()
        for (future in listOf(inFlight, queued)) {
            try {
                future.await()
                fail("a pending command must fail when gdb exits")
            } catch (e: ExecutionException) {
                assertTrue(e.cause is GdbException)
            }
        }
        assertEquals(GdbClient.State.EXITED, client.state)
        // And nothing more can be sent.
        try {
            client.send("-late").await()
            fail("sending after exit must fail")
        } catch (e: ExecutionException) {
            assertTrue(e.cause is GdbException)
        }
    }

    @Test
    fun exitWritesGdbExitAndCompletes() {
        gdb.on("-gdb-exit", "^exit")
        client.exit().get(10, TimeUnit.SECONDS)
        waitUntil { gdb.commands.contains("-gdb-exit") }
        assertTrue(gdb.commands.contains("-gdb-exit"))
        // A second exit is a no-op that still completes.
        client.exit().get(10, TimeUnit.SECONDS)
    }

    @Test
    fun aRecordedBreakpointInsertReadsBack() {
        gdb.on(
            """-break-insert -f "/tmp/demo.pas:30"""",
            """^done,bkpt={number="1",type="breakpoint",disp="keep",enabled="y",addr="0x0000000000400532",func="${'$'}main",file="demo.pas",fullname="/tmp/demo.pas",line="37",thread-groups=["i1"],times="0",original-location="/tmp/demo.pas:30"}""",
        )
        val result: MiRecord.Result = client.send("-break-insert -f " + GdbClient.quote("/tmp/demo.pas:30")).await()
        val breakpoint = GdbBreakpoint.from(result.results.tuple("bkpt")!!)!!
        assertEquals(1, breakpoint.number)
        assertEquals(37, breakpoint.line)
        assertFalse(breakpoint.pending)
        assertNull(result.errorMessage)
    }

    /** A batch is written back to back: a command sent meanwhile waits for the whole bracket (1.41.1). */
    @Test
    fun aBatchIsNotInterleaved() {
        gdb.on("-slow-a") // no replay yet: the batch stays in flight
        gdb.on("-b", "^done")
        gdb.on("-c", "^done")
        gdb.on("-other", "^done")
        val batch = client.sendBatch(listOf("-slow-a", "-b", "-c"))
        waitUntil { gdb.commands.contains("-slow-a") }
        val other = client.send("-other")
        Thread.sleep(100)
        assertEquals("the second command of the batch is not written before the first is answered", listOf("-slow-a"), gdb.commands.toList())
        gdb.emit("1^done")
        val outcomes = batch.await()
        assertEquals(3, outcomes.size)
        assertTrue(outcomes.all { it.error == null })
        other.await()
        assertEquals(listOf("-slow-a", "-b", "-c", "-other"), gdb.commands.toList())
    }

    @Test
    fun aBatchGoesOnAfterAnError() {
        gdb.on("-x", """^error,msg="nope"""")
        gdb.on("-y", "^done")
        val outcomes = client.sendBatch(listOf("-x", "-y")).await()
        assertEquals("nope", outcomes[0].error)
        assertEquals(MiResultClass.DONE, outcomes[1].result?.resultClass)
    }

    @Test
    fun quotingMakesOneMiArgument() {
        assertEquals("\"/home/me/my project/demo.pas:3\"", GdbClient.quote("/home/me/my project/demo.pas:3"))
        assertEquals("\"a\\\"b\\\\c\"", GdbClient.quote("a\"b\\c"))
    }

    private fun waitUntil(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) fail("condition not met in time")
            Thread.sleep(10)
        }
    }
}
