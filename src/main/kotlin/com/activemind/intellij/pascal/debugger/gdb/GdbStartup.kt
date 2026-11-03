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
 * 3-bis. `unwind-on-signal on` — a crash inside a function Evaluate called is reported and undone;
 * 4. `debuginfod enabled off` — Fedora's gdb would otherwise ask; a gdb built without it says `^error`,
 *    which is why this one is optional;
 * 4-bis. `language pascal` — pinned, never `auto`: in auto mode GDB is "currently c" until the program first
 *    stops, and a condition registered before the run — as every breakpoint of the session is — runs with C
 *    semantics: `Pos = 3` assigns and holds on every hit (1.41.3). It must precede every `-break-condition`;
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
        // A function called from Evaluate that crashes — IntToStr and every routine returning a managed type
        // does, GDB knows nothing of fpc's hidden result parameter — becomes a plain ^error with the program
        // restored to where it was, instead of a session left inside the dead call (1.38.0, measured).
        add(Command("-gdb-set unwind-on-signal on"))
        // GDB styles its messages with ANSI escapes even on the MI channel (seen in an ^error's msg); the
        // user reads them in a balloon, not a terminal.
        add(Command("-gdb-set style enabled off", required = false))
        // Summaries of arrays and strings are truncated by GDB with `...` past this many elements; the
        // children of an array are paged by the plugin regardless (1.39.0).
        add(Command("-gdb-set print elements 200", required = false))
        // Symbol lookup without case: a routine of another unit is reached as `'unit.pp'::Name(obj)` in C
        // language mode, where the case would otherwise have to match the DWARF's (upper for the RTL, as
        // written for the user's units). Pascal mode never cared (1.41.1).
        add(Command("-gdb-set case-sensitive off", required = false))
        // Manual Pascal mode, required. In `auto` GDB's language is `main`'s — the RTL's startup code, so
        // "currently c" — until the program first stops, and only then "currently pascal". The platform
        // registers every breakpoint before `-exec-run`: a condition registered then ran with C semantics,
        // `I = 1` was `I := 1`, true on the first hit — with I reading 1 afterwards, which is why nothing
        // noticed until a loop over a stream stopped on every record with the position "stuck" at 3
        // (1.41.3). Measured on GDB 18.1: the same conditions registered under manual `pascal` compare, and
        // switching to manual after the registration does not repair them. `GdbEvaluation` restores this
        // mode, not auto, after its C-language bracket.
        add(Command("-gdb-set language pascal"))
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
