package com.activemind.intellij.pascal.debugger.gdb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Reading a container through a scripted gdb (1.44.0): the answers are the real ones of `cont.pas`. */
class GdbContainersTest {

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

    private fun <T> java.util.concurrent.CompletableFuture<T>.await(): T = get(5, TimeUnit.SECONDS)

    @Test
    fun aStringListIsItsCountAndItsTexts() {
        gdb.on(""".*"SL\^\.FCOUNT"""", """^done,value="3"""")
        gdb.on(""".*"SL\^\.FLIST\^\[0\]"""", """^done,value="{FSTRING = 0x496018 'alpha\\000', FOBJECT = 0x0}"""")
        gdb.on(""".*"SL\^\.FLIST\^\[1\]"""", """^done,value="{FSTRING = 0x496038 'beta\\000', FOBJECT = 0x0}"""")
        gdb.on(""".*"SL\^\.FLIST\^\[2\]"""", """^done,value="{FSTRING = 0x496058 'gamma\\000', FOBJECT = 0x2a}"""")
        val found = GdbContainers(client).find("1", 0, "SL", "TSTRINGLIST").await()!!
        assertEquals(3, found.count)
        assertEquals("SL^", found.base)
        val items = GdbContainers(client).elements("1", 0, found, 0, 100).await()
        assertEquals(listOf("[0]", "[1]", "[2]"), items.map { it.label })
        assertEquals("SL^.FLIST^[1]", items[1].expression)
        assertEquals("beta", PascalRtlContainers.stringItemText(items[1].value!!))
        assertEquals("a plain item is a leaf", 0, items[0].numChildren)
        assertEquals("an item with an object expands", 2, items[2].numChildren)
        assertEquals(PascalRtlContainers.STRING_ITEM_TYPE, items[0].type)
    }

    @Test
    fun aTStringsVariableIsReadThroughItsRunTimeClass() {
        gdb.on(""".*\^POINTER\(\^POINTER\(S\)\^\+24\)\^.*""", """^done,value="0x4c7128"""")
        gdb.on("""-data-read-memory-bytes 0x4c7128 256""", """^done,memory=[{begin="0x4c7128",offset="0x0",end="0x4c7228",contents="0b54537472696e674c697374"}]""")
        gdb.on(""".*"\^TSTRINGLIST\(S\)\^\.FCOUNT"""", """^done,value="1"""")
        val found = GdbContainers(client).find("1", 0, "S", "TSTRINGS").await()!!
        assertEquals("TSTRINGLIST", found.container.className)
        assertEquals("^TSTRINGLIST(S)^", found.base)
        assertEquals(1, found.count)
    }

    @Test
    fun anObjectListElementIsCastToItsClass() {
        gdb.on(""".*"OL\^\.FLIST\^\.FCOUNT"""", """^done,value="2"""")
        gdb.on(""".*"OL\^\.FLIST\^\.FLIST\^\[0\]"""", """^done,value="0x7ffff7fef1a0"""")
        gdb.on(""".*\^POINTER\(\^POINTER\(OL\^\.FLIST\^\.FLIST\^\[0\]\)\^\+24\)\^.*""", """^done,value="0x4ad140"""")
        gdb.on("""-data-read-memory-bytes 0x4ad140 256""", """^done,memory=[{begin="0x4ad140",offset="0x0",end="0x4ad240",contents="06545468696e67"}]""")
        gdb.on(""".*-var-create .*"\^TThing\(OL\^\.FLIST\^\.FLIST\^\[0\]\)"""", """^done,name="var1",numchild="2",value="0x7ffff7fef1a0",type="^TThing",has_more="0"""")
        gdb.on(""".*"OL\^\.FLIST\^\.FLIST\^\[1\]"""", """^done,value="0x0"""")
        val found = GdbContainers(client).find("1", 0, "OL", "TOBJECTLIST").await()!!
        val items = GdbContainers(client).elements("1", 0, found, 0, 100).await()
        assertEquals("^TThing(OL^.FLIST^.FLIST^[0])", items[0].expression)
        assertEquals("^TThing", items[0].type)
        assertEquals(2, items[0].numChildren)
        assertEquals("a nil element stays nil", "0x0", items[1].value)
        assertTrue(gdb.commands.any { it.startsWith("-var-delete var1") })
    }

    @Test
    fun noContainerBehindAnOrdinaryObject() {
        assertNull(GdbContainers(client).find("1", 0, "Dog", "TANIMAL").await())
        assertTrue("nothing asked", gdb.commands.isEmpty())
    }

    @Test
    fun anUnreadableCountMeansNoContainer() {
        gdb.on(""".*"L\^\.FLIST\^\.FCOUNT"""", """^error,msg="Cannot access memory at address 0x0"""")
        assertNull(GdbContainers(client).find("1", 0, "L", "TLIST").await())
    }
}
