package com.activemind.intellij.pascal.debugger.gdb

import java.nio.file.Path
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import java.util.concurrent.TimeoutException

/**
 * What GDB is told before the program runs (1.37.0; ADR-0003). One list, used by the launcher and by the
 * integration test, so what is tested is what ships.
 *
 * In order:
 * 1. `confirm off` — `-gdb-exit` must kill the inferior without a question nobody can answer;
 * 2. `mi-async on` — `-exec-interrupt` and `-break-*` while the program runs;
 * 3. `startup-with-shell off` — GDB splits `-exec-arguments` itself: no shell, no expansion, the same
 *    "split, never interpret" rule as Run (CLAUDE.md §27.1);
 * 4. `debuginfod enabled off` — Fedora's gdb would otherwise ask; a gdb built without it says `^error`,
 *    which is why this one is optional;
 * 5. two `skip`s for the RTL's helpers (`fpc_…`), so a step into user code does not stop in them;
 * 6. the executable, the working directory, the arguments, and the program's own terminal when there is one.
 */
object GdbStartup {

    data class Command(val text: String, val required: Boolean = true)

    fun commands(
        executable: Path,
        workingDirectory: Path,
        programArguments: String,
        ttyDevice: String?,
    ): List<Command> = buildList {
        add(Command("-gdb-set confirm off"))
        add(Command("-gdb-set mi-async on"))
        add(Command("-gdb-set startup-with-shell off"))
        add(Command("-gdb-set debuginfod enabled off", required = false))
        add(Command("""-interpreter-exec console "skip -rfu ^fpc_""""))
        add(Command("""-interpreter-exec console "skip -rfu ^FPC_""""))
        add(Command("-file-exec-and-symbols " + GdbClient.quote(executable.toString())))
        add(Command("-environment-cd " + GdbClient.quote(workingDirectory.toString())))
        programArguments.trim().takeIf { it.isNotEmpty() }?.let { add(Command("-exec-arguments $it")) }
        ttyDevice?.let { add(Command("-inferior-tty-set $it")) }
    }

    /**
     * Sends the commands one after the other, waiting for each. Blocking: never on the EDT. A required
     * command that fails raises its [GdbException]; a missing answer raises [TimeoutException].
     */
    @Throws(GdbException::class, TimeoutException::class)
    fun configure(client: GdbClient, commands: List<Command>, timeoutSeconds: Long = 10) {
        for (command in commands) {
            try {
                client.send(command.text).get(timeoutSeconds, TimeUnit.SECONDS)
            } catch (e: ExecutionException) {
                val cause = e.cause
                if (command.required) throw (cause as? GdbException) ?: GdbException(cause?.message ?: "gdb failed")
            }
        }
    }
}
