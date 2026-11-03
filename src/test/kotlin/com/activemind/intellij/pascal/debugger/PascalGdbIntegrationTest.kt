package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.debugger.gdb.GdbBreakpoint
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.PascalRtlContainers
import com.activemind.intellij.pascal.debugger.gdb.GdbValueInfo
import com.activemind.intellij.pascal.debugger.gdb.GdbContainers
import com.activemind.intellij.pascal.debugger.gdb.GdbEvaluation
import com.activemind.intellij.pascal.debugger.gdb.GdbFrame
import com.activemind.intellij.pascal.debugger.gdb.GdbExceptions
import com.activemind.intellij.pascal.debugger.gdb.GdbStartup
import com.activemind.intellij.pascal.debugger.gdb.GdbStopEvent
import com.activemind.intellij.pascal.debugger.gdb.GdbStopReason
import com.activemind.intellij.pascal.debugger.gdb.GdbValues
import com.activemind.intellij.pascal.debugger.gdb.GdbVariable
import com.activemind.intellij.pascal.debugger.gdb.PascalDebugConditions
import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues
import com.activemind.intellij.pascal.debugger.gdb.PascalStepPolicy
import com.activemind.intellij.pascal.debugger.mi.MiRecord
import com.activemind.intellij.pascal.toolchain.PascalBuildRequest
import com.activemind.intellij.pascal.toolchain.PascalCommandLineBuilder
import com.intellij.execution.process.OSProcessHandler
import com.intellij.execution.util.ExecUtil
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/**
 * The debugger's engine against a real gdb and a real fpc (1.37.0; SPEC §19.6).
 *
 * **Opt-in**, like the fpc tests: skipped without both variables.
 *
 * ```
 * FPC_EXECUTABLE=/usr/bin/fpc GDB_EXECUTABLE=/usr/bin/gdb ./gradlew fpcIntegrationTest
 * ```
 *
 * Drives [GdbClient] with the launcher's own startup list, not the UI: a breakpoint is hit where it was
 * set, a step lands in the user's routine and not in the RTL, the locals are the ones the source names,
 * an AnsiString reads as text, the exit code comes back in decimal, an interrupt stops a running loop, and
 * nothing survives `exit()`. Plain JUnit on a stock JVM: the GDB process is an `OSProcessHandler`, and the
 * program shares GDB's pipes (the pty belongs to the platform half, covered by `PascalInferiorTtyTest`).
 */
class PascalGdbIntegrationTest {

