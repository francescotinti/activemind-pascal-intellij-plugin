package com.activemind.intellij.pascal.debugger.gdb

import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessOutputTypes
import java.io.OutputStream
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors

/**
 * A GDB that replays recorded MI transcripts (1.37.0).
 *
 * The client writes `token-command`; the fake strips the token, records the command, finds the first
 * script entry whose pattern matches, and replays its lines on a thread of its own — the way the real
 * handler delivers output — with the token put back in front of every `^` line, followed by the prompt.
 * Commands with no script entry get `^done`. [emit] injects asynchronous records (`*stopped`, …) at any
 * time; [terminate] ends the process.
 */
class FakeGdb : ProcessHandler() {

    private val script = LinkedHashMap<Regex, List<String>>()
    private val replayer = Executors.newSingleThreadExecutor { Thread(it, "FakeGdb").apply { isDaemon = true } }
    private val lineBuffer = StringBuilder()

    /** Every command received, in order, without its token. */
    val commands = CopyOnWriteArrayList<String>()

    fun on(pattern: String, vararg lines: String) {
        script[Regex(pattern)] = lines.toList()
    }

    fun emit(vararg lines: String) {
        replayer.execute { lines.forEach { notifyTextAvailable(it + "\n", ProcessOutputTypes.STDOUT) } }
    }

    fun prompt() = emit("(gdb) ")

    /** Text without a newline, to exercise the client's line reassembly. */
    fun emitRaw(text: String) {
        replayer.execute { notifyTextAvailable(text, ProcessOutputTypes.STDOUT) }
    }

    fun terminate(exitCode: Int = 0) {
        replayer.execute { notifyProcessTerminated(exitCode) }
    }

    override fun getProcessInput(): OutputStream = object : OutputStream() {
        override fun write(b: Int) {
            val c = b.toChar()
            if (c == '\n') {
                val line = lineBuffer.toString()
                lineBuffer.setLength(0)
                handle(line)
            } else {
                lineBuffer.append(c)
            }
        }
    }

    private fun handle(line: String) {
        val token = line.takeWhile { it.isDigit() }
        val command = line.substring(token.length)
        commands.add(command)
        val lines = script.entries.firstOrNull { it.key.matches(command) }?.value
            ?: if (command == "-gdb-exit") listOf("^exit") else listOf("^done")
        replayer.execute {
            for (replayed in lines) {
                val withToken = if (replayed.startsWith("^")) token + replayed else replayed
                notifyTextAvailable(withToken + "\n", ProcessOutputTypes.STDOUT)
            }
            notifyTextAvailable("(gdb) \n", ProcessOutputTypes.STDOUT)
            // The real gdb exits on -gdb-exit; so does the fake, or every test would wait out the grace period.
            if (command == "-gdb-exit" && !isProcessTerminated) notifyProcessTerminated(0)
        }
    }

    override fun destroyProcessImpl() {
        notifyProcessTerminated(137)
    }

    override fun detachProcessImpl() {
        notifyProcessDetached()
    }

    override fun detachIsDefault(): Boolean = false
}
