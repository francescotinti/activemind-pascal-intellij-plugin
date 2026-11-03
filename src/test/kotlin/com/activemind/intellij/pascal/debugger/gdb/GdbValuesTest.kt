package com.activemind.intellij.pascal.debugger.gdb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/**
 * Structured values over variable objects, against transcripts recorded from GDB 18.1 (`agg.pas`, 1.39.0).
 *
 * What is pinned: one `-var-create`/`-var-delete` per question, ancestors flattened into the object's own
 * fields with expressions that reach them directly, a pointer's target as `expr^`, array elements produced
 * by index and never by listing — the fake fails any test that lists the children of the 134-million-element
 * array — and `-var-delete` sent even after an error.
 */
class GdbValuesTest {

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
    private lateinit var values: GdbValues

    @Before
    fun start() {
        gdb = FakeGdb()
        client = GdbClient(gdb, Silent)
        client.start()
        gdb.prompt()
        client.ready.get(5, TimeUnit.SECONDS)
        values = GdbValues(client)
        gdb.on("""-var-delete .*""", """^done,ndeleted="1"""")
    }

    @After
    fun stop() {
        client.exit().get(10, TimeUnit.SECONDS)
    }

    private fun <T> java.util.concurrent.CompletableFuture<T>.await(): T = get(5, TimeUnit.SECONDS)


    @Test
    fun describeCreatesAndDeletesOneVariableObject() {
        gdb.on("""-var-create --thread 1 --frame 0 - \* "P"""", """^done,name="var1",numchild="2",value="{...}",type="TPoint",has_more="0"""")
        val info = values.describe("1", 0, "P").await()
        assertEquals(GdbValueInfo("{...}", "TPoint", 2), info)
        assertEquals(listOf("-var-create --thread 1 --frame 0 - * \"P\"", "-var-delete var1"), gdb.commands)
    }

    @Test
    fun fieldsOfARecordCarryTheirOwnExpressions() {
        gdb.on("""-var-create .* "P"""", """^done,name="var1",numchild="2",value="{...}",type="TPoint",has_more="0"""")
        gdb.on("""-var-list-children --all-values var1""", """^done,numchild="2",children=[child={name="var1.X",exp="X",numchild="0",value="3",type="LONGINT"},child={name="var1.Y",exp="Y",numchild="0",value="4",type="LONGINT"}],has_more="0"""")
        val fields = values.fields("1", 0, "P").await()
        assertEquals(
            listOf(GdbChild("X", "P.X", "3", "LONGINT", 0), GdbChild("Y", "P.Y", "4", "LONGINT", 0)),
            fields,
        )
        assertTrue(gdb.commands.last() == "-var-delete var1")
    }

    /** The ancestor child `TBase` is not a node: its fields come first, reached through the object itself. */
    @Test
    fun anObjectFlattensItsAncestors() {
        gdb.on("""-var-create .* "Dog"""", """^done,name="var7",numchild="5",value="0x7ffff7f97340",type="TAnimal",has_more="0"""")
        gdb.on("""-var-list-children --all-values var7""", """^done,numchild="5",children=[child={name="var7.TBase",exp="TBase",numchild="2",value="{...}",type="TBase"},child={name="var7.Name",exp="Name",numchild="1",value="0x491038 'Rex\\000'",type="ANSISTRING"},child={name="var7.Legs",exp="Legs",numchild="0",value="4",type="LONGINT"},child={name="var7.Pos",exp="Pos",numchild="2",value="{...}",type="TPoint"},child={name="var7.Tags",exp="Tags",numchild="2",value="[2]",type="array [0..1] of ANSISTRING"}],has_more="0"""")
        gdb.on("""-var-list-children --all-values var7.TBase""", """^done,numchild="2",children=[child={name="var7.TBase.TObject",exp="TObject",numchild="1",value="{...}",type="TObject"},child={name="var7.TBase.BaseId",exp="BaseId",numchild="0",value="1",type="LONGINT"}],has_more="0"""")
        gdb.on("""-var-list-children --all-values var7.TBase.TObject""", """^done,numchild="1",children=[child={name="var7.TBase.TObject._vptr${'$'}TOBJECT",exp="_vptr${'$'}TOBJECT",numchild="0",value="0x4a8d30",type="POINTER"}],has_more="0"""")
        val fields = values.fields("1", 0, "Dog").await()
        assertEquals(listOf("BaseId", "Name", "Legs", "Pos", "Tags"), fields.map { it.label })
        // The VMT pointer fpc puts first is not listed (1.44.0): the user's fields start at index 0.
        assertEquals("Dog.BaseId", fields[0].expression)
        assertEquals("Dog.Pos", fields[3].expression)
        assertEquals(2, fields[3].numChildren)
        assertEquals(GdbChild("Tags", "Dog.Tags", "[2]", "array [0..1] of ANSISTRING", 2), fields[4])
        assertTrue(gdb.commands.last() == "-var-delete var7")
    }

    /** A pointer's single child is its target, `expr^`; a pointer to a record lists the record's fields directly. */
    @Test
    fun aPointerTargetIsReachedWithACaret() {
        gdb.on("""-var-create .* "List.FLIST"""", """^done,name="var4",numchild="1",value="0x7ffff7f9f1c0",type="PSTRINGITEMLIST",has_more="0"""")
        gdb.on("""-var-list-children --all-values var4""", """^done,numchild="1",children=[child={name="var4.*List.FLIST",exp="*List.FLIST",numchild="134217728",value="[134217728]",type="TSTRINGITEMLIST"}],has_more="0"""")
        val fields = values.fields("1", 0, "List.FLIST").await()
        assertEquals(listOf(GdbChild("^", "List.FLIST^", "[134217728]", "TSTRINGITEMLIST", 134217728)), fields)

        gdb.on("""-var-create .* "PP"""", """^done,name="var2",numchild="2",value="0x4db040",type="PPoint",has_more="0"""")
        gdb.on("""-var-list-children --all-values var2""", """^done,numchild="2",children=[child={name="var2.X",exp="X",numchild="0",value="3",type="LONGINT"},child={name="var2.Y",exp="Y",numchild="0",value="4",type="LONGINT"}],has_more="0"""")
        assertEquals(listOf("PP.X", "PP.Y"), values.fields("1", 0, "PP").await().map { it.expression })
    }

    @Test
    fun arrayElementsAreProducedByIndexFromTheTypeBounds() {
        val info = GdbValueInfo("[3]", "array [1..3] of LONGINT", 3)
        assertEquals(1..3, values.indicesOf(info))
        assertEquals(0 until 3, values.indicesOf(GdbValueInfo("[3]", "TSTRINGITEMLIST", 3)))
        for ((i, v) in listOf(1 to "7", 2 to "8", 3 to "9")) {
            gdb.on("""-var-create .* "Fixed\[$i\]"""", """^done,name="var$i",numchild="0",value="$v",type="LONGINT",has_more="0"""")
        }
        val page = values.elements("1", 0, "Fixed", info, from = 1, limit = 10).await()
        assertEquals(listOf(GdbChild("[2]", "Fixed[2]", "8", "LONGINT", 0), GdbChild("[3]", "Fixed[3]", "9", "LONGINT", 0)), page)
        assertFalse("elements are never listed", gdb.commands.any { it.startsWith("-var-list-children") })
    }

    /** 134 217 728 elements: one page of hundred is asked, by index; a listing would hang gdb. */
    @Test
    fun aHugeArrayIsNeverListed() {
        val info = GdbValueInfo("[134217728]", "TSTRINGITEMLIST", 134217728)
        gdb.on("""-var-list-children.*""", """^error,msg="the test must never get here"""")
        gdb.on("""-var-create .*""", """^done,name="var9",numchild="2",value="{...}",type="TSTRINGITEM",has_more="0"""")
        val page = values.elements("1", 0, "List.FLIST^", info, from = 0, limit = GdbValues.PAGE).await()
        assertEquals(GdbValues.PAGE, page.size)
        assertEquals("List.FLIST^[0]", page.first().expression)
        assertEquals("[99]", page.last().label)
        assertFalse(gdb.commands.any { it.startsWith("-var-list-children") })
    }

    @Test
    fun anErrorStillDeletesTheVariableObject() {
        gdb.on("""-var-create .* "Dog"""", """^done,name="var7",numchild="5",value="0x7ffff7f97340",type="TAnimal",has_more="0"""")
        gdb.on("""-var-list-children --all-values var7""", """^error,msg="Variable object not found"""")
        try {
            values.fields("1", 0, "Dog").await()
            org.junit.Assert.fail("the error must surface")
        } catch (e: java.util.concurrent.ExecutionException) {
            assertTrue(e.cause is GdbException)
        }
        assertTrue(gdb.commands.contains("-var-delete var7"))
    }

    @Test
    fun assignWritesInPlaceAndAnswersTheNewValue() {
        gdb.on("""-var-create .* "P.X"""", """^done,name="var1",numchild="0",value="3",type="LONGINT",has_more="0"""")
        gdb.on("""-var-assign var1 30""", """^done,value="30"""")
        assertEquals("30", values.assign("1", 0, "P.X", " 30 ").await())
        assertEquals(listOf("-var-create --thread 1 --frame 0 - * \"P.X\"", "-var-assign var1 30", "-var-delete var1"), gdb.commands)
    }

    @Test
    fun aRefusedAssignmentFailsAndStillDeletes() {
        gdb.on("""-var-create .* "P.X"""", """^done,name="var1",numchild="0",value="3",type="LONGINT",has_more="0"""")
        gdb.on("""-var-assign var1 abc""", """^error,msg="No symbol \"abc\" in current context."""")
        try {
            values.assign("1", 0, "P.X", "abc").await()
            org.junit.Assert.fail("expected a failure")
        } catch (e: java.util.concurrent.ExecutionException) {
            assertEquals("No symbol \"abc\" in current context.", e.cause?.message)
        }
        assertTrue(gdb.commands.contains("-var-delete var1"))
    }

    @Test
    fun aFailedCreateFailsTheQuestion() {
        gdb.on("""-var-create .* "Nope"""", """^error,msg="-var-create: unable to create variable object"""")
        try {
            values.describe("1", 0, "Nope").await()
            org.junit.Assert.fail("expected a failure")
        } catch (e: java.util.concurrent.ExecutionException) {
            assertEquals("-var-create: unable to create variable object", e.cause?.message)
        }
    }

    @Test
    fun theVmtPointerFieldIsNotAField() {
        gdb.on(""".*-var-create .*"Dog"""", """^done,name="var1",numchild="2",value="0x1",type="TDOG",has_more="0"""")
        gdb.on("""-var-list-children --all-values var1""", """^done,numchild="2",children=[child={name="var1._vptr${'$'}TOBJECT",exp="_vptr${'$'}TOBJECT",numchild="0",value="0x467100",type="^POINTER"},child={name="var1.Legs",exp="Legs",numchild="0",value="4",type="LONGINT"}],has_more="0"""")
        val fields = GdbValues(client).fields("1", 0, "Dog").await()
        assertEquals(listOf("Legs"), fields.map { it.label })
    }
}
