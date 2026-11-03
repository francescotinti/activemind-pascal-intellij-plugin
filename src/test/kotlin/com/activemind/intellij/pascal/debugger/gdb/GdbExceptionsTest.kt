package com.activemind.intellij.pascal.debugger.gdb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Reading the raised exception out of a stop in `fpc_raiseexception` (1.42.0), against a scripted gdb that
 * answers what the real one answered for `exc.pas` and `exc2.pas` (HISTORY 1.42.0).
 */
class GdbExceptionsTest {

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

    private fun scriptVmt() {
        gdb.on(""".*\^POINTER\(\^POINTER\(140737354068128\)\^\+24\)\^.*""", """^done,value="0x4671d8"""")
        gdb.on("""-data-read-memory-bytes 0x4671d8 256""", """^done,memory=[{begin="0x00000000004671d8",offset="0x0000000000000000",end="0x00000000004672d8",contents="05454d696e650000007146000000000000000000000000000500000000000000"}]""")
    }

    @Test
    fun anExceptionDescendantHasAClassNameAndAMessage() {
        gdb.on(""".*--frame 0 "OBJ"""", """^done,value="0x7ffff7fef0a0"""")
        scriptVmt()
        gdb.on(""".*\^EXCEPTION\(140737354068128\)\^\.FMESSAGE.*""", """^done,value="0x7ffff7f97218 'troppo grande: 2\\000'"""")
        val raised = GdbExceptions.describe(client, "1").get(5, TimeUnit.SECONDS)
        assertEquals(GdbExceptions.Raised("140737354068128", "EMine", "troppo grande: 2"), raised)
        assertEquals("^EXCEPTION(140737354068128)^", raised.expression)
        assertTrue("the class name is read from memory, not through GDB's SHORTSTRING", gdb.commands.any { it.startsWith("-data-read-memory-bytes 0x4671d8") })
    }

    @Test
    fun anObjectThatIsNotAnExceptionHasNoMessage() {
        gdb.on(""".*--frame 0 "OBJ"""", """^done,value="0x7ffff7fef0a0"""")
        scriptVmt()
        gdb.on(""".*\^EXCEPTION\(140737354068128\)\^\.FMESSAGE.*""", """^done,value="0x7 <error: Cannot access memory at address 0x7>"""")
        val raised = GdbExceptions.describe(client, "1").get(5, TimeUnit.SECONDS)
        assertEquals("EMine", raised.className)
        assertNull(raised.message)
        assertEquals("^TOBJECT(140737354068128)^", raised.expression)
    }

    @Test
    fun withoutDebugInformationForTheRtlTheObjectIsTheFirstArgumentRegister() {
        gdb.on(""".*--frame 0 "OBJ"""", """^error,msg="No symbol \"OBJ\" in current context."""")
        gdb.on(""".*--frame 0 "\${'$'}rdi"""", """^done,value="140737354068128"""")
        scriptVmt()
        gdb.on(""".*\^EXCEPTION\(140737354068128\)\^\.FMESSAGE.*""", """^error,msg="No symbol \"EXCEPTION\" in current context."""")
        val raised = GdbExceptions.describe(client, "1").get(5, TimeUnit.SECONDS)
        assertEquals(GdbExceptions.Raised("140737354068128", "EMine", null), raised)
    }

    @Test
    fun nothingReadableDegradesToNulls() {
        gdb.on(""".*-data-evaluate-expression.*""", """^error,msg="No frame selected."""")
        assertEquals(GdbExceptions.Raised("0", null, null), GdbExceptions.describe(client, "1").get(5, TimeUnit.SECONDS))
    }

    @Test
    fun aShortStringIsItsLengthByteThenItsCharacters() {
        assertEquals("EMine", GdbExceptions.classNameFrom("05454d696e650000007146"))
        assertEquals("TPlain", GdbExceptions.classNameFrom("0654506c61696e"))
        assertNull("empty", GdbExceptions.classNameFrom("00454d"))
        assertNull("truncated", GdbExceptions.classNameFrom("05454d"))
        assertNull("not an identifier", GdbExceptions.classNameFrom("0220ff"))
        assertNull(GdbExceptions.classNameFrom(""))
    }
}
