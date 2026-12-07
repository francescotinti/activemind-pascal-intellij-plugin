# ADR-0004 — PasBuild is a second build system and Blaise a second compiler, behind two seams

- **Status:** Accepted
- **Date:** 2026-12-07 (decided with the project owner; shipped together as 1.47.0; 1.45.0 and 1.46.0 were working names of the first two phases, never published)
- **Context of decision:** the owner asked for support of [PasBuild](https://github.com/graemeg/pasbuild)
  (a Maven-like build tool for Pascal, BSD-3-Clause) and of [Blaise](https://github.com/graemeg/blaise)
  (an Object Pascal compiler alternative to FPC, Apache-2.0 with a runtime exception).
- **Relates to:** `CLAUDE.md` §0.1 (who is the authority on what compiles), §27.4 (nothing runs on open),
  0-bis 3, 4 and 14; ADR-0002 (the file's own configuration); ADR-0003 (decisions below the adapters);
  `docs/ROADMAP.md` "PasBuild and Blaise".

## Context

Until 1.44.1 the plugin knew one compiler and two ways of building: fpc directly and `lazbuild`. Nothing
abstracted either: `PascalCommandLineBuilder`, `PascalProgramBuild` and `LazbuildCommandLineBuilder` are
parallel concrete objects, the settings fields are named `fpc*`, the predefined symbols are fpc's, and the
debugger's knowledge of the runtime (VMT layout, `FPC_RAISEEXCEPTION`, the DWARF spelling of strings) was
measured on fpc 3.2.3 only.

Measured on this machine before any code was written (PasBuild 1.11.1 and Blaise 0.16.2 release binaries,
fpc 3.2.3):

1. **`pasbuild resolve` prints the whole resolved build as JSON without compiling**: project type, active
   and available profiles, the compiler and its full command line, defines, unit and include paths
   (relative to `projectDir`), `directories.source`/`testSource`, `output.executable`, and for an aggregator
   a `modules` array with the same data per module plus `buildOrder`. A module dependency carries its
   `sourceDir`.
2. **A library module leaves a `target/bootstrap_program.pas`** naming every unit, and `target/` receives
   copies of the resources. Left in the content, those are duplicate declarations in the indices.
3. **PasBuild prefixes compiler lines** (`[ERROR] Helper.pas(8,17) Error: …`) and fpc names the file
   **without its directory**; with `-v` the lines are fpc's own, unprefixed, still without a directory. The
   full log is in `target/pasbuild-status/compile/compiler.log`, the inputs in `inputUnits.lst`.
4. **PasBuild has no command-line option that adds a compiler flag**; flags come from `project.xml`
   profiles only (`-p debug`).
5. **The plugin's resolution does not read unit paths**: it searches `allScope`, that is content roots and
   libraries. A Lazarus import that added a unit path outside the content changed the compiler's command
   line and nothing else.
6. **Blaise is a different dialect, not only a different executable**: no `{$mode}`, no `with`, 0-based
   UTF-8 strings, `Int`/`UInt`/`Float64`, lambdas, `'''` text blocks, block-scoped `var`, `static` sections.
   Its command line is long options (`--source`, `--output`, `--unit-path`, `--unit-cache`, `--define`,
   `--target os-cpu`); its version is the first line of `--help` (`Blaise Compiler v0.16.2`); its library
   sources are named by a `blaise.cfg` beside the binary (`rtl-src=`, `unit-path=`) and listed by
   `--print-unit-paths`; it predefines `BLAISE`, an OS family and a CPU, none of fpc's `FPC*`/`VER*`.
7. **Blaise diagnostics**: `Parse error: … at line N col M in <file>` and `Semantic error: … at line N col M
   in <unit>` — the semantic ones name the **unit or program**, not the file — or, with
   `--diagnostics=json`, one object per line with `severity`, `kind`, `message`, `line`, `col` and `file`
   or `unit`.
8. **Blaise's debug information is OPDF**, read by its own debugger `pdr` (with a DAP server, `pdr-dap`,
   shipped in the release archive). DWARF is not what it emits by default, and nothing of what the GDB
   engine knows about fpc's runtime applies.

## Decision

- **Two seams, introduced in this order.** *Who builds* (`run/PascalProgramBuilder`: fpc directly, or
  PasBuild) comes first, with the compiler the plugin already supports; *which compiler*
  (`toolchain/PascalCompilerDriver`: FPC, Blaise) comes second, as a behaviour-preserving refactoring
  followed by the Blaise driver. Each seam is a plain interface with the decisions in a platform-free
  implementation; no extension point is declared for either.
- **`project.xml` is read by the plugin, `pasbuild resolve` refines it.** The hardened XML reader gives the
  modules, the source and test directories, the profiles and the declared compilers with no process at all;
  `pasbuild resolve` runs only inside the explicit Import/Reload action, when the executable is configured
  or on the PATH, and replaces the estimates with PasBuild's own answer.
- **Import is explicit, never on open** (§27.4). A notification on `project.xml` offers it; opening a
  project parses nothing and runs nothing.
- **Import produces roots, not only settings**: per PasBuild module a source root, a test root and an
  **excluded `target/`**. Dependency sources outside the project are a synthetic library.
- **One IDE module for the whole reactor.** Resolution is not module-scoped, so one module with several
  source roots answers every question the plugin asks today. Two PasBuild modules declaring the same unit
  name are ambiguous: a known limit.
- **What an import contributed is recorded**, so a Reload removes the previous contribution and adds the
  new one without touching what the user configured by hand.
- **Debugging a PasBuild project needs a profile with `-g -gw3 -O-`** (default name `debug`). Without it
  the debugger refuses and says what to add to `project.xml`; the decision is in the builder (ADR-0003).
- **The persisted `fpc*` settings are not renamed.** Blaise gets fields of its own and a `compilerKind`
  whose default is `fpc`: an existing project changes nothing.
- **Blaise arrives as a toolchain first, as a dialect second.** The first Blaise release builds, runs,
  reports diagnostics, attaches the Blaise RTL and standard library and evaluates conditionals with
  Blaise's symbols, with the FPC grammar: constructs only Blaise has are syntax errors until the dialect
  phase, which starts from a corpus measurement over the Blaise sources and uses `blaise --check` as the
  authority fpc is for the FPC grammar.
- **Debugging a Blaise program is out of scope**: the debug runner refuses with the reason. `pdr-dap` is
  a roadmap entry, not a promise.
- **The authority on what compiles is the project's compiler**, FPC or Blaise; the rule that the plugin
  never runs it for inspections, hover or completion is unchanged.

## Consequences

- `CLAUDE.md` §0.1, §2.1 and §27.4 name PasBuild and Blaise; `docs/SCOPE.md` §1.1, §3.1 and §3.2 list them.
- Supported minimums: Blaise 0.16.0 (what PasBuild 1.11 itself requires); PasBuild's is fixed when the
  first slice ships, from the oldest release whose `resolve` output the reader accepts.
- A compile error in a PasBuild build is linked by **file name**, resolved among the module's source
  roots, because neither PasBuild nor fpc prints the directory.
- External FPC dependencies installed in `~/.pasbuild/repository` are compiled units; where no source
  directory comes with them, their names stay unresolved in the editor although the build succeeds.
- The opt-in integration suite gains `PASBUILD_EXECUTABLE` and `BLAISE_EXECUTABLE`; neither tool is needed
  by the default test run.
- The dialect phase will need its own ADR where a Blaise construct conflicts with fpc's lexing (`'''`).

## As built — where the work departed from the plan

Kept current while the three phases are delivered: one line per departure, with the reason. What was done
and measured, commit by commit, is in `docs/HISTORY.md` (2026-12-07 onwards); this list is only the places
where the result is **not** what the plan or the Decision above said.

**Phase A — PasBuild with FPC (released in 1.47.0; planned as 1.45.0)**

| Planned | Built | Why |
|---|---|---|
| A `PascalProgramBuilder` interface with `FpcDirectBuilder` and `PasBuildProgramBuilder` behind it | `PascalProgramBuild.build` dispatches on the configuration; `PasBuildProgramBuilder` is an object | two builders do not need an interface; Run and Debug still share one entry point |
| Run configuration option `buildTool` (an enum) | `buildWithPasBuild` (a boolean) and `pasBuildDebugProfile` | two values, and a persisted boolean defaults to "unchanged" for every existing configuration |
| `pasbuild resolve [-p …] [-m …]` | always `--offline`, never `-m`; run **after** the import dialog is confirmed | §27.4: an import must not download; the answer depends on the profiles chosen in the dialog. The applied plan can therefore differ from the one shown — said beside the checkbox and in the closing notification. *Open for the owner's review* (alternative: an "Ask PasBuild" button inside the dialog) |
| Console links through `PascalConsoleFilter` | a `PasBuildConsoleFilter` of its own | through PasBuild the compiler names a file without its directory; it has to be looked up by name, and two files of that name get no link |
| A version probe in *Test toolchain* | it reports, and calls an older PasBuild "untested" instead of refusing it (after 1.47.0 the minimum was measured, 1.10.0, and an older one is said to be too old) | nobody measured where `resolve` first appeared; the minimum of `CLAUDE.md` §2.1 is still the owner's to fix |
| — | `fix(project)`: `PascalLibraryRoots.refresh()` compared roots computed after the setting was written and fired nothing (`fca7bd0`) | a pre-existing defect found by the dependency-library test; the Free Pascal sources took effect only at the next project open |
| — | `PasBuildScaffold.nameFor` sanitises the project name | PasBuild refuses a name with spaces; found by the integration test |

**Phase B — Blaise as a toolchain (released in 1.47.0; planned as 1.46.0)**

| Planned | Built | Why |
|---|---|---|
| `extraArguments` passed only when they start with `--` | all of them passed, in order; `-dX`, `-Fu`, `-Fl`, `-FU` respelled; anything else as written, for Blaise to refuse by name | **owner's instruction, 2026-12-07**: nothing the settings carry is dropped silently. A debug build likewise asks for `--debug-opdf` |
| — | `RuntimeConfigurationWarning` when include paths are set under Blaise | Blaise has no include files (measured: `{$I x.inc}` compiles as a comment), so they cannot be passed — and that must be said |
| `PascalToolchainState.blaiseSourceDirectory` | not added | the compiler itself needs `blaise.cfg` to be right; a second place to say it could only disagree |
| Library roots from `blaise.cfg`, **or** `blaise --print-unit-paths` from the Test button | `blaise.cfg` only; `--print-unit-paths` is the oracle of a differential test | one source, and no process for something a file answers. `~/.blaise.cfg` and `$BLAISE_RTL_SRC` are not read |
| unit → file through `PascalUnitResolver` | the unit index, then the main source when its `program` header carries the name | Blaise names the *program* too, and no unit index holds programs |
| "check whether `stubVersion` needs a bump" | not bumped | for a Free Pascal project the stubs are the same function of the same inputs; a change of compiler goes through `configurationChanged()` |
| The import **proposes** `compilerKind` | the import **sets** it, after showing it in the summary; a `project.xml` that declares none changes nothing | PasBuild refuses a compiler the project does not declare (measured), so the editor has to follow |
| PasBuild run configurations pass `--compiler` | so do *Build with PasBuild* and `resolve`, **for Free Pascal too** when an fpc executable is configured | the editor and the build must be about the same binary whichever compiler it is. This changes phase A's behaviour for a project with an fpc path set |
| — | `BlaiseDiagnostics.parseText` and a unit link in the PasBuild console | through PasBuild, Blaise's errors arrive as prose, not JSON (measured) |
| Driver: probe, arguments, executable, messages, library roots, symbols, implicit units, debug support | also `describe`, `definesIn`, `settingsWithoutEffect` | each is a question that had an fpc-only answer written at a call site |

**Phase C — the Blaise dialect (released in 1.47.0)**

One departure covers all three: **the plan was three releases, the owner chose one** (2026-12-07). The phases
are consecutive commits of one branch and only the final state passed the gate, so one artefact is what was
actually verified.

| Planned | Built | Why |
|---|---|---|
| Blaise's constructs added to the grammar, "an ADR where a construct conflicts with fpc's lexing" | **nothing is added for every file**: each form is behind a dialect guard and a file is read in the dialect of its project's compiler (ADR-0005) | **owner's correction, 2026-12-07** — the first lexer rules were being written for all files; a Free Pascal project would have accepted what fpc refuses. Reverted and redone |
| Only additions | the guard also works the other way: what Blaise 0.16.2 refuses (`with`, `goto`, helpers, variant records, `+=`…) is refused in a Blaise project, and the words Blaise does not reserve are names there | the same mistake seen from the other side, raised to the owner while the work ran; without it `Exports: TDictionary<…>` in Blaise's own linker could not parse |
| — | `PascalCompilerDriver.dialect` and `.builtins`; `PascalDefinesSettings.dialect()` | the dialect and the compiler-provided names are two more questions with a per-compiler answer; the builtin table was Free Pascal's for everyone |
| — | three Free Pascal fixes, each its own commit: an `asm … end` routine body (`b4b6670`), `E = class(TObject);` (`050a970`), `file of T` (`1738b7a`); and the name of a generic method implementation (in `6cdafc6`) | found by reading Blaise's sources and by the two-way tests; they are fpc's syntax, not dialect, so they are for every file |
| `corpusTest` over the Blaise sources | `PASCAL_CORPUS_COMPILER=blaise` on the same task, and the fpcsrc numbers compared after every step | the invariant "Free Pascal identical" needs both corpora measured each time |
| Builtin names "ideally from the compiler" | a measured static list, with an opt-in differential against the real compiler | Blaise has no command that prints its symbol table; the differential (both directions) is what keeps the list honest |
| — | quick-documentation cards for intrinsics are not shown under Blaise | the texts describe Free Pascal's routines |

Not done in phase C, declared: a lambda's untyped parameter has no type; no documentation cards for Blaise's
intrinsics. (A global `operator`, a call without `()` and the primitive types in expression typing were on
this list at the first gate and were done afterwards: see HISTORY, «Seguito, stesso giorno».)

## Alternatives considered

- **The External System API** (as Gradle and Maven use). Rejected for now: it brings a tool window and
  auto-reload, and with them a much larger API surface to verify on three platform builds, for a model the
  plugin does not need — one module, a few roots. Revisit if per-module resolution is ever wanted.
- **Only `pasbuild resolve`, no XML reader.** Rejected: the editor would know nothing about a project
  until PasBuild is installed, and a process would have to run before anything is offered.
- **One IDE module per PasBuild module.** Rejected for the first slice: no feature reads module
  boundaries, and it multiplies the cases of 0-bis 3 and 4.
- **Renaming the settings to compiler-neutral names.** Rejected: a migration of persisted state for no
  user-visible gain.
- **Trying GDB on a Blaise binary.** Not pursued: the engine's value is what it knows about fpc's runtime,
  and none of it transfers.
