package com.activemind.intellij.pascal.debugger.gdb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit

/**
 * Two-phase evaluation against a replayed GDB (1.41.1): the C-mode bracket is one atomic batch, values take
 * their placeholders' place, hex comes back as decimal for Pascal mode, an error still restores the language.
 */
class GdbEvaluationTest {

    private object Silent : GdbClient.Listener {
        override fun onStopped(event: GdbStopEvent) = Unit
        override fun onRunning() = Unit
        override fun onInferiorExited(exitCode: Int?) = Unit
        override fun onGdbExited() = Unit
        override fun onInferiorOutput(text: String) = Unit
        override fun onConsoleStream(text: String) = Unit
        override fun onLogStream(text: String) = Unit
    }

    private lateinit var gdb: FakeGdb
    private lateinit var client: GdbClient

    @Before
    fun start() {
        gdb = FakeGdb()
        client = GdbClient(gdb, Silent)
        client.start()
        gdb.prompt()
        client.ready.get(5, TimeUnit.SECONDS)
    }

    @After
    fun stop() {
        client.exit().get(10, TimeUnit.SECONDS)
    }

    @Test
    fun externalCallsAreEvaluatedInCModeAndSubstituted() {
        gdb.on(""".*'classes.pp'::GetPosition\(Stream\)"""", """^done,value="3"""")
        gdb.on(""".*'classes.pp'::GetSize\(Stream\)"""", """^done,value="5"""")
        gdb.on(""".*"__ext0 \+ 2 = __ext1"""", """^error,msg="must have been substituted"""")
        gdb.on(""".*"3 \+ 2 = 5"""", """^done,value="true"""")
        val externals = listOf(
            GdbEvaluation.External("__ext0", "'classes.pp'::GetPosition(Stream)"),
            GdbEvaluation.External("__ext1", "'classes.pp'::GetSize(Stream)"),
        )
        val value = GdbEvaluation.evaluate(client, "1", 0, "__ext0 + 2 = __ext1", externals).get(5, TimeUnit.SECONDS)
        assertEquals("true", value)
        val commands = gdb.commands
        val c = commands.indexOf("-gdb-set language c")
        assertTrue(commands.toString(), c >= 0)
        assertTrue(commands[c + 1].contains("GetPosition"))
        assertTrue(commands[c + 2].contains("GetSize"))
        assertEquals("-gdb-set language pascal", commands[c + 3])
        assertTrue(commands.last().contains("3 + 2 = 5"))
    }

    @Test
    fun nothingExternalMeansOnePlainEvaluation() {
        gdb.on(""".*"I = 3"""", """^done,value="true"""")
        assertEquals("true", GdbEvaluation.evaluate(client, "1", 0, "I = 3", emptyList()).get(5, TimeUnit.SECONDS))
        assertEquals(1, gdb.commands.size)
    }

    @Test
    fun aFailedExternalCallFailsWithItsMessageAndStillRestoresTheLanguage() {
        gdb.on(""".*GetPosition.*""", """^error,msg="No symbol \"GetPosition\" in specified context."""")
        try {
            GdbEvaluation.substitute(client, "1", 0, "__ext0 = 3", listOf(GdbEvaluation.External("__ext0", "'classes.pp'::GetPosition(Stream)"))).get(5, TimeUnit.SECONDS)
            fail("expected a failure")
        } catch (e: ExecutionException) {
            assertEquals("No symbol \"GetPosition\" in specified context.", e.cause?.message)
        }
        assertEquals("-gdb-set language pascal", gdb.commands.last())
    }

    @Test
    fun hexValuesBecomeDecimalForPascalMode() {
        assertEquals("255", GdbEvaluation.pascalLiteral("0xff"))
        assertEquals("42", GdbEvaluation.pascalLiteral(" 42 "))
        assertEquals("clRed", GdbEvaluation.pascalLiteral("clRed"))
        assertEquals("true", GdbEvaluation.pascalLiteral("true"))
    }
}
