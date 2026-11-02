package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.GdbStopEvent
import com.activemind.intellij.pascal.debugger.gdb.GdbStopReason
import com.activemind.intellij.pascal.run.PascalBuiltProgram
import com.activemind.intellij.pascal.toolchain.PascalBuildRequest
import com.activemind.intellij.pascal.toolchain.PascalCommandLineBuilder
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.util.Key
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The launcher end to end, minus the UI (1.40.1): the program's `WriteLn` lines must reach whoever listens
 * to the console handler the debug process hands the platform. Opt-in, like the gdb integration test:
 * needs `FPC_EXECUTABLE` and `GDB_EXECUTABLE`, and runs on the platform because the pty holder's
 * `KillableProcessHandler` needs the application.
 */
class PascalDebugLauncherTest : BasePlatformTestCase() {

    fun testTheProgramsOutputReachesTheConsoleHandler() {
        val fpc = System.getenv("FPC_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }?.let(Path::of) ?: return
        val gdb = System.getenv("GDB_EXECUTABLE")?.trim()?.takeIf { it.isNotEmpty() }?.let(Path::of) ?: return
        val directory = Files.createTempDirectory("pascal-launcher")
        try {
            val main = directory.resolve("hello.pas")
            Files.writeString(main, "program hello;\nbegin\n  WriteLn('Hello from the program');\n  WriteLn('Second line');\nend.\n")
            val request = PascalBuildRequest(compiler = fpc, mainSource = main).apply { workingDirectory = directory; debugInfo = true }
            val output = ExecUtil.execAndGetOutput(PascalCommandLineBuilder.commandLineFor(request), 120_000)
            assertEquals(output.stdout + output.stderr, 0, output.exitCode)
            val program = PascalBuiltProgram(PascalCommandLineBuilder.expectedExecutable(request), directory, "")

            val launch = PascalDebugLauncher.launch(project, gdb, program)
            try {
                assertNotNull("a pty is expected on this machine", launch.tty)
                val console = StringBuilder()
                val seen = CountDownLatch(1)
                launch.consoleHandler.addProcessListener(object : ProcessListener {
                    override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                        synchronized(console) { console.append(event.text) }
                        if (console.contains("Second line")) seen.countDown()
                    }
                })
                val exited = CountDownLatch(1)
                launch.relay.attach(object : GdbClient.Listener {
                    override fun onStopped(event: GdbStopEvent) { if (event.reason is GdbStopReason.Exited) exited.countDown() }
                    override fun onRunning() = Unit
                    override fun onInferiorExited(exitCode: Int?) = Unit
                    override fun onGdbExited() = Unit
                    override fun onInferiorOutput(text: String) = Unit
                    override fun onConsoleStream(text: String) = Unit
                    override fun onLogStream(text: String) = Unit
                })
                launch.client.send("-exec-run").get(15, TimeUnit.SECONDS)
                assertTrue("the program did not exit", exited.await(20, TimeUnit.SECONDS))
                assertTrue("the console handler never saw the program's lines; got '$console'", seen.await(5, TimeUnit.SECONDS))
                assertTrue(console.contains("Hello from the program"))
            } finally {
                launch.client.exit().get(15, TimeUnit.SECONDS)
                launch.tty?.close()
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
