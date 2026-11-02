package com.activemind.intellij.pascal.debugger.mi

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * GDB/MI output records (1.37.0).
 *
 * Every line here was recorded from GDB 18.1 driving an fpc 3.2.3 executable, except the deliberately
 * malformed ones. The shapes that matter downstream — `bkpt`, `stack`, `variables`, `*stopped` — are
 * pinned exactly, because the client reads them by key.
 */
class MiParserTest {

    private fun result(line: String) = MiParser.parseLine(line) as MiRecord.Result

    @Test
    fun aDoneRecordWithAToken() {
        val record = result("""12^done""")
        assertEquals(12, record.token)
        assertEquals(MiResultClass.DONE, record.resultClass)
        assertTrue(record.results.results.isEmpty())
    }

    @Test
    fun aDoneRecordWithoutAToken() {
        assertNull(result("^done").token)
        assertEquals(MiResultClass.RUNNING, result("^running").resultClass)
        assertEquals(MiResultClass.EXIT, result("^exit").resultClass)
    }

    @Test
    fun anErrorCarriesItsMessageWithTheQuotesResolved() {
        val record = result("""3^error,msg="No symbol \"Length\" in current context."""")
        assertEquals(MiResultClass.ERROR, record.resultClass)
        assertEquals("No symbol \"Length\" in current context.", record.errorMessage)
    }

    @Test
    fun aStoppedRecordIsExecAsyncWithANestedFrame() {
        val line = """*stopped,reason="breakpoint-hit",disp="keep",bkptno="1",frame={addr="0x00000000004006a3",func="${'$'}main",args=[],file="demo.pas",fullname="/tmp/demo.pas",line="48",arch="i386:x86-64"},thread-id="1",stopped-threads="all",core="13""""
        val record = MiParser.parseLine(line) as MiRecord.ExecAsync

        assertEquals("stopped", record.asyncClass)
        assertEquals("breakpoint-hit", record.results.string("reason"))
        assertEquals(1, record.results.int("bkptno"))
        val frame = record.results.tuple("frame")!!
        assertEquals("\$main", frame.string("func"))
        assertEquals(48, frame.int("line"))
        assertEquals("/tmp/demo.pas", frame.string("fullname"))
        assertEquals(MiValue.ListValue.EMPTY, frame.list("args"))
        assertEquals("1", record.results.string("thread-id"))
    }

    @Test
    fun aRunningRecordHasNoResults() {
        val record = MiParser.parseLine("""*running,thread-id="all"""") as MiRecord.ExecAsync
        assertEquals("running", record.asyncClass)
        assertEquals("all", record.results.string("thread-id"))
    }

    @Test
    fun notifyAndStatusRecords() {
        val notify = MiParser.parseLine("""=thread-group-exited,id="i1",exit-code="012"""") as MiRecord.NotifyAsync
        assertEquals("thread-group-exited", notify.asyncClass)
        assertEquals(10, notify.results.int("exit-code", radix = 8))

        val status = MiParser.parseLine("""+download,{section=".text",section-size="6668"}""") as MiRecord.StatusAsync
        assertEquals("download", status.asyncClass)
    }

    @Test
    fun streamRecordsAreUnescaped() {
        val console = MiParser.parseLine("""~"Reading symbols from ./demo...\n"""") as MiRecord.Stream
        assertEquals(MiStreamKind.CONSOLE, console.kind)
        assertEquals("Reading symbols from ./demo...\n", console.text)

        assertEquals(MiStreamKind.LOG, (MiParser.parseLine("""&"warning: x\n"""") as MiRecord.Stream).kind)
        assertEquals(MiStreamKind.TARGET, (MiParser.parseLine("""@"hi"""") as MiRecord.Stream).kind)
    }

    @Test
    fun thePromptAndAProgramLine() {
        assertEquals(MiRecord.Prompt, MiParser.parseLine("(gdb) "))
        assertEquals(MiRecord.Unparsed("Rex has 4 legs total=60"), MiParser.parseLine("Rex has 4 legs total=60\r"))
    }

    @Test
    fun aBreakpointRecordAsMi3PrintsIt() {
        val record = result("""^done,bkpt={number="1",type="breakpoint",disp="keep",enabled="y",addr="0x0000000000400532",func="${'$'}main",file="demo.pas",fullname="/tmp/demo.pas",line="37",thread-groups=["i1"],times="0",original-location="demo.pas:30"}""")
        val bkpt = record.results.tuple("bkpt")!!
        assertEquals(1, bkpt.int("number"))
        assertEquals(37, bkpt.int("line"))
        assertEquals(listOf(MiValue.Const("i1")), bkpt.list("thread-groups")!!.values)
    }

    @Test
    fun aMultiLocationBreakpointCarriesALocationsList() {
        val record = result("""^done,bkpt={number="2",type="breakpoint",disp="keep",enabled="y",addr="<MULTIPLE>",times="0",original-location="x.pas:5",locations=[{number="2.1",enabled="y",addr="0x1",func="A",file="x.pas",fullname="/p/x.pas",line="5"},{number="2.2",enabled="y",addr="0x2",func="B",file="x.pas",fullname="/p/x.pas",line="5"}]}""")
        val locations = record.results.tuple("bkpt")!!.list("locations")!!.tuples()
        assertEquals(2, locations.size)
        assertEquals("2.2", locations[1].string("number"))
        assertEquals(5, locations[0].int("line"))
    }

    @Test
    fun aStackIsAListOfResultsAllNamedFrame() {
        val record = result("""^done,stack=[frame={level="0",addr="0x1",func="Sum",file="demo.pas",fullname="/tmp/demo.pas",line="25",arch="i386:x86-64"},frame={level="1",addr="0x2",func="${'$'}main",file="demo.pas",fullname="/tmp/demo.pas",line="48",arch="i386:x86-64"}]""")
        val frames = record.results.list("stack")!!.tuples()
        assertEquals(listOf(0, 1), frames.map { it.int("level") })
        assertEquals("Sum", frames[0].string("func"))
    }

    @Test
    fun variablesAreAListOfTuplesWithOptionalArgAndValue() {
        val record = result("""^done,variables=[{name="Values",arg="1",type="array of LONGINT"},{name="${'$'}highVALUES",arg="1",type="INT64",value="2"},{name="I",type="LONGINT",value="0"}]""")
        val variables = record.results.list("variables")!!.tuples()
        assertEquals(3, variables.size)
        assertEquals("1", variables[0].string("arg"))
        assertNull(variables[0].string("value"))
        assertNull(variables[2].string("arg"))
        assertEquals("0", variables[2].string("value"))
    }

    /** GDB escapes the backslash of its own `\000`, so the parser must hand back a literal backslash. */
    @Test
    fun escapesInsideCStrings() {
        assertEquals("""0x491088 'Rex\000'""", MiParser.parseValue(""""0x491088 'Rex\\000'"""").let { (it as MiValue.Const).text })
        assertEquals("a\"b\\c\nd\te", (MiParser.parseValue(""""a\"b\\c\nd\te"""") as MiValue.Const).text)
        assertEquals("A\u0001", (MiParser.parseValue(""""A\001"""") as MiValue.Const).text)
    }

    @Test
    fun separatorsInsideACStringAreText() {
        val tuple = MiParser.parseResults("""value="{X = 3, Y = 4}",next="}]"""")
        assertEquals("{X = 3, Y = 4}", tuple.string("value"))
        assertEquals("}]", tuple.string("next"))
    }

    @Test
    fun emptyTupleAndList() {
        val tuple = MiParser.parseResults("""a={},b=[]""")
        assertEquals(MiValue.Tuple.EMPTY, tuple.tuple("a"))
        assertEquals(MiValue.ListValue.EMPTY, tuple.list("b"))
    }

    @Test
    fun aListOfPlainValues() {
        val list = MiParser.parseValue("""["a","b"]""") as MiValue.ListValue
        assertEquals(listOf("a", "b"), list.values.map { (it as MiValue.Const).text })
        assertTrue(list.results.isEmpty())
    }

    @Test
    fun aMalformedTailNeverThrows() {
        val tuple = MiParser.parseResults("""a="1",{garbage""")
        assertEquals("1", tuple.string("a"))
        assertEquals("{garbage", (tuple.results.last().value as MiValue.Const).text)

        val unterminated = MiParser.parseResults("""msg="no closing quote""")
        assertEquals("no closing quote", unterminated.string("msg"))
        assertEquals(MiRecord.Unparsed(""), MiParser.parseLine(""))
    }
}