    private val compiler: Path? = System.getenv("FPC_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }?.let(Path::of)
    private val gdb: Path? = System.getenv("GDB_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }?.let(Path::of)
    private val sessions = mutableListOf<Session>()
    private lateinit var directory: Path

    private fun requireToolchain(): Pair<Path, Path> {
        assumeTrue("set FPC_EXECUTABLE and GDB_EXECUTABLE to run the gdb integration tests", compiler != null && gdb != null)
        directory = Files.createTempDirectory("pascal-gdb-it")
        return compiler!! to gdb!!
    }

    @After
    fun tearDown() {
        sessions.forEach { runCatching { it.client.exit().get(15, TimeUnit.SECONDS) } }
        if (::directory.isInitialized) directory.toFile().deleteRecursively()
    }

    private fun compile(fpc: Path, name: String, source: String): Path {
        val main = directory.resolve(name)
        Files.writeString(main, source)
        val request = PascalBuildRequest(compiler = fpc, mainSource = main).apply {
            workingDirectory = directory
            debugInfo = true
        }
        val output = ExecUtil.execAndGetOutput(PascalCommandLineBuilder.commandLineFor(request), 120_000)
        assertEquals("fpc failed:\n${output.stdout}${output.stderr}", 0, output.exitCode)
        return PascalCommandLineBuilder.expectedExecutable(request)
    }

    /** One gdb on one executable, with the stops queued for the test to take in order. */
    private inner class Session(gdbPath: Path, val executable: Path) : GdbClient.Listener {
        val stops = LinkedBlockingQueue<GdbStopEvent>()
        val output = CopyOnWriteArrayList<String>()
        val handler = OSProcessHandler(GdbClient.commandLine(gdbPath, directory))
        val client = GdbClient(handler, this)

        init {
            sessions.add(this)
            client.start()
            client.ready.get(15, TimeUnit.SECONDS)
            GdbStartup.configure(client, GdbStartup.commands(executable, directory, "", ttyDevice = null))
        }

        fun send(command: String): MiRecord.Result = client.send(command).get(15, TimeUnit.SECONDS)
        fun nextStop(): GdbStopEvent = stops.poll(20, TimeUnit.SECONDS) ?: error("no stop within 20 s")

        override fun onStopped(event: GdbStopEvent) { stops.add(event) }
        override fun onRunning() = Unit
        override fun onInferiorExited(exitCode: Int?) = Unit
        override fun onGdbExited() = Unit
        override fun onInferiorOutput(text: String) { output.add(text) }
        override fun onConsoleStream(text: String) = Unit
        override fun onLogStream(text: String) = Unit
    }

    private val demo = """
        program demo;
        {${'$'}mode objfpc}{${'$'}H+}
        uses SysUtils;
        type
          TPoint = record X, Y: Integer; end;
          TAnimal = class
            Name: string;
            Legs: Integer;
            function Describe: string;
            function LegCount: Integer;
          end;
        function TAnimal.Describe: string;
        begin
          Result := Name + ' has ' + IntToStr(Legs) + ' legs';
        end;
        function TAnimal.LegCount: Integer;
        begin
          Result := Legs;
        end;
        function Sum(const Values: array of Integer): Integer;
        var I: Integer;
        begin
          Result := 0;
          for I := Low(Values) to High(Values) do
            Result := Result + Values[I];
        end;
        var
          P: TPoint;
          Numbers: array of Integer;
          Total: Integer;
          Greeting: string;
          Short: ShortString;
          Dog: TAnimal;
        begin
          P.X := 3; P.Y := 4;
          SetLength(Numbers, 3);
          Numbers[0] := 10; Numbers[1] := 20; Numbers[2] := 30;
          Greeting := 'Hello';
          Short := 'brief';
          Dog := TAnimal.Create; Dog.Name := 'Rex'; Dog.Legs := 4;
          Total := Sum(Numbers);
          WriteLn(Dog.Describe, ' total=', Total);
          Dog.Free;
        end.
    """.trimIndent()

    private val sumCallLine = demo.lines().indexOfFirst { it.contains("Total := Sum(Numbers)") } + 1
    private val resultZeroLine = demo.lines().indexOfFirst { it.trim() == "Result := 0;" } + 1

    @Test
    fun breakStepIntoUserCodeReadLocalsFinishAndRunToTheEnd() {
        val (fpc, gdbPath) = requireToolchain()
        val session = Session(gdbPath, compile(fpc, "demo.pas", demo))

        val inserted = session.send("-break-insert -f " + GdbClient.quote("${session.executable.parent.resolve("demo.pas")}:$sumCallLine"))
        val breakpoint = GdbBreakpoint.from(inserted.results.tuple("bkpt")!!)!!
        assertFalse(breakpoint.pending)
        assertEquals(sumCallLine, breakpoint.line)

        // A numeric condition goes to GDB (1.41.0), registered before the run as the plugin does. Until the
        // first stop GDB's `auto` language is that of the symbol `main` — the RTL's startup code, not Pascal —
        // so in auto mode this condition was parsed as C: `I = 1` assigned 1 and held at the first iteration,
        // where I then read 1 as well. `Result` below is the witness: 10 only at the second iteration (1.41.3).
        val loopLine = demo.lines().indexOfFirst { it.contains("Result := Result + Values[I]") } + 1
        val loop = GdbBreakpoint.from(session.send("-break-insert -f " + GdbClient.quote("${session.executable.parent.resolve("demo.pas")}:$loopLine")).results.tuple("bkpt")!!)!!
        session.send("-break-condition ${loop.number} I = 1")

        session.send("-exec-run")
        val hit = session.nextStop()
        assertEquals(GdbStopReason.BreakpointHit(breakpoint.number), hit.reason)
        assertEquals(sumCallLine, hit.frame?.line)

        val stack = session.send("-stack-list-frames --thread 1").results.list("stack")!!.tuples().map(GdbFrame::from)
        assertEquals("\$main", stack.first().function)

        // Step into: with the skips in place the first stop is inside Sum, in the user's file.
        session.send("-exec-step")
        val inSum = session.nextStop()
        assertTrue(inSum.reason.isStepStop)
        assertEquals("Sum", inSum.frame?.function?.let { f -> if (f.equals("Sum", ignoreCase = true)) "Sum" else f })
        assertEquals(session.executable.parent.resolve("demo.pas").toString(), inSum.frame?.fullName)
        assertEquals(resultZeroLine, inSum.frame?.line)

        // The conditioned loop line, registered before the run: stops once, at the second iteration.
        session.send("-exec-continue")
        assertEquals(GdbStopReason.BreakpointHit(loop.number), session.nextStop().reason)
        assertEquals("1", session.send("-data-evaluate-expression --thread 1 --frame 0 I").results.string("value"))
        assertEquals("the condition compared, it did not assign", "10", session.send("-data-evaluate-expression --thread 1 --frame 0 Result").results.string("value"))
        session.send("-break-delete ${loop.number}")

        val raw = GdbVariable.listFrom(session.send("-stack-list-variables --thread 1 --frame 0 --simple-values"))
        assertTrue("the compiler's open-array bound is in the raw list: $raw", raw.any { it.name == "\$highVALUES" })
        val visible = PascalGdbValues.visibleVariables(raw, inSum.frame?.function).map { PascalGdbValues.displayName(it.name) }
        assertEquals(listOf("Values", "Result", "I"), visible)
        assertTrue(raw.first { it.name == "Values" }.isArgument)

        session.send("-exec-finish")
        val back = session.nextStop()
        assertEquals(GdbStopReason.FunctionFinished, back.reason)
        assertEquals("\$main", back.frame?.function)

        val greeting = session.send("-data-evaluate-expression --thread 1 --frame 0 greeting").results.string("value")!!
        assertEquals("Hello", PascalGdbValues.cleanString(greeting))
        val point = session.send("-data-evaluate-expression --thread 1 --frame 0 P").results.string("value")
        assertEquals("{X = 3, Y = 4}", point)

        // A getter is callable as a free function with the object first (1.38.0) …
        val legs = session.send("-data-evaluate-expression --thread 1 --frame 0 " + GdbClient.quote("LegCount(Dog) + 1")).results.string("value")
        assertEquals("5", legs)
        // … while a routine returning a string crashes the call: unwind-on-signal turns that into an error
        // and the program is restored, so the session goes on.
        try {
            session.send("-data-evaluate-expression --thread 1 --frame 0 " + GdbClient.quote("IntToStr(3)"))
            fail("calling IntToStr from gdb must fail, not succeed")
        } catch (e: java.util.concurrent.ExecutionException) {
            assertTrue(e.cause?.message.orEmpty(), e.cause?.message.orEmpty().contains("restored"))
        }
        assertEquals("\$main", GdbFrame.from(session.send("-stack-list-frames --thread 1").results.list("stack")!!.tuples().first()).function)

        // Structured values (1.39.0): the record, the object with its ancestor flattened, the array by index.
        val values = GdbValues(session.client)
        val pointInfo = values.describe("1", 0, "P").get(15, TimeUnit.SECONDS)
        assertEquals(PascalGdbValues.Shape.RECORD, PascalGdbValues.shapeOf(pointInfo))
        assertEquals(listOf("P.X" to "3", "P.Y" to "4"), values.fields("1", 0, "P").get(15, TimeUnit.SECONDS).map { it.expression to it.value })
        val dog = values.describe("1", 0, "Dog").get(15, TimeUnit.SECONDS)
        assertEquals(PascalGdbValues.Shape.OBJECT, PascalGdbValues.shapeOf(dog))
        val dogFields = values.fields("1", 0, "Dog").get(15, TimeUnit.SECONDS)
        assertTrue(dogFields.toString(), dogFields.any { it.label == "Name" && it.expression == "Dog.Name" && PascalGdbValues.cleanString(it.value.orEmpty()) == "Rex" })
        assertTrue("the ancestor TObject is flattened, not a node: $dogFields", dogFields.none { it.label.equals("TObject", ignoreCase = true) })
        val numbers = values.describe("1", 0, "Numbers").get(15, TimeUnit.SECONDS)
        assertEquals(PascalGdbValues.Shape.ARRAY, PascalGdbValues.shapeOf(numbers))
        assertEquals(0..2, values.indicesOf(numbers))
        assertEquals(listOf("10", "20", "30"), values.elements("1", 0, "Numbers", numbers, 0, GdbValues.PAGE).get(15, TimeUnit.SECONDS).map { it.value })
        val evaluate: (String) -> java.util.concurrent.CompletableFuture<String> = { expression ->
            session.client.send("-data-evaluate-expression --thread 1 --frame 0 " + GdbClient.quote(expression)).thenApply { it.results.string("value") ?: "" }
        }
        // A string condition is decided by the plugin on the text GDB prints (1.41.0).
        assertEquals(PascalDebugConditions.Verdict(true, null), PascalDebugConditions.evaluate("Greeting = 'Hello'", evaluate).get(15, TimeUnit.SECONDS))
        assertEquals(PascalDebugConditions.Verdict(false, null), PascalDebugConditions.evaluate("(Greeting = 'x') or (Dog.Name <> 'Rex')", evaluate).get(15, TimeUnit.SECONDS))
        // A temporary breakpoint (Run to Cursor) is gone after it stops.
        val writeLine = demo.lines().indexOfFirst { it.contains("WriteLn(Dog.Describe") } + 1
        val temporary = GdbBreakpoint.from(session.send("-break-insert -t -f " + GdbClient.quote("${session.executable.parent.resolve("demo.pas")}:$writeLine")).results.tuple("bkpt")!!)!!
        session.send("-exec-continue")
        assertEquals(GdbStopReason.BreakpointHit(temporary.number), session.nextStop().reason)
        assertTrue(session.send("-break-list").results.tuple("BreakpointTable")?.list("body")?.tuples().orEmpty().none { it.int("number") == temporary.number })

        // Set Value (1.40.0): -var-assign writes in place, on a field and on an element.
        assertEquals("30", values.assign("1", 0, "P.X", "30").get(15, TimeUnit.SECONDS))
        assertEquals("99", values.assign("1", 0, "Numbers[1]", "99").get(15, TimeUnit.SECONDS))
        assertEquals("{X = 30, Y = 4}", session.send("-data-evaluate-expression --thread 1 --frame 0 P").results.string("value"))
        // A ShortString is `{...}` to a variable object and text when evaluated (the 1.39.1 regression).
        val short = values.describe("1", 0, "Short").get(15, TimeUnit.SECONDS)
        assertEquals(PascalGdbValues.Shape.STRING, PascalGdbValues.shapeOf(short))
        assertTrue(PascalGdbValues.needsEvaluation(PascalGdbValues.Shape.STRING, short))
        val shortText = session.send("-data-evaluate-expression --thread 1 --frame 0 Short").results.string("value")
        assertEquals(PascalGdbValues.Kind.Str("brief"), PascalGdbValues.summary(PascalGdbValues.Shape.STRING, short, shortText))
        // A program's variables are globals: GDB lists no locals in $main, which is why the Globals group exists.
        assertTrue(GdbVariable.listFrom(session.send("-stack-list-variables --thread 1 --frame 0 --simple-values")).isEmpty())

        session.send("-exec-continue")
        assertEquals(GdbStopReason.Exited(0), session.nextStop().reason)
        waitUntil("the program's output reaches the listener") { session.output.any { it.contains("Rex has 4 legs total=60") } }
    }

    /** A getter of another unit, and TStream's Position (in `classes`), reached in C mode by file scope (1.41.1). */
    @Test
    fun callsIntoOtherUnitsGoThroughTheCModeBracket() {
        val (fpc, gdbPath) = requireToolchain()
        Files.writeString(
            directory.resolve("uthing.pas"),
            """
            unit uthing;
            {${'$'}mode objfpc}{${'$'}H+}
            interface
            type
              TThing = class
                FCount: Integer;
                function GetDoubled: Integer;
                property Doubled: Integer read GetDoubled;
              end;
            implementation
            function TThing.GetDoubled: Integer; begin Result := FCount * 2; end;
            end.
            """.trimIndent(),
        )
        val program = """
            program xu;
            {${'$'}mode objfpc}{${'$'}H+}
            uses Classes, uthing;
            var T: TThing; Stream: TMemoryStream;
            begin
              T := TThing.Create; T.FCount := 21;
              Stream := TMemoryStream.Create; Stream.WriteByte(1); Stream.WriteByte(2); Stream.Position := 1;
              WriteLn(T.Doubled, Stream.Position);
            end.
        """.trimIndent()
        val session = Session(gdbPath, compile(fpc, "xu.pas", program))
        val line = program.lines().indexOfFirst { it.contains("WriteLn(T.Doubled") } + 1
        session.send("-break-insert -f " + GdbClient.quote("${session.executable.parent.resolve("xu.pas")}:$line"))
        session.send("-exec-run")
        assertTrue(session.nextStop().reason is GdbStopReason.BreakpointHit)

        // Plain name: GDB does not see another unit's routine from this frame.
        try {
            session.send("-data-evaluate-expression --thread 1 --frame 0 " + GdbClient.quote("GetDoubled(T)"))
            fail("GDB must not resolve a routine of another unit by name")
        } catch (e: java.util.concurrent.ExecutionException) {
            assertTrue(e.cause?.message.orEmpty(), e.cause?.message.orEmpty().contains("No symbol"))
        }
        val externals = listOf(
            GdbEvaluation.External("__ext0", "'uthing.pas'::GetDoubled(T)"),
            GdbEvaluation.External("__ext1", "'classes.pp'::GetPosition(Stream)"),
            GdbEvaluation.External("__ext2", "'classes.pp'::GetSize(Stream)"),
        )
        assertEquals("true", GdbEvaluation.evaluate(session.client, "1", 0, "(__ext0 = 42) and (__ext1 + 1 = __ext2)", externals).get(15, TimeUnit.SECONDS))
        // Pascal mode is back afterwards.
        assertEquals("true", session.send("-data-evaluate-expression --thread 1 --frame 0 " + GdbClient.quote("T.FCount = 21")).results.string("value"))
    }

    @Test
    fun theExitCodeComesBackInDecimal() {
        val (fpc, gdbPath) = requireToolchain()
        val session = Session(gdbPath, compile(fpc, "exitten.pas", "program exitten;\nbegin\n  Halt(10);\nend.\n"))
        session.send("-exec-run")
        assertEquals(GdbStopReason.Exited(10), session.nextStop().reason)
    }

    @Test
    fun aRunningLoopCanBeInterruptedAndNothingSurvivesExit() {
        val (fpc, gdbPath) = requireToolchain()
        val executable = compile(
            fpc, "loop.pas",
            "program loop;\nuses SysUtils;\nbegin\n  while True do Sleep(50);\nend.\n",
        )
        val session = Session(gdbPath, executable)
        session.send("-exec-run")
        waitUntil("the program is running") { session.client.isRunning }
        Thread.sleep(300)

        session.send("-exec-interrupt")
        val stop = session.nextStop()
        assertTrue("expected SIGINT, got ${stop.reason}", stop.reason is GdbStopReason.SignalReceived)
        assertEquals("SIGINT", (stop.reason as GdbStopReason.SignalReceived).name)

        session.client.exit().get(15, TimeUnit.SECONDS)
        waitUntil("no process of the debugged program survives") {
            ProcessHandle.allProcesses().noneMatch { it.info().command().orElse("") == executable.toString() }
        }
        assertNotNull(session.handler.exitCode)
    }

    private val raising = """
        program raising;
        {${'$'}mode objfpc}{${'$'}H+}
        uses SysUtils;
        type
          EMine = class(Exception);
          TPlain = class(TObject) Value: Integer; end;
        procedure Inner(X: Integer);
        begin
          if X > 1 then raise EMine.Create('troppo grande: ' + IntToStr(X));
        end;
        var I: Integer; P: TPlain;
        begin
          for I := 1 to 2 do
          try
            Inner(I);
          except
            on E: Exception do WriteLn('caught ', E.Message);
          end;
          try
            StrToInt('abc');
          except
            on E: Exception do WriteLn('caught ', E.Message);
          end;
          P := TPlain.Create; P.Value := 7;
          raise P;
        end.
    """.trimIndent()

    /**
     * Stop on exceptions (1.42.0): a breakpoint on `fpc_raiseexception`, the exception's class and message read
     * at the stop, the raise site as the first user frame — also when the RTL raises — and nothing but a class
     * name for an object that is no `Exception`.
     */
    @Test
    fun aRaiseStopsWithTheExceptionsClassMessageAndSite() {
        val (fpc, gdbPath) = requireToolchain()
        val session = Session(gdbPath, compile(fpc, "raising.pas", raising))
        val source = session.executable.parent.resolve("raising.pas").toString()
        val raiseLine = raising.lines().indexOfFirst { it.contains("raise EMine.Create") } + 1
        val policy = PascalStepPolicy(listOf(session.executable.parent))

        val inserted = GdbBreakpoint.from(session.send(GdbExceptions.INSERT_COMMAND).results.tuple("bkpt")!!)!!
        assertFalse("the RTL routine is found", inserted.pending)
        session.send("-exec-run")

        val first = session.nextStop()
        assertEquals(GdbStopReason.BreakpointHit(inserted.number), first.reason)
        val raised = GdbExceptions.describe(session.client, "1").get(15, TimeUnit.SECONDS)
        assertEquals("EMine", raised.className)
        assertEquals("troppo grande: 2", raised.message)
        var stack = session.send("-stack-list-frames --thread 1").results.list("stack")!!.tuples().map(GdbFrame::from)
        assertTrue("frame 0 is the RTL's raise routine", policy.shouldFinishOut(stack[0]))
        val site = stack.first { !policy.shouldFinishOut(it) }
        assertEquals(1, site.level)
        assertEquals(source, site.fullName)
        assertEquals(raiseLine, site.line)
        // The object expands like any other: its fields are the Exception's.
        val fields = GdbValues(session.client).fields("1", 0, raised.expression).get(15, TimeUnit.SECONDS)
        assertTrue(fields.toString(), fields.any { it.label.equals("FMESSAGE", ignoreCase = true) })

        session.send("-exec-continue")
        session.nextStop()
        val fromRtl = GdbExceptions.describe(session.client, "1").get(15, TimeUnit.SECONDS)
        assertEquals("EConvertError", fromRtl.className)
        assertEquals("\"abc\" is an invalid integer", fromRtl.message)
        stack = session.send("-stack-list-frames --thread 1").results.list("stack")!!.tuples().map(GdbFrame::from)
        val userSite = stack.first { !policy.shouldFinishOut(it) }
        assertTrue("the RTL frames that raised are above the user's", userSite.level > 1)
        assertEquals(source, userSite.fullName)

        session.send("-exec-continue")
        session.nextStop()
        val plain = GdbExceptions.describe(session.client, "1").get(15, TimeUnit.SECONDS)
        assertEquals("TPlain", plain.className)
        assertNull("not an Exception: no message", plain.message)
        assertEquals("^TOBJECT(${plain.address})^", plain.expression)

        session.send("-exec-continue")
        assertEquals(GdbStopReason.Exited(217), session.nextStop().reason)
    }

    private val containers = """
        program containers;
        {${'$'}mode objfpc}{${'$'}H+}
        uses SysUtils, Classes, Contnrs;
        type TThing = class Name: string; constructor Create(const N: string); end;
        constructor TThing.Create(const N: string); begin Name := N; end;
        var
          SL: TStringList; S: TStrings; OL: TObjectList; FL: TFPList; Empty: TStringList;
          D: TDateTime; C: Currency; I: Integer;
        begin
          SL := TStringList.Create; SL.Add('alpha'); SL.Add('beta'); SL.AddObject('gamma', TObject(Pointer(42)));
          S := SL;
          OL := TObjectList.Create(True); OL.Add(TThing.Create('uno')); OL.Add(TThing.Create('due'));
          FL := TFPList.Create; FL.Add(Pointer(7));
          Empty := TStringList.Create;
          D := EncodeDate(2026, 11, 3) + EncodeTime(10, 30, 15, 0);
          C := 12.3456;
          I := 1; // stop
          WriteLn(SL.Count, S.Count, OL.Count, FL.Count, Empty.Count, D, C, I);
        end.
    """.trimIndent()

    /** RTL containers as their contents, dates and currencies readable (1.44.0). */
    @Test
    fun rtlContainersAreReadAsTheirItems() {
        val (fpc, gdbPath) = requireToolchain()
        val session = Session(gdbPath, compile(fpc, "containers.pas", containers))
        val stopLine = containers.lines().indexOfFirst { it.contains("// stop") } + 1
        session.send("-break-insert -f " + GdbClient.quote("${session.executable.parent.resolve("containers.pas")}:$stopLine"))
        session.send("-exec-run")
        session.nextStop()
        val gdbContainers = GdbContainers(session.client)
        val values = GdbValues(session.client)

        val list = gdbContainers.find("1", 0, "SL", values.describe("1", 0, "SL").get(15, TimeUnit.SECONDS).type).get(15, TimeUnit.SECONDS)!!
        assertEquals(3, list.count)
        val items = gdbContainers.elements("1", 0, list, 0, 100).get(15, TimeUnit.SECONDS)
        assertEquals(listOf("alpha", "beta", "gamma"), items.map { PascalRtlContainers.stringItemText(it.value!!) })
        assertEquals("the item with an object expands", 2, items[2].numChildren)
        assertEquals(PascalGdbValues.Kind.Str("beta"), PascalGdbValues.summary(PascalGdbValues.Shape.RECORD, GdbValueInfo(items[1].value, items[1].type, items[1].numChildren), null))

        // Declared TStrings, a TStringList at run time: found through the VMT.
        val viaBase = gdbContainers.find("1", 0, "S", "TSTRINGS").get(15, TimeUnit.SECONDS)!!
        assertEquals("TSTRINGLIST", viaBase.container.className)
        assertEquals(3, viaBase.count)

        val objects = gdbContainers.find("1", 0, "OL", "TOBJECTLIST").get(15, TimeUnit.SECONDS)!!
        val things = gdbContainers.elements("1", 0, objects, 0, 100).get(15, TimeUnit.SECONDS)
        assertEquals(2, things.size)
        assertTrue(things[0].expression, things[0].expression.startsWith("^TThing("))
        val fields = values.fields("1", 0, things[1].expression).get(15, TimeUnit.SECONDS)
        assertEquals("the element's own class, ancestors flattened, no VMT pointer", listOf("Name"), fields.map { it.label })
        assertEquals("due", PascalGdbValues.cleanString(fields[0].value!!))

        val pointers = gdbContainers.find("1", 0, "FL", "TFPLIST").get(15, TimeUnit.SECONDS)!!
        assertEquals(listOf("0x7"), gdbContainers.elements("1", 0, pointers, 0, 100).get(15, TimeUnit.SECONDS).map { it.value })
        assertEquals(0, gdbContainers.find("1", 0, "Empty", "TSTRINGLIST").get(15, TimeUnit.SECONDS)!!.count)

        val date = values.describe("1", 0, "D").get(15, TimeUnit.SECONDS)
        assertEquals(PascalGdbValues.Kind.Plain("2026-11-03 10:30:15", "TDATETIME"), PascalGdbValues.classify(date.type, date.value!!))
        val currency = values.describe("1", 0, "C").get(15, TimeUnit.SECONDS)
        assertEquals(PascalGdbValues.Kind.Number("12.3456"), PascalGdbValues.classify(currency.type, currency.value!!))
    }

    private fun waitUntil(what: String, condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 10_000
        while (!condition()) {
            if (System.currentTimeMillis() > deadline) throw AssertionError("timed out waiting until $what")
            Thread.sleep(50)
        }
    }
}
