# ADR-0003 — The debugger is an in-process GDB/MI client, and the program gets a terminal of its own

- **Status:** Accepted
- **Date:** 2026-11-02 (decided with the project owner; shipped in 1.37.0)
- **Context of decision:** Milestone 12 of `docs/SPEC.md` (§19), with its preconditions met — build, run,
  source mapping, toolchain configuration — and the owner's reason for wanting it: following the execution
  line by line to find errors that are not crashes.
- **Relates to:** `docs/ROADMAP.md` "The debugger"; `CLAUDE.md` §0-bis rule 5 (API status) and §27.1 (process
  arguments); `docs/VERIFICATION.md` §4.

## Context

An IntelliJ debugger is an `XDebugProcess` fed by something that knows the running program. For a Free
Pascal executable on Linux that something is GDB, which reads the DWARF 3 fpc emits with `-g -gw3` in its
own Pascal mode: frames with file and line, records and classes with their fields, `ANSISTRING` as a type.
Measured on this machine (GDB 18.1, fpc 3.2.3) before any code was written: breakpoints, stepping,
`-exec-interrupt`, locals with types, expressions case-insensitively, all work out of the box.

The platform does not bundle a GDB client (CLion's is not in IntelliJ IDEA), and the XDebugger API is
public and non-deprecated in the members a plugin needs, with one trap: `XDebuggerManager.startSession`
is deprecated in a way a search for `ApiStatus` annotations does not see (`Deprecated: true` is an
attribute). Four facts shaped the design:

1. GDB/MI on pipes is strictly sequential — one command, one answer, asynchronous `*stopped` records in
   between — and only `-exec-interrupt`, `-break-*` and `-gdb-exit` are accepted while the program runs.
2. A program that inherits GDB's pipes has block-buffered output (it all arrives at exit) and reads its
   `ReadLn` from the MI command stream. With `-inferior-tty-set` on a pseudo-terminal of its own, output is
   live and typed input reaches the program.
3. A step into user code first stops in the RTL's helpers (`fpc_pushexceptaddr`, `fpc_dynarray_high`, the
   string routines), whose DWARF names the distribution's build path — a file that does not exist here.
4. The owner wants *step into* to stay in the project's code, as Lazarus does by default.

## Decision

- **A GDB/MI client of our own**, in two platform-free packages: `debugger/mi` (the value grammar and a
  recursive-descent line parser) and `debugger/gdb` (the client, the models, the value cleaning, the step
  policy, the pty). No library, no Debug Adapter Protocol, no external adapter process: the protocol is
  six productions and a dozen commands, and the engine has to be testable without the IDE. The client
  owns one thread that holds the queue — one command in flight, numbered tokens, `^error` as an
  exception — over any `ProcessHandler`, which is what lets a `FakeGdb` replay recorded transcripts in the
  unit tests and the real gdb drive the opt-in integration test.
- **The program runs on a pseudo-terminal of its own.** A holder process (`/bin/sh -c 'tty; exec sleep …'`)
  under `PtyCommandLine` provides it; GDB is told with `-inferior-tty-set` before `-exec-run`; the holder's
  handler is what the debug console is attached to, so console output and input are the program's. Without
  a pty (Windows, a bare container) the session still runs on shared pipes and says so once.
- **Step into only the project's code.** Two `skip -rfu ^fpc_`/`^FPC_` at startup, and after any stop
  caused by a step, a frame whose file is not a project file on disk — under the project, the program's
  directory, the unit or include paths — is stepped out of with `-exec-finish`, at most eight times.
- **`startup-with-shell off`**: GDB splits the program's arguments itself. No shell is involved anywhere, the
  same rule as Run (§27.1). `-nx` keeps a user's `.gdbinit` from changing the protocol under us.
- **Stateless frame addressing**: every per-frame command carries `--thread` and `--frame`; nothing is ever
  selected in GDB, so the Variables view of a lower frame cannot desynchronise the stepping context.
- **The debug build appends `-g -gw3 -O-` after the user's extra arguments**: fpc keeps the last of two
  conflicting flags, and a project set up with `-O2` must still debug with every local visible. Same output
  directories as Run; switching executors recompiles.
- **`newSessionBuilder`** for the session, never `startSession(env, starter)`.

## Consequences

- Linux x86_64 only in this slice; macOS (LLDB) and Windows (Lazarus' gdb) are later slices and will
  reuse everything above the process handler.
- Records, classes and arrays are shown as GDB prints them; their fields expand in the next slice through
  `-var-create`/`-var-list-children`, which the client already supports in principle (one command, one
  answer).
- Properties (`List.Count`) and intrinsics (`Length(S)`) cannot be evaluated: they are not in the DWARF.
  This is a limit of the debug information, documented in the CHANGELOG, not a bug to fix.
- A breakpoint on a line without code is placed by GDB on the next line with code and reported in the
  marker's tooltip; moving the marker is a later slice.
- `FakeGdb` is the unit of regression for the protocol: any new MI shape goes into `MiParserTest` and a
  replayed transcript before it goes into the client.
- The release gate gains an opt-in integration test against the real gdb (`GDB_EXECUTABLE`), in the same
  Gradle task as the fpc differential tests. What stays manual, per release, is the `runIde` checklist in
  `docs/HISTORY.md`: gutter, Frames, Variables, console input, Stop.

## Updates (1.38.0–1.43.0)

The consequences above describe the first slice; the body is kept as written. What later slices changed:

- 1.39.0: records, classes and arrays expand through variable objects that live one question each
  (`GdbValues`); arrays are paged by index, never listed. 1.40.0: Set Value on scalars; the breakpoint marker
  moves to the line GDB chose (`PascalBreakpointHandler.relocate`).
- 1.38.0: properties are evaluated by the PSI rewriter (`PascalDebugExpressions`: a trivial getter becomes its
  field, a getter with logic a call). 1.41.1: routines of other units are reached by file scope in GDB's C mode
  (`GdbEvaluation`); 1.41.2: routines of library files are never called. Intrinsics (`Length`) and indexed
  properties remain unevaluable — still a limit of the debug information.
- 1.41.0: conditions, log and temporary breakpoints, Run to Cursor. 1.41.3: GDB's language is pinned to
  Pascal at startup; in `auto` every condition registered before the run was parsed as C.
- 1.42.0: stop on exceptions through a breakpoint on `fpc_raiseexception`. 1.43.0: the expression fields are
  code fragments resolved in the frame's scope.
- The integration test has five cases (conditions, C-mode calls, exceptions among them); run the task with
  `--rerun`, or Gradle reports the previous result.

