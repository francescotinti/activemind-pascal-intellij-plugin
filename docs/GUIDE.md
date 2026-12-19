# Active Mind Object Pascal — user guide

The long form of the [home page](../README.md): every feature in detail, installing, developing, and the
index of the documentation. Paths in this file are relative to the repository root.

[![Build](https://github.com/francescotinti/activemind-pascal-intellij-plugin/actions/workflows/build.yml/badge.svg)](https://github.com/francescotinti/activemind-pascal-intellij-plugin/actions/workflows/build.yml)
[![Release](https://img.shields.io/github/v/release/francescotinti/activemind-pascal-intellij-plugin)](https://github.com/francescotinti/activemind-pascal-intellij-plugin/releases/latest)
[![License: Artistic 2.0](https://img.shields.io/badge/license-Artistic%202.0-blue.svg)](../LICENSE)

Native Object Pascal / Free Pascal language support for IntelliJ IDEA — a PSI-based language plugin,
not an LSP wrapper and not a syntax highlighter. Free Pascal remains the final authority for
compilation; the plugin provides the interactive IDE experience around it.

**Status:** 1.44.1, distributed as a ZIP from the [Releases](https://github.com/francescotinti/activemind-pascal-intellij-plugin/releases)
page and installed from disk; not yet on the JetBrains Marketplace. `CHANGELOG.md` says what each release
changed; `docs/ROADMAP.md` says what is left.

## Requirements

| | |
|---|---|
| **IDE** | IntelliJ IDEA **2026.3** (the release the plugin is developed and updated on) or 2026.2. Only the class diagram requires an Ultimate subscription: it uses the bundled Diagrams plugin, an optional dependency, and nothing else depends on it. Verified on builds 262.8665.337, 262.11879.100 and 263.7307.200 |
| **Compiler** | Free Pascal **3.2.2 or newer** (3.2.3 in development), for building, running and the toolchain test. The editor works without it |
| **Standard library** | The Free Pascal **sources** (`fpc-src` / `fpc-source` package, or a Lazarus install's `fpcsrc`): they are indexed read-only so `SysUtils`, `Classes` and the rest resolve and complete. Detected automatically in the usual places |
| **Lazarus** | 4.8 recommended, only for importing `.lpi` projects and building with `lazbuild` |
| **Debugger** | GDB (any build with MI 3 and Pascal support; 18.1 in development), **Linux x86_64 only** in this release. Everything else runs wherever IntelliJ IDEA runs; the toolchain paths are exercised on Linux |

## What it does

At a glance:

- **The standard library indexed** from the FPC sources, `{$i}` includes followed, `System` and `ObjPas` implicit.
- **Error-tolerant parser** for `.pas`, `.pp`, `.p`, `.lpr`, `.dpr`, `.dpk`, `.inc`; `objfpc` and `delphi` spellings, generics in both forms, helpers, operators, `asm` blocks.
- **Navigation**: Go to Declaration across units, Go to Symbol, Find Usages, Type Hierarchy (`Ctrl+H`) — all case-insensitive.
- **Refactorings**: Rename, Safe Delete, Change Signature, Extract Routine, Move to another unit, interface ↔ implementation — with previews and conflict dialogs, refusing rather than guessing.
- **Completion** ranked by expected type, members on `.`, unimported library names that write the `uses` clause, Parameter Info, postfix templates, sixteen live templates, Quick Documentation.
- **Generation**: getters, setters, properties, fields, derived classes and method overrides, from the Structure View, `Alt+Insert` or the diagram.
- **Class diagram** (with the bundled Diagrams plugin, which requires an Ultimate subscription): inheritance and interface implementation for the whole project, members per node, visibility filter.
- **Six inspections** with quick fixes; `{$IFDEF}` branches evaluated against target, mode and defines, dead code greyed out.
- **Build and run** with FPC from a run configuration, clickable diagnostics; **Lazarus** project import and `lazbuild` run configuration.
- **Debugging** with GDB on Linux: breakpoints with Pascal conditions, log and temporary breakpoints, stop on exceptions, stepping over the RTL, call stack, locals, globals, records, arrays and RTL lists expanded, Evaluate and watches completed in the frame's scope.

In detail:

**The standard library.** The Free Pascal sources are indexed as a read-only library, so `SysUtils`,
`Classes`, `Math`, `contnrs` and the rest complete, resolve and navigate like any other unit — including
the declarations they reach through `{$i}`, which is most of what `SysUtils` exports. `System` (and `ObjPas`
in the `objfpc`/`delphi` modes) is imported implicitly, as the compiler does, so `TObject`'s members resolve on
every class. The path is detected; if nothing is found, install your distribution's FPC source package.

**Language.** `.pas`, `.pp`, `.p`, `.lpr`, `.dpr`, `.dpk`, `.inc` are recognised as Object Pascal, with
an error-tolerant parser: a broken declaration does not discard the rest of the file. Both `objfpc` and
`delphi` spellings are accepted, including generics in either form (`generic`/`specialize` and Delphi's
`TList<Integer>`), class/record/type helpers, operator overloading, `exports`, and `asm … end` blocks.

**Navigation and resolution.** Go to Declaration across units, Go to Symbol over units, types,
routines, constants, variables and members, Find Usages, semantic Rename and Safe Delete — all
case-insensitive as Pascal requires. Safe Delete removes a declaration only when nothing uses it, lists
the usages otherwise, and takes both halves of a routine and a class's method bodies along. `Alt+Enter`
on a unit-level declaration moves it between the interface and the implementation section — a routine's
heading is copied or removed and its body stays — refusing when the move would expose a private type or
break another unit. Change Signature (`Ctrl+F6`) adds, removes, reorders and renames parameters or changes
their type and passing mode, rewriting both halves of the routine, every call in the project and, when
asked, the overrides in descendant classes — `inherited` calls included — with a usage preview and a
conflicts dialog first. Extract Routine (`Ctrl+Alt+M`) turns selected statements, or one expression, into a
routine of their own — a private method when taken from a method — and decides the parameters from how
the selection reads and writes each variable: by value, `var`, or a local of the new routine; it refuses
rather than guess when an `Exit`, a `Break` whose loop stays behind, `Result`, `inherited` or an unnameable
type would make the result compile into something else. Move to another unit (`F6` on a unit-level
declaration) carries a routine's two halves — or a class with all its method bodies — into the unit you
choose, adds the target to the `uses` of every file that still names the declaration, in the interface or
the implementation clause depending on where, and gives the target the imports the moved text needs;
a name clash, a dependency the source does not export or a cycle of interface imports stops it with a
conflicts dialog. Cross-unit lookups are served from stub indices, so opening a declaration does not
parse the unit that holds it.

**Editing.** Completion (keywords, compiler builtins, locals, imported symbols, members after `.`,
ranked by expected type) showing each routine's parameters and result, and offering names from the
standard library you have not imported yet — accepting one writes the `uses` clause. Parameter Info
opens when you type `(`. Postfix completion wraps a statement expression in the construct you name
after it — `Done.if` + Tab gives `if Done then`, and `.ifn`, `.nil`, `.notnil`, `.for`, `.while` and
`.with` do the same, with `.for` reading the type to choose between counting to `N - 1` and running
`Low` to `High`. The member popup opens on the dot, each item with its parameters, its type and its icon, and
the documentation card beside the popup shows the selected declaration; choosing a method opens Parameter Info
inside its parentheses, where the variables of the expected type are ranked first. Also Quick Documentation — on
declarations and on the compiler's own builtins, where `Ctrl+B` has nowhere to go — sixteen live templates, Optimize Imports, a formatter that
honours the Code Style page, folding, brace matching that pairs `end` with the block that actually
opened it, and a Structure View that shows a type's kind, a field's type, a method's directives and the
visibility sections their author wrote.

**Generation.** Select fields of a class in the Structure View — or put the caret on them in the
editor — and *Generate* (also on `Alt+Insert`) writes getters, setters and properties, complete: the
assignment in the setter, `Result :=` in the getter, declarations in `protected`, properties in
`public`, bodies after that class's last method. It only writes what is missing and never touches what
is already there — with one exception you are asked about: a property that still reads and writes the
field directly can be routed through the accessors being generated, which is the one operation that
rewrites an existing declaration.

**The class hierarchy.** `Ctrl+H` on a class or interface opens a type hierarchy for the whole project:
the ancestors above it, everything that derives from it below, and separate supertypes-only and
subtypes-only views. Where the Diagrams plugin is available (it requires an Ultimate subscription) there is also an **Object Pascal class
diagram** — every class and interface the project declares, inheritance as a solid arrow and interface
implementation as a dashed one, with each node listing the fields, properties and methods that class
declares and a filter for `private`, `protected` and `public`. The context menu collapses every class to
its name and expands them again, and *Hide or Show Members* on a node does one class at a time, which
is what makes a large diagram readable. Both views read the project from indices, and
an ancestor the compiler could not resolve is shown as unresolved rather than drawn as inheritance.

On first use, set the diagram's layout once from its context menu — *Layout → Hierarchic* and
*Layout Orientation → Bottom to Top* — so that a derived class sits below the class it derives from.
The IDE remembers both; `docs/TROUBLESHOOTING.md` §28.15 explains why that orientation and not the
other one.

The diagram also **writes**. On a class node — and equally from the Structure View or `Alt+Insert` —
*Field…* adds a field, *Property…* writes a property with its backing field, both accessors and both
bodies complete, and *Derived Class…* creates a new unit next to the parent's file with the parent
imported and the class declared. *Override Methods…* lists the virtual methods of the ancestors that
the class has not overridden yet and writes, for the ones you tick, the `override` declaration in the
ancestor's visibility section and a body that calls `inherited` — or an empty body when the ancestor is
abstract. Each is one undo, and a name that is already taken is refused with a reason rather than
duplicated.

**Analysis.** Six inspections — unresolved reference, duplicate `uses` entry, unused `uses` entry,
unit/file name mismatch, routine declared but never implemented, unused local — each with quick fixes
where a fix can be applied without changing meaning. `{$IFDEF}`, `{$IF defined(A) and not defined(B)}`,
`{$ELSEIF}` and friends are evaluated against the target, the mode and the project's defines: excluded
branches are greyed out while staying fully editable, and — as in Lazarus and Delphi — the parser reads only
the live branch, so what the dead one declares is absent from the indices and a symbol that exists only under
`{$IFDEF WINDOWS}` neither resolves nor completes when building for Linux. A condition the plugin cannot
decide leaves both branches alone; `{$I file.inc}` is navigable.

**Building and running.** Point the plugin at an `fpc` executable in **Settings → Tools → Free
Pascal**, test it with one click, set the target OS and CPU (empty means the host) and the conditional
defines passed as `-d` — they decide which RTL directories are indexed and which `{$IFDEF}` branches are
live, together with the compiler's own predefined symbols — then create a *Free Pascal* run configuration
to compile a program and run it in the IDE console. Compiler errors, warnings, notes and hints are parsed, and the ones
carrying a position are clickable.

**Lazarus.** *Tools → Import Lazarus Project…* reads a `.lpi` and offers its main source, search paths,
defines and target as additions to the Free Pascal settings, per build mode — showing exactly what will
change before it changes, never removing what you configured by hand, and never writing the Lazarus
files. A *Lazarus (lazbuild)* run configuration builds the project with `lazbuild`, with clickable
diagnostics.

**Blaise** *(since 1.47.0)*. *Settings → Tools → Free Pascal → Compiler* chooses between Free
Pascal and [Blaise](https://github.com/graemeg/blaise); set the Blaise executable below it. Run then builds with
`blaise`, `{$IFDEF BLAISE}` is live, and Blaise's own standard library and RTL — found from the `blaise.cfg`
beside the executable — are indexed as *Blaise Sources*. Every toolchain setting Blaise has a word for is passed
to it, the extra arguments whole; the mode and the include paths have none (Blaise has no include files) and the
run configuration warns about the second. Debug is refused with the reason: GDB does not read Blaise's debug
information. The editor reads the language of the project's compiler: in a Blaise project,
Blaise's own forms (`'''` strings, lambdas, anonymous routines, a `var` among statements, `static`…) are
read, what Blaise does not have (`with`, `goto`, helpers, variant records, a call without `()`…) is a syntax
error, and the names that need no `uses` are Blaise's (`Int32`, `IntToStr`; not `Integer`). *Since 1.51.0*
what Free Pascal has and Blaise refuses is marked where it stands with the reason — `class function` ("write
`static`"), `stdcall`, a parameter without a type, `Exit()`, a variable called `Break` — and the editor
follows the compiler: completion offers `sar`, `static`, `reference` and not `with`; new files and the live
templates `unit`, `func`, `prop` are written without `{$mode}` and with `Int32`; `Ctrl+Q` on `Pos`, `Copy`,
`MaxInt`, `Int`… describes Blaise's (strings count from zero there); in `U := B -> B.Count` the parameter
`B` has the type the closure type gives it. Blaise reads only `{$IFDEF}`, `{$IFNDEF}`, `{$ELSE}`, `{$ENDIF}`,
`{$DEFINE}` and `{$UNDEF}`: `{$IF}`, `{$IFOPT}`, `{$ELSEIF}`, `{$I file}` are passed over by the compiler
without an error, so each has a warning and the greyed text is what Blaise really skips. A Free Pascal
project is read exactly as before. A
PasBuild `project.xml` that declares `<compilers>` sets the compiler on import, and PasBuild runs are given
`--compiler` with the executable you configured.

**Pascal Server Pages** *(since 1.48.0)*. A `.psp` file is HTML with Pascal blocks — `<% statements %>`,
`<%= expression %>`, `<%! declarations %>` — which a Pascal Server Pages server runs as one script
per page. The editor shows both languages at once: the HTML with the IDE's own HTML support, the
blocks as Pascal, with syntax errors, folding, and navigation, completion and rename of what the page declares,
from any block to any other. A page is compiled by the server's own interpreter, not by Free Pascal, and the editor agrees
with it: a form the interpreter refuses (`with`, a set, an enumerated type, an array of a fixed length, a pointer
type, `raise`, `for … in`, a routine inside a routine, a default parameter, `uses`, a declaration in a `<% %>`
block…) is marked as an error that names it. *Since 1.52.0* the interpreter is the one of the server's current
version, written in Blaise: a page may declare classes (fields, methods, constructors, `virtual`, `override`,
`abstract`, `inherited`, properties, `private`/`protected`/`public`), and the dates are Blaise's types — `TDate`,
`TTime`, `TDateTime`, `TDuration`, `TInstant` — completed with their fields and methods. The server's earlier
version, which ran pages with Pascal Script (its `fpc` branch), is followed up to 1.51.0 only: with 1.52.0 a
page written for it shows as errors forms it compiles (`with`, sets, `array[0..3]`, `Now`). What the server gives every page *(since 1.49.0)* —
`Request`, `Response`, `Server`, `Session`, `Application`, `DB`, the functions `Write`, `FormatDateTime`,
`PasswordHash`… — is completed, with the members of each object after the dot, their parameters and *Go to
Declaration* (it opens the plugin's own read-only description of the server's API). The popup in a page offers
what the interpreter has (`IntToStr`, `SetLength`, `MakeDate`…) and never Free Pascal's `WriteLn` or a name that
would need a `uses` clause. The objects your site adds itself, and what `before.psp` or an included file
declares, are not known to the editor: for that reason an unknown name in a page is never reported. *Reformat Code* leaves a page untouched, and a page is not run from the IDE.

**PasBuild** *(since 1.47.0)*. *Tools → Import PasBuild Project…* reads a
[PasBuild](https://github.com/graemeg/pasbuild) `project.xml`, multi-module projects included, and marks each
module's `src/main/pascal` as sources and `src/test/pascal` as tests, excludes each `target/`, and brings the
defines of the profiles you choose, the main source and the unit paths into the Free Pascal settings; run it
again to reload. A *PasBuild* run configuration runs goals (`compile`, `test`, `package`…) with clickable
compiler errors, and *Build with PasBuild* on a Free Pascal configuration makes Run and Debug build through
`pasbuild compile` — Debug needs a profile in `project.xml` that passes `-g` (by default the one named
`debug`). With `pasbuild` available the import asks it for the exact configuration (`pasbuild resolve
--offline`, on *Import* only) and indexes dependency sources outside the project as the read-only library
*PasBuild Dependencies*; a dependency installed as compiled units has no sources to read and stays unresolved
in the editor. A reactor is one IDE module. A `project.xml` that was never imported, or that changed since,
says so in a banner at the top of its editor, with the action.

**A new project.** *File → New → Project → Object Pascal* asks for what a project cannot be used without, and
writes it into the project's settings before the first file is read:

- the **compiler** — Free Pascal or Blaise — and its executable. Free Pascal's is filled in with the `fpc` found
  on the machine; Blaise is not looked for, its path is typed or browsed. For Free Pascal also the **mode**
  (`objfpc` or `delphi`, pinned in the generated source as well) and, optionally, the directory of the FPC
  sources;
- **what the project starts with**: a console program, a library (one unit with something to call), a program
  and a library as two PasBuild modules (`core` and `app` under a root `project.xml`), or nothing but
  directories and settings;
- **Build with PasBuild**, with the `pasbuild` executable (empty = the one on PATH): the project gets
  `project.xml` naming its compiler, `src/main/pascal` and `src/test/pascal`, and opens imported. A Free Pascal
  project also gets the `debug` profile the Debug button needs. Without the box the three directories
  (sources, compiled units, executable) are yours to name;
- **Test tools** runs the compiler and PasBuild you named and reports their versions, before anything is
  created.

The project opens with its file in the editor and its run configurations ready: the one that builds and runs
the program, and for a PasBuild project the `compile` goal. A Blaise source is written without a `{$mode}`
directive. Nothing that already exists in the directory is overwritten.

**Debugging.** On Linux, with GDB: the *Debug* button on a *Free Pascal* configuration builds with debug
information and stops on your breakpoints — on a condition written in Pascal, as a log or temporary
breakpoint, or where an exception is raised (the *Pascal Exceptions* entry, on by default), with its class
and message. Step over, into and out of your own code (the RTL is skipped), Run to Cursor, read the call stack
and the locals, arguments and globals of every frame (records, classes and arrays expand into their fields,
arrays a hundred elements at a time, a `TStringList` or an object list as its items, dates and currencies as
such; scalars can be changed in place), evaluate expressions and watches with
properties and getters, type into the program's console. Evaluate, watches and a breakpoint's Condition and
Log fields complete and navigate in the scope of the frame or of the breakpoint's line. Set the GDB
executable in the same settings page, or leave it empty for the one on PATH.

Not yet: threads, exception filters by class, debugging on macOS and Windows, hit counts on breakpoints,
member completion after `Self.`, `Length`/`Count`/`Position` in Evaluate (they are not in the debug
information), and generic or dictionary containers (`TFPGList<T>`, `TDictionary`) shown as their items — the
RTL's `TStringList` and object lists are. `docs/ROADMAP.md` says what the next slices are and what a 2.0 would need.

## Installing

Download the ZIP of the latest release from the
[Releases](https://github.com/francescotinti/activemind-pascal-intellij-plugin/releases/latest) page, or build
it from source (JDK 25 required):

```bash
./gradlew clean buildPlugin      # produces build/distributions/*.zip
```

The *Build* workflow also attaches a ZIP to each run on `main`, but those artifacts need a GitHub account and
expire after fourteen days; the Releases page is the stable source.

Then in IntelliJ IDEA 2026.3 (or 2026.2):

**Settings → Plugins → ⚙ → Install Plugin from Disk…** → select the **ZIP** (do not extract it) →
confirm → restart the IDE. 2026.3 then asks where the plugin was installed from, so that it can look for
updates: answer *installed from disk*. There is no update source yet — a custom plugin repository is on the
roadmap — so **updating is installing the new release's ZIP the same way**; settings and projects are kept.

After restarting, open a `.pas` file to confirm the language is recognised, then set the compiler path
in **Settings → Tools → Free Pascal** and press *Test toolchain*; it should report the detected
version, CPU and OS. If the standard library does not complete, install your distribution's FPC source
package: the settings page shows which directory was found.

To uninstall: **Settings → Plugins → Installed → Active Mind Object Pascal → Uninstall**. Uninstalling
leaves your sources and any Lazarus configuration untouched.

## Developing

Requires JDK 25; Gradle downloads IntelliJ IDEA 2026.2.0.1, the compile target, on the first build. The
Gradle wrapper is committed; Gradle itself is 9.5.0 and pinned by checksum.

```bash
./gradlew test                   # full suite, no external toolchain needed
./gradlew runIde                 # sandbox IDE with the plugin installed
./gradlew clean test verifyPluginProjectConfiguration verifyPluginStructure verifyPlugin buildPlugin
```

The last line is the full gate every change must pass; the Plugin Verifier checks the compile target and every
IDE build the plugin is used on (2026.2.4 and 2026.3 today). A release also runs the suite against the real RTL
(`FPC_SOURCE_DIR=/usr/share/fpcsrc ./gradlew test`). The suites that need installed software are opt-in,
because the ordinary tests must not depend on it:

```bash
FPC_EXECUTABLE="$(command -v fpc)" GDB_EXECUTABLE="$(command -v gdb)" ./gradlew fpcIntegrationTest --rerun   # fpc differential tests and the debugger against a real gdb
PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest                                                   # the parser over Free Pascal's own sources
```

Generated lexer and parser sources live under `build/` and are never committed — they are reproduced
from `src/main/grammar/Pascal.flex` and `Pascal.bnf` on every build. `docs/BUILD.md` has the IDE setup,
the sandbox and where the logs are.

## Documentation

Four files answer four different questions, and nothing else belongs in them:

| Doc | Answers |
|---|---|
| `CHANGELOG.md` | **What changed.** What a user would notice, per release |
| `docs/ROADMAP.md` | **What is left.** The only forward-looking document: the next slices, what a 2.0 would need, and what it would cost |
| `docs/HISTORY.md` | **What happened.** Append-only engineering log: how the current state was reached, which defects were found and why. The entry nearest the bottom is the current one |
| `CLAUDE.md` | **The rules.** The contract every change is held to: constraints, workflow, testing and commit conventions. No history, no plans |

Everything else is reference, in `docs/`:

| Doc | Contents |
|---|---|
| `docs/ARCHITECTURE.md` | How the plugin is put together, layer by layer |
| `docs/REPOSITORY.md` | The repository tree, layer by layer, and where the method lives |
| `docs/RESOLUTION.md` | How a name becomes a declaration |
| `docs/SCOPE.md` | Which dialects, file types and constructs are in scope |
| `docs/GRAMMAR-COVERAGE.md` | Which constructs are supported, and to what depth |
| `docs/GRAMMAR-DESIGN.md` | Lexer and parser foundational decisions |
| `docs/TESTING.md` | Testing strategy and fixture conventions |
| `docs/BUILD.md` | Prerequisites, sandbox, debugging, local installation |
| `docs/RELEASE.md` | Verification gates, CI, publishing, manual checklist |
| `docs/TROUBLESHOOTING.md` | Recurring failures and what to check |
| `docs/CONVENTIONS.md` | Code conventions in full |
| `docs/PLUGIN-XML.md` | Which extension point serves which feature |
| `docs/VERIFICATION.md` | Fact-check of versions, APIs and toolchain, with sources |
| `docs/REFERENCES.md` | Official sources |
| `docs/decisions/` | Architecture decision records |
| `docs/SPEC.md` · `docs/20260727_fable5.md` | The bootstrap specification and the 2026-07-27 analysis (archives; not updated) |

Several documents are in Italian; the code, its comments, the commit history, the home page, this file and the
changelog are in English.

## Contributing

Reports are welcome in the [issue tracker](https://github.com/francescotinti/activemind-pascal-intellij-plugin/issues).
A report that can be acted on names the IDE build (*Help → About*), the plugin version, `fpc -iV`, and the smallest
Pascal source that shows the problem; for anything that throws, the relevant lines of `idea.log` (*Help → Show Log*)
save a round trip. Experience says the symptom often points at the wrong subsystem, so the source matters more
than the diagnosis.

Changes follow `CLAUDE.md`, the project's contract: one coherent change per commit, a test that failed before
the fix, inline fixtures only, no internal or deprecated IntelliJ API, and the gate above green. The plugin is
developed with [Claude Code](https://claude.com/claude-code); `CLAUDE.md`, `.claude/rules/` and the skill under
`.claude/skills/` carry the rules and the method, and are meant to be read by people too. `CLAUDE.local.md.example`
is a template for machine-specific notes that are never committed. Two of the rules are enforced rather than
stated: hooks in `.claude/settings.json` refuse any write under `build/generated/` and, when `Pascal.bnf` is
edited, require `PascalStubDefinition.stubVersion` to move with it.

## License

Copyright © Active Mind. Released under the [Artistic License 2.0](../LICENSE). Free Pascal and Lazarus are
separate projects with their own licenses; the plugin invokes them as external tools and reads their sources
without redistributing them.
