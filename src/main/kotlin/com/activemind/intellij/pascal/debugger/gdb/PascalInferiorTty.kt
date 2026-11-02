package com.activemind.intellij.pascal.debugger.gdb

import com.intellij.execution.configurations.PtyCommandLine
import com.intellij.execution.process.KillableProcessHandler
import com.intellij.execution.process.ProcessEvent
import com.intellij.execution.process.ProcessListener
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.openapi.util.Key
import java.nio.file.Path
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/**
 * A pseudo-terminal of the debugged program's own (1.37.0; ADR-0003).
 *
 * GDB runs on pipes, as an MI client must. Left to itself the inferior would inherit them: its output
 * would be block-buffered and arrive at exit, and its `ReadLn` would read the MI command stream. So the
 * program gets a pty of its own, and GDB is told with `-inferior-tty-set` before `-exec-run`. Measured:
 * output arrives line by line as it is written, and what is typed in the console reaches `ReadLn`.
 *
 * The pty is obtained by starting a tiny holder under [PtyCommandLine] — `tty` prints the device, then
 * `sleep` keeps it open without reading from it — and the holder's handler is what the debug console is
 * attached to: its output is the program's output, and console input is the program's input. Closing the
 * holder closes the pty. On Windows there is no pty of this kind; [open] returns null and the caller
 * falls back to shared pipes, saying so once.
 */
class PascalInferiorTty private constructor(
    val handler: KillableProcessHandler,
    val devicePath: String,
) {
    fun close() {
        if (!handler.isProcessTerminated) handler.destroyProcess()
    }

    companion object {
        private const val HOLDER_SCRIPT = "tty; exec sleep 2147483647"
        private val DEVICE = Regex("""^/dev/(pts/\d+|tty\w+)$""")
        private const val DEVICE_TIMEOUT_SECONDS = 5L

        /**
         * Never on the EDT: waits up to five seconds for the device name. Null when no pty can be made, or
         * when the holder did not print one (`not a tty`, a stripped environment).
         */
        fun open(workingDirectory: Path): PascalInferiorTty? {
            if (System.getProperty("os.name").orEmpty().startsWith("Windows")) return null
            // Console mode: the holder does not take the pty as its controlling terminal, so GDB's child can —
            // otherwise it fails with EPERM and prints "warning: GDB: Failed to set controlling terminal" on
            // the program's terminal, which was the console's first line (1.40.2). Output and ReadLn input
            // are unaffected (PascalDebugLauncherTest).
            val commandLine = PtyCommandLine(listOf("/bin/sh", "-c", HOLDER_SCRIPT))
                .withConsoleMode(true)
                .withWorkingDirectory(workingDirectory)
            val handler = runCatching {
                KillableProcessHandler(commandLine).also { it.setShouldKillProcessSoftly(false) }
            }.getOrNull() ?: return null

            val device = CompletableFuture<String>()
            val collected = StringBuilder()
            val listener = object : ProcessListener {
                override fun onTextAvailable(event: ProcessEvent, outputType: Key<*>) {
                    if (device.isDone || outputType !== ProcessOutputTypes.STDOUT) return
                    collected.append(event.text)
                    val newline = collected.indexOf("\n")
                    if (newline >= 0) {
                        device.complete(collected.substring(0, newline).trim())
                        handler.removeProcessListener(this)
                    }
                }

                override fun processTerminated(event: ProcessEvent) {
                    device.completeExceptionally(IllegalStateException("the pty holder exited"))
                }
            }
            handler.addProcessListener(listener)
            handler.startNotify()

            val name = runCatching { device.get(DEVICE_TIMEOUT_SECONDS, TimeUnit.SECONDS) }.getOrNull()
            if (name == null || !DEVICE.matches(name)) {
                handler.destroyProcess()
                return null
            }
            return PascalInferiorTty(handler, name)
        }
    }
}
