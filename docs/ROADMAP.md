# Roadmap

What a 2.0 would need, why, and what it would cost. Written 2026-07-28; last revised 2026-11-07, with
1.44.1 shipped.

`CHANGELOG.md` records what a user would notice in each release; `docs/HISTORY.md` records how the current
state was reached and what remains unproven. This file is the only forward-looking document, and it is
opinionated on purpose: a list of everything possible would help nobody choose.

## Where 1.52.0 stands

- **The debugger exists** (1.37.0, ADR-0003): Linux x86_64 with GDB/MI — breakpoints, continue/pause/stop,
  step over/into/out (into stays in the project's code), call stack, locals and arguments with strings as
  text, the program's console with input. Since 1.38.0 Evaluate and watches go through the PSI: properties
  read from fields or trivial getters, getters and methods with scalar results called, dangerous calls
  refused with the argument's value shown. Since 1.39.0 records, objects (ancestors flattened) and arrays
  (paged) expand into their fields; a Globals group shows a program's or unit's variables, which GDB never lists
  as locals; locals carry the source's names; since 1.40.0 scalars can be changed in place and a breakpoint
  moves to the line GDB stops on; since 1.41.0 breakpoints take a Pascal condition (string comparisons decided
  by the plugin), log instead of stopping, can be temporary, and Run to Cursor works; since 1.41.3 GDB's language
  is pinned to Pascal, so a numeric condition compares instead of assigning; since 1.42.0 the program stops where
  an exception is raised, with its class and message; since 1.43.0 Evaluate, watches and conditions are code
  fragments completed and resolved in the frame's scope; since 1.44.0 the RTL's lists show their items and dates
  and currencies read as such. What it does not do yet is listed under "The debugger" below.
- **The class diagram works on IntelliJ IDEA 2026.3** (1.44.1): everything the canvas reads while it paints
  comes from a presentation cache the data model fills under its own read action, because 2026.3 forbids the
  lock inside `paint()` and the Diagrams plugin builds its nodes there. The first release run on 2026.3, confirmed
  by the owner in the installed IDE on 2026-11-07.
- **PasBuild and Blaise** (1.47.0, ADR-0004, ADR-0005): a PasBuild `project.xml` is imported (roots, defines,
  profiles, dependencies through `pasbuild resolve --offline`), its goals are run configurations, Run and Debug
  can build through it; Blaise can be the project's compiler (command line, diagnostics, library sources from
  `blaise.cfg`, predefined symbols), and then the editor reads Blaise's dialect — what it adds, what it lacks,
  the names and primitive types it provides — while a Free Pascal project is read as before. Not run before the
  release: the manual pass in the installed IDE.
- **Pascal Server Pages** (1.48.0): `.psp` pages open with two trees, Pascal and HTML, and are judged by what
  their compiler was measured to compile; `Pascal.bnf` unchanged, so the corpus numbers below are 1.47.0's.
  Since 1.49.0 the server's objects (`Request`, `Response`, `DB`…) are completed in a page. **Since 1.52.0** the compiler of a page is the server's own interpreter (branch `main`, written in Blaise)
  and no longer Pascal Script — owner, 2026-12-19; both tables and every name re-measured on that server.
- **New Project** (1.50.0): compiler and its path, mode and FPC sources, PasBuild and its path, four starting
  shapes, a *Test tools* button; every shape is built by the real tools in the integration tests. Not run: the
  page itself and the opening of the project, which only the IDE shows.
- 1612 tests green (37 opt-in platform tests skipped without their environment), `fpcIntegrationTest` 37/37
  against real fpc, gdb, PasBuild 1.11.1 and Blaise 0.16.2; Plugin Verifier reports `Compatible` against `262.8665.337`
  (the compile target), `262.11879.100` (2026.2.4), `263.7307.200` (2026.3) and `263.9005.84` (2026.3.2), with no deprecated, experimental
  or internal API.
- Corpus: **67.5 % of Free Pascal's own 7 595 source files parse with zero error elements** (5 129 files),
  at **5.67 error elements per 1000 lines** (17 325 elements) over 3.06 M lines, zero exceptions, zero files
  abandoned. Measured at 1.47.0 (`PASCAL_CORPUS_DIR=/usr/share/fpcsrc`); 1.36.0 was 62.4 % and 6.17, 1.32.0
  52.8 % and 9.73. Blaise's own sources read as Blaise: 165 of 165 files clean, 202 377 lines. What is
  left at the top of the worst-50 is out of scope by specification: inline assembler (`jidctasm.pas`),
  Objective-Pascal bindings (`cocoaint`), the Amiga/MorphOS RTL, half-translated C headers (`httpd13`).
- Editing, navigation, completion (including the standard library), refactoring, inspections, FPC build
  and run, read-only Lazarus import and debugging on Linux with GDB all work.

From 1.10.3 to 1.28.0, over two days of work (2026-07-28 and 2026-10-31/11-01); 1.29.0 onwards is in
`CHANGELOG.md` and in the sections below:

- **1.11.0** — the Marketplace package: name, icon, listing description, vendor contacts, release notes
  from the changelog, signing and publishing wired up and inert until credentials exist.
- **1.12.0** — *Generate* getters, setters and properties from a field selection, in the Structure View
  and on `Alt+Insert`.
- **1.13.0 / 1.13.1** — the type hierarchy (`Ctrl+H`), the class diagram where the Diagrams plugin is
  available, and `PascalAncestorIndex`, which closes the interface→implementors gap below.
- **1.14.0** — collapsing diagram nodes to their names, one at a time or all at once.
- **1.15.0–1.15.3** — the diagram writes code: a field, a property with its accessors, a derived class in
  a new unit; then three fixes found by using it (menu placement, redraw on collapse, the unit-name
  suggestion).
- **1.16.0** — generating accessors offers to route an existing `read FNome write FNome` property
  through them. The only operation in the plugin that rewrites existing code, which is why it asks.
- **1.17.0** — *Override Methods*: the first of the §14.4 refactorings, chosen because it reuses the
  1.12.0–1.15.0 generation machinery and adds one new thing, reading the ancestors' directives.
- **1.18.0** — postfix completion (`.if`, `.ifn`, `.nil`, `.notnil`, `.for`, `.while`, `.with`), on the
  platform's engine, with the one platform fact that cost an hour recorded in `docs/HISTORY.md`.
- **1.19.0** — Safe Delete, on the platform's processor. It also made the language's case-insensitivity
  explicit (`Language.isCaseSensitive`), which Find Usages had been getting right by default.
- **1.20.0** — Move declaration between interface and implementation, as two intentions with a preview.
  It introduced `refactoring/PascalTextEdits`, the writer the remaining refactorings will share.
- **1.20.1** — Override Methods made reachable from the Structure View and `Alt+Insert`: its menu entry
  had no text, so the IDE left it out. Found by the manual `runIde` pass, not by the suite.
- **1.21.0** — the members of a class resolve inside its method bodies (the implicit `Self`). A resolution
  gap found while planning Extract Routine, not by any report: the unresolved-reference inspection is
  silent on files with compiler directives, which is every real file. It also fixes Safe Delete, which
  removed a field used only by its own methods without a conflict.
- **1.22.0** — `inherited Foo(x)` is a reference: navigation, usages, rename. The one grammar change of
  the cycle (a mixin; `stubVersion` 9), shipped alone so Change Signature finds every call site.
- **1.23.0** — Change Signature on a processor of its own: both halves, every call, the overrides with
  their `inherited` calls, usage preview and conflicts from the platform. Edits are deferred through range
  markers, which is the piece Move to another unit will reuse.
- **1.24.0** — Extract Routine: statements or an expression into a routine or a private method, with the
  parameters decided from occurrence order and "used elsewhere". No platform machinery exists for it;
  the handler is the feature.
- **1.25.0** — Move declaration to another unit, on `MoveHandlerDelegate` and a processor of its own:
  both halves or a class with its method bodies, `uses` edits as text, the import placed where the use is
  so no cycle of interface imports is created. With it, every refactoring of §14.4 is shipped.

- **1.26.0** — the conditional evaluator rewritten on the lexer, in three-valued logic, with `{$IF expr}`,
  `{$ELSEIF}`, `{$IFOPT}` and `{$MODE}`; three defects of the phase-2 evaluator fixed (an `{$IF}`'s `{$ENDIF}`
  closed the enclosing frame, a top-level dead `{$DEFINE}` was applied, the message was wrong for `{$IFNDEF}`).
  First of three releases that settle the conditional-compilation debt below.
- **1.27.0** — the configuration: the compiler's predefined symbols per target/CPU/mode, read from `fpc -va`
  and checked against it by a differential test; target and defines in Settings; a modification tracker
  every cache of inactive ranges depends on; strict reading for project units, lenient for library files
  and fragments.
- **1.28.0** — the indices honour the configuration: a declaration in a provably dead branch gets no stub
  (`shouldCreateStub` on the factories, the one predicate the index and the AST spine share), the same
  predicate hides it from same-file resolution, and a configuration change reindexes every Pascal file
  synchronously and reparses the open ones. `stubVersion` 10. The correctness debt below is settled.

In that span the parser was where it had been and the debugger did not exist yet; layer B gained the
configuration dependency it was always meant to have.

## The debugger — in progress since 1.37.0; the 2.0.0 is when it is complete

It is the one thing that separates *an editor that can compile* from *an IDE*. Decided with the owner on
2026-11-02: minimal first slice, then weekly slices, **1.37.0, 1.38.0, … and 2.0.0 when §19.3 of the
specification is complete** (through watches, the evaluator and the pretty printers); and *step into* stays
in the project's code — the RTL is skipped, as Lazarus does by default.

**1.37.0 (done, ADR-0003):** Linux x86_64 with GDB/MI, a client of our own (`debugger/mi`, `debugger/gdb`);
`-g -gw3 -O-` appended to the build; line breakpoints with GDB's relocation reported; continue, pause, stop;
step over/into/out with the RTL stepped out of (`skip -rfu ^fpc_` plus a finish-out policy for frames whose
file is not a project file on disk); call stack; locals and arguments (`$`-synthesised names hidden,
`this`→`Self`); AnsiStrings as text; the program on a pseudo-terminal of its own (live output, `ReadLn`);
no orphan process on Stop. Measured on GDB 18.1 and fpc 3.2.3 (`docs/HISTORY.md`).

**1.38.0 (done):** Evaluate and watches rewritten through the PSI — a property read through a trivial
getter becomes its field, a getter or method with a scalar result becomes `GETTER(obj)` (GDB sees a method
as a function with the object first), `Self` becomes `this`; a call GDB must not make (string, record or
array result: fpc's hidden result parameter crashes the call) is refused and its argument's value shown;
`unwind-on-signal on` as the safety net. Reported by the owner on the first day of use.

**1.39.0 (done):** structured values through variable objects that live one question each (`-var-create`,
listing, `-var-delete`; every node holds its own expression, nothing kept across stops); ancestors flattened;
arrays by index in pages of a hundred, never listed (a `TStringItemList` is `array[0..MaxInt]` and GDB stopped
answering on it); the Globals group from the PSI — a program's main body had an empty Variables view, since its
variables are globals; locals named as the source names them.

**1.40.0 (done):** Set Value on scalars through `-var-assign` (the only assignment GDB's Pascal mode honours:
`-gdb-set var X=5` silently does nothing, `X := 5` evaluated works); strings and aggregates refused; the breakpoint
marker relocated to GDB's line by remove-and-add in a write action (the platform has no "set line").

**1.41.0–1.42.0 (done):** conditions, log and temporary breakpoints, Run to Cursor (1.41.0); getters of other
units through GDB's C mode, library routines never called (1.41.1–1.41.2); GDB's language pinned to Pascal, without
which every numeric condition was an assignment (1.41.3); stop on exceptions through `fpc_raiseexception`, the
class from the VMT and the message from `^EXCEPTION(addr)^.FMESSAGE`, the raise site as the top frame (1.42.0).

**1.43.0 (done):** Evaluate, watches, Condition and Log fields as code fragments — a `PascalFile` carrying the
frame's or the breakpoint line's context as copyable user data, the `expr` rule as its root, an explicit hop to
the host in the resolver (`PascalExpressionFragments`, `resolve/PascalFragmentHosts`) — with completion and
navigation in that scope; the Evaluate dialog's "Code fragment" mode hidden, since GDB evaluates expressions,
not statements.

**1.44.0 (done):** the RTL's containers as their contents — count and element paths measured per class
(`PascalRtlContainers`), elements read a page at a time with the expression that reaches each (`GdbContainers`),
an object list's elements cast to their run-time class from the VMT (`GdbObjects`), the raw fields in a *Fields*
group; `TDateTime` and `Currency` formatted; the VMT pointer hidden.

**Next slices, in order:**

1. ~~RTL containers presented as their contents~~ — 1.44.0 (`TStringList`, `TStrings` by its run-time class,
   `TList`, `TObjectList`, `TFPList`, `TFPObjectList`; `TDateTime`/`TDate`/`TTime`, `Currency`). Still open:
   `TFPGList<T>`, `TDictionary`, `TCollection`; a `TList` holding a `TObjectList`.
2. Helper routines for what is not in the DWARF — `Length`, `List.Count`, `Stream.Position`, indexed
   properties and getters with logic returning strings — compiled into the program, or not at all.
3. `Self.` member completion, in the editor and in the expression fields.
4. Exceptions, continued: a filter by class, "uncaught only" (fpc exposes no handler table), run-time errors
   (`fpc_handleerror`).
5. Threads.
6. Hit counts — waiting for a field in the platform's breakpoint UI.
7. macOS with LLDB, Windows with Lazarus' GDB — after Linux is solid.

Delivered from the earlier list: conditions, log and temporary breakpoints, Run to Cursor (1.41.0: `-break-condition`
where GDB can, the plugin where it cannot, since GDB does not compare fpc strings; Run to Cursor as
`-break-insert -t` plus continue, not `-exec-until`); stop on exceptions (1.42.0); the expression editor as a
code fragment (1.43.0).

Two faces seen while building 1.43.0, both pre-existing and both the editor's, not the debugger's: completion in a
program's main block offers the **members** of the classes of its used units as bare names (`FCount`, `Describe` —
`importedDeclarations` enumerates members too); and after `Obj.` inside a method of the same unit the private members
are not offered, although fpc allows access to them anywhere in the unit (`accessibleMembersOf` opens them only inside
the class body, where there is no code).

What remains a risk, now measured rather than feared: properties and intrinsics are not in the DWARF
(`List.Count`, `Length(S)` cannot be evaluated, ever, without a helper); a user `.gdbinit` is ignored
(`-nx`), so a user who relies on one needs a setting for it.

## The correctness debt to settle in the same cycle

~~**Conditional compilation lies to the indices.**~~ **Settled in 1.26.0–1.28.0.** Inactive branches
used to be greyed out in the editor while the stubs indexed *both* branches, so a symbol that exists only
under `{$IFDEF WINDOWS}` resolved when building for Linux — the one place where the plugin could make a
user *wrong* rather than merely unhelped. Now the evaluator is three-valued and runs on the lexer with
`{$IF}` (1.26.0), the configuration carries the compiler's predefined symbols read from `fpc -va` plus the
target and defines set in Settings (1.27.0), and a declaration in a provably dead branch gets no stub,
while a configuration change reindexes every Pascal file (1.28.0). Two semantics, decided 2026-11-01: in a
project unit an unmentioned symbol is undefined, as for `fpc`; in a library file or an include fragment it
is unknown and both branches stay. **What remains**, small: an include fragment does not see the defines of
the file that includes it (lenient reading makes that harmless, composing them would need an
includer→define index); `PascalIncludeIndex` still records an `{$I}` in a dead branch (the resolver does not
follow it); and the inspections that reason about absence still stand down on any file with a directive —
relaxing that guard is the visible payoff, and a release of its own.

**The parser's long tail.** 62.4 % clean is honest but not a 2.0 number. Much of the remainder is out of
scope by specification — Objective-C bridge bindings, Amiga/MorphOS platform code, generated ARM register
maps — but not all of it. Target above 70 % by attacking the generic clusters and leaving the exotic ones
documented. The method that works, shown by 1.29.0: find a cluster with a face — hint directives on record
fields, one field in `filutilh.inc` that cost the whole file API of `SysUtils` — and close it in a release of
its own, with the corpus numbers re-measured. The next face is already known: **a conditional inside a
construct** — `FindHandle : {$ifdef X}Pointer{$else}THandle{$endif};`, a `{$ifdef}` around one parameter, one
operand, one `uses` entry. Directives are trivia, so both branches reach the parser and the construct is
unparsable by any rule. The evaluator knows which branch is dead since 1.26.0; letting the parser use that
knowledge (an inactive range emitted as one trivia token, or skipped by the builder) trades the PSI of dead
code — structure view, rename and inspections inside a `{$ELSE}` — for clean parses, and is open question
14 below, not a grammar fix.

Three more faces, all generic, all cheap, exposed by the 1.29.0 corpus run and verified as pre-existing on
the previous grammar with one-line fixtures — in this order:

1. ~~**string-literal juxtaposition**~~ — 1.36.0;
2. ~~**`string[N]`**~~ — 1.32.0, with the codepage string `AnsiString(CP)`;
3. ~~**variant records**~~ — 1.30.0, with `class of`, `type T`, interface GUIDs and nested sections;
4. ~~**a calling convention after a procedural type**~~, ~~**the `absolute` clause**~~ and ~~**the C-style
   assignment operators**~~ — 1.36.0, together with the `uses`-before-`initialization` recovery.

The next faces are in the corpus report again (`build/reports/corpus/summary.txt`, "worst 50"), not in this
file: read it before choosing.

Each is a grammar release of its own (`stubVersion`, fingerprint, parser tests compiled with fpc first).

**Settled in 1.31.0 (ADR-0002).** What 1.30.0 had found at the end of that road, measured on `/usr/share/fpcsrc`: with the five forms in,
`sysutilh.inc` parses to line 99 and `classesh.inc` to line 459, and what stops both is open question 14 —
`TByteArray = Array[0..{$ifdef CPU16}32766{$else}32767{$endif}] of Byte;` and
`function QueryInterface({$IFDEF FPC_HAS_CONSTREF}constref{$ELSE}const{$ENDIF} IID: TGUID; out Obj): HResult;`.
Each costs the rest of its `type` section: `Exception` (line 112), `TStringList`, `TFileStream` and every
method on them had no declaration to go to. Recovery could not absorb it; the parser now skips what the
evaluator proves dead, and with `array of const` and `class property` both headers parse to their end:
`Exception`, `TStringList`, `TFileStream` and their methods resolve from the real RTL (opt-in test).

Known since 1.31.0: `D: TFPList.TDirection` (a nested type as a qualified type name) does not resolve; the
`implementation uses …; initialization` error was closed in 1.36.0.

**Four mapped resolution gaps**, all small and well bounded, from `docs/GRAMMAR-COVERAGE.md` (the fourth
since 1.30.0: a nested type used as a qualified type name, `D: TFPList.TDirection`, goes through the type-name
reference, which knows unit qualifiers only):

- `goto` labels do not resolve, so there is no navigation from a jump to its label;
- `class` members are not distinguished from instance members when resolving;
- ~~the members of a class were not in scope inside its method bodies~~ — **closed in 1.21.0**
  (`resolve/PascalMethodOwners`); the `class`/instance distinction above still is not made there.
- ~~there is no interface→implementors index, so that navigation only works in one direction~~ —
  **closed in 1.13.0.** `PascalAncestorIndex` keys every type under the names it derives from, so
  "who implements this interface?" and "who extends this class?" are one keyed lookup. The
  remaining cost is that *classifying* a heritage clause still needs resolution, because a type's
  kind is not in its stub.

## Asked for on 2026-11-01 — done in 1.31.0–1.35.0

Three yeses from the owner while testing 1.30.0, shipped the same day: dead conditional branches are trivia
for the parser (1.31.0, ADR-0002); the implicit `System`/`ObjPas` units and `TObject` as the ancestor of
every class (1.32.0); Quick Documentation on the compiler builtins (1.33.0 — `Ctrl+B` on `WriteLn` cannot
go anywhere, `Ctrl+Q` says why). Then, testing 1.33.0: the member popup on the dot, with parameters, types,
icons and the documentation card beside it (1.34.0); then Parameter Info opening by itself after a method is
chosen, and the expected type ranking the candidates inside the parentheses (1.35.0). Left out there, by API
status: a documentation card for a *builtin* inside the popup (`LookupElementDocumentationTargetProvider` is
experimental).

## Cheap and immediately visible — done in 1.10.0

All three shipped, and the third turned out to be a defect rather than an addition:

- **Optimize Imports** removes unused and duplicated `uses` entries, deciding by name rather than by
  resolution so that a failed lookup can never become a suggestion to delete an import the compiler
  needs.
- **Sixteen live templates**, expanding in code and staying ordinary words in comments and strings.
- **The Code Style page** had offered spacing switches since Milestone 3 and the formatter ignored every
  one of them. They are honoured now.

~~What remains in this class: **postfix completion**~~ — shipped in 1.18.0 on the platform's own
`postfixTemplateProvider` engine: seven keys, gated by statement position and, where the text depends on
it, by type. `.begin` was dropped as not a transformation; `.var` is Introduce Variable already.

## Worth doing, but not cheap — do not let the grouping fool you

The refactorings of §14.4 shared infrastructure with Rename and Introduce Variable, but each needed its
own analysis and its own safety net. All of them have shipped, between 1.12.0 and 1.25.0:

- ~~**Safe Delete**~~ — shipped in 1.19.0 on the platform's `SafeDeleteProcessorDelegate`: the search and
  the conflict UI were the platform's; the plugin's part was the unit of deletion (wrapper, section) and
  the one usage a search cannot see, a property's accessor clause;
- ~~**Change Signature**~~ — shipped in 1.23.0: both halves, every call site, the overrides; the result
  type and procedure↔function stay read-only;
- ~~**Extract Routine**~~ — shipped in 1.24.0 with a deliberately conservative analysis: occurrence
  order and "used elsewhere", no control flow;
- ~~**Override Methods**~~ — shipped in 1.17.0: the ancestor chain is walked nearest-first, a method is
  keyed by name and arity, and `TObject`'s virtuals come from a built-in table because `System` never
  resolved — it does since 1.32.0 (`PascalImplicitUnits`); replacing the table with the real `TObject` is a
  small follow-up, as is rooting the type hierarchy (`Ctrl+H`) at `TObject`;
- ~~**Generate accessors**~~ — shipped in 1.12.0, extended through 1.16.0; see below.

**Formatter wrapping and alignment** belongs here too: exposing options is cheap, deciding where to break
a line is not.

## Before it can be published

- **Confirm the CI actually runs.** `build.yml` and `compatibility.yml` exist and `docs/HISTORY.md` records
  them as never executed — no authenticated access was available. `main` was pushed with everything up
  to 1.16.0 on 2026-11-01, which is the first push that can have triggered `build.yml`; the Actions tab
  settles it, and nobody has looked yet. Green there would be the first time this code was built by
  anyone but us.
- ~~**Generate property/accessors**~~ — shipped in 1.12.0, from the Structure View and `Alt+Insert`;
  extended in 1.15.0 to adding a field, adding a property to a class that has neither, and creating a
  derived class in a new unit, reachable from the class diagram as well. Of §14.4, **Override Methods**
  shipped in 1.17.0, **Safe Delete** in 1.19.0 and **Move declaration** — between the two sections of a
  unit — in 1.20.0, **Change Signature** in 1.23.0, **Extract Routine** in 1.24.0 and **Move to another
  unit** in 1.25.0. §14.4 is complete.
- **Keep `platformVerifyVersions` honest.** It names every IDE build in use beside the compile target
  (2026.2.4, 2026.3 and 2026.3.2 today). An IDE upgrade that nobody reflects there silently narrows the matrix — and
  the verifier does not see run-time threading rules anyway: 2026.3's paint-time lock prohibition was found
  by installing the ZIP, not by `verifyPlugin`. A new build gets a manual pass too.
- **An update source for the plugin.** Since 2026.3 the IDE asks, for a plugin installed from disk, «Unable
  to identify where … was installed from. Choose where it came from to receive updates». Two ways out: the
  Marketplace, or a custom plugin repository — an `updatePlugins.xml` served from the GitHub repository
  (Pages or Releases) that the user adds once under *Manage Plugin Repositories*. The second is a day's work
  and does not depend on the Marketplace review; it also gives the ZIP installs an upgrade path.
- **Cross-platform.** Toolchain detection, run configuration, path handling and the debugger (GDB/MI,
  Linux x86_64 by decision) are exercised on Linux only. §22.7 asks for Windows and macOS, which differ in separators, executable suffixes and conventions.
- **A corpus baseline in CI**, so a grammar change cannot quietly regress the numbers. They are measured
  by hand today.
- **The Marketplace package**, mostly done in 1.11.0: the plugin has a name that will not be confused
  with its neighbours, an icon, a listing description, vendor contacts, and release notes generated from
  the changelog; signing and publishing are configured and inert until their credentials exist. What is
  left is not in the repository — **screenshots, category and tags, and the first upload**, which creates
  the listing and fixes the plugin ID forever.
- ~~**Decide `until-build`.**~~ **Half settled, 2026-10-31.** The verification matrix was widened
  instead of bounding the declaration: `verifyPlugin` now checks `262.8665.337` (the compile target)
  and `262.11879.100` (2026.2.4, the build actually in use), both `Compatible`. So the claim is no
  longer unverified *within the 262 branch*. `until-build` stays unset, which still promises branches
  nobody has seen — bounding it, or adding the next branch to the matrix when one appears, remains a
  decision. What changed is that the promise and the evidence now overlap.
- **Two sandbox checks that no light test can stand in for**, both recorded rather than hidden: that the
  synthetic library really lands in the project's search scope, and that a project created by the wizard
  really comes up with a live module. Both links broke at some point precisely because only the pieces
  on either side of them were covered.

## PasBuild and Blaise — decided 2026-12-07 (ADR-0004), shipped in 1.47.0

Asked for by the owner. Planned as three releases, shipped as one (the owner's choice); in this order; the measurements they rest on are in ADR-0004 and in
`docs/HISTORY.md` (2026-12-07).

1. **PasBuild with FPC** — *released in 1.47.0*: the reader, the reactor,
   the import with its action, PasBuild goals as a run configuration with clickable errors, Run and Debug
   through `pasbuild compile`, the executable in Settings are done and tested against PasBuild 1.11.1
   (`PasBuildIntegrationTest`); the import asks `pasbuild resolve --offline` and indexes dependency
   sources outside the project as a second library; a banner on `project.xml` offers Import and Reload; the
   New Project wizard has a PasBuild layout; *Test toolchain* reads PasBuild's version. **Still open:**
   the owner's manual pass in the IDE (import of a multi-module project, the banner, the wizard,
   Run, Debug). The minimum supported PasBuild is 1.10.0, measured after the release
   (the integration tests against 1.9.0 … 1.11.1). The plan was: a hardened reader of `project.xml` (modules, source and test directories,
   profiles, declared compilers); an explicit Import/Reload that marks source and test roots and excludes
   `target/`, refined by `pasbuild resolve` when the tool is there; PasBuild goals as a run configuration;
   "build with PasBuild" for Run and Debug behind a `PascalProgramBuilder` seam; the executable in Settings;
   a PasBuild layout in the New Project wizard.
2. **Blaise as a toolchain** — *released in 1.47.0*: the
   `PascalCompilerDriver` seam with fpc behind it unchanged; the Blaise driver (probe, command line, JSON
   diagnostics, library sources from `blaise.cfg`, predefined symbols, no implicit units); the compiler
   choice in Settings; Debug refuses with the reason; a PasBuild import proposes the declared compiler and
   every PasBuild run passes `--compiler`. Tested against Blaise 0.16.2 (`BlaiseIntegrationTest` 8, plus one
   in `PasBuildIntegrationTest` with both tools). **Still open:** the owner's manual pass in the IDE (choose Blaise, Test toolchain, Run a program, a
   failing build, import of a project that declares `blaise`).
3. **The Blaise dialect** — *released in 1.47.0*, per file and
   in both directions (ADR-0005): what Blaise adds is read, what Blaise lacks is refused, the compiler's own
   names are Blaise's — in a Blaise project only. Blaise's sources read as Blaise: **165 of 165 files clean,
   202 377 lines** (125 of 162 before), measured with `PASCAL_CORPUS_MAX_LINES=100000`: the default limit of
   20 000 lines skips the compiler's three largest files, 80 000 lines between them. fpcsrc read as Free Pascal:
   **5129 of 7595 clean (67.53%), 17 325 error elements, 5.67 per 1000 lines** — from 4742 (62.44%) and
   18 878 at 1.44.1, every point of it from three Free Pascal fixes the measurement found (`asm` routine
   bodies, `E = class(TObject);`, `file of T`), none from the dialect: the numbers were identical across
   every dialect commit. Measure with `PASCAL_CORPUS_COMPILER=blaise PASCAL_CORPUS_DIR=<blaise>/… ./gradlew
   corpusTest`. **1.51.0** went through what that corpus does not use — Blaise's RTL and standard library are
   written in a narrow part of the language. A wider one was built for it: the compiler's tests, the manual's
   examples and the owner's Blaise sources, keeping only what `blaise --check` 0.16.2 accepts — **487 files,
   270 861 lines: 471 clean before, 487 of 487 after**. Read now: static properties and sections, attributes
   before types and variables, capture lists, local sections and richer parameters in lambdas, `TList<>`,
   `sar`, `&7_55`, `{$EMBED}`. Marked with their reason, the declaration kept: some forty forms Blaise
   refuses (`class function`, calling conventions, untyped parameters, `Exit()`, reserved names…). The
   editor follows: keywords, postfix, templates, rename, documentation cards, the type of an untyped lambda
   parameter. fpcsrc after 1.51.0: **5188 of 7595 clean (68.31%), 17 122 error elements, 5.60 per 1000
   lines** — the gain is two Free Pascal fixes found on the way (the width of a `Write` argument, `var` among
   class members), and the number did not move across any of the eight dialect commits. **Decided by the
   owner (2026-12-10): the directives are marked.** Blaise 0.16.2 reads six directives and passes over the
   rest in silence — `{$IF}`, `{$ELSEIF}`, `{$IFOPT}`, `{$IFEND}`, `{$I file}`, `(*$…*)`; each carries a
   warning in a Blaise project and the dead branches are the ones the compiler skips (an `{$IF}` opens
   nothing, so its `{$ELSE}` branch is skipped and its `{$ENDIF}` closes the enclosing `{$IFDEF}`). To
   revisit when the supported Blaise moves to 0.17, whose grammar makes them errors. **Open, smaller:** a lambda passed as an argument has untyped parameters; a routine
   named `Break` is not marked; 65 of Blaise's own names have no documentation card (not measured); what
   Blaise refuses for its meaning rather than its shape is the compiler's to say. **Owner's pass — done for 1.51.0** (2026-12-10, after the release: ZIP installed in the IDE in use, a Blaise project tried; reported as working). What it was meant to cover: open a Blaise project in the IDE (highlighting
   of a `'''` string, a lambda, `with` refused, `Int32` resolved, switch the compiler back and forth).

Left out on purpose, to be picked up when asked for: debugging Blaise programs through `pdr-dap`; a tool
window of PasBuild goals; the dependency tree; `publish` and registries; one IDE module per PasBuild module.

## Pascal Server Pages — asked for on 2026-12-07, editor support shipped in 1.48.0

`.psp` pages open with two trees, Pascal and HTML (`docs/HISTORY.md`, 2026-12-07). The server is the owner's
separate project and is still a prototype, so what follows waits for its format and its API to settle:

- ~~**The names the server provides.**~~ Completed and resolved since 1.49.0 (owner's request, 2026-12-10),
  from a copy of the server's member lists bundled in the plugin (re-transcribed from the Blaise server on 2026-12-19, dates included); unknown names stay silent by the owner's
  choice. **Still open:** the objects a site adds itself (`pspbean`) — a declarations file the project
  points to would cover them; `before.psp` and `<!--#include-->`, whose declarations every page sees on the
  server and the editor does not; *checking* names, which needs all three first. The bundled copy follows the
  server by hand: `PSP_SERVER_SOURCE=<server> ./gradlew test --tests '*PspServerApi*'` says when it is behind.
- **Exactness of the two block kinds**: a statement in `<%! %>` reported, a `<%! %>` inside a spanning
  statement accepted — each is what the server's translator does.
- **The rest of the interpreter's subset** (re-measured on the Blaise server, 2026-12-19; `Exit(value)` and a
  declaration in a `<% %>` block are reported since). The forms are reported from a measurement
  (`PspScriptSubsetTest`); measured as refused and still silent here: a conversion `T(O)`, two routines of one
  name, `class(TObject)`, `&name`, a record constant, a statement in a `<%! %>` block, and `{$IFDEF}`, which
  the interpreter reads as a comment while the editor greys the dead branch. `private` is the class's alone on
  the server (Delphi's `strict private`): the editor does not check visibility in a page. To be re-measured
  when the server changes its interpreter; what the server reports for the plugin is at the end of its
  `doc/NEXT_SESSION.md`.
- ~~Pascal Script's own builtins instead of Free Pascal's in completion~~ (1.49.0, measured); formatting; a run
  configuration for the development server. None is planned until asked for.

## Deliberately not planned

- **LFM/DFM awareness and a form designer** (P4). A separate product, not a feature.
- **The Delphi toolchain** (`dcc32`/`dcc64`). Out of scope by §3.1 and unchanged.
- **Writing Lazarus project files** (§16.7). Frozen until round-trip tests, a diff preview and backups
  exist. It is the only place the plugin could damage files it did not create.

## Suggested order

1. ~~Debugger — Linux/GDB, breakpoints through locals~~ — 1.37.0; the slices above continue it, one per release.
2. ~~Conditional compilation in the indices~~ — done in 1.26.0–1.28.0; what is left of it is listed above.
3. ~~Optimize Imports, live templates, Code Style page~~ — done in 1.10.0.
4. Everything else, in a 2.1.

---

# Appendice — classi di priorità, decisioni aperte e rischi

Le sezioni che seguono vengono da `CLAUDE.md` §30, §33 e §34. Il corpo del documento sopra è la
versione opinata e datata: dice cosa fare **adesso**. Questa appendice è la classificazione di lungo
periodo, utile per collocare una richiesta nuova senza riaprire la discussione.

Dove si sovrappongono, il corpo sopra vince: è più recente.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`.

---

# 30. Backlog prioritizzato

## P0 — Bloccante

- bootstrap 2026.2.0.1;
- Java 25;
- lexer/parser;
- PSI;
- no crash;
- build/install;
- test.

## P1 — Valore core

- stubs;
- resolution;
- navigation;
- completion;
- find usages;
- rename;
- FPC build/run.

## P2 — Adozione

- Lazarus import;
- formatter;
- docs;
- inspections;
- quick fixes;
- ~~project templates~~ — 1.50.0: the New Project wizard asks for the compiler (Free Pascal or Blaise) and
  its path, PasBuild, and what the project starts with (program, library, two PasBuild modules, nothing).
  File templates beyond those four shapes are not planned.

## P3 — Avanzato

- generics completi;
- helper;
- conditional compilation accurata;
- include semantic;
- optimize uses;
- advanced refactoring;
- debugger.

## P4 — Futuro

- LFM/DFM awareness;
- visual designer interoperability;
- Delphi toolchain;
- remote development;
- Fleet/altre IDE JetBrains se compatibili;
- AI semantic API del plugin.

---

# 33. Decisioni da prendere prima della pubblicazione

Queste scelte non devono essere inventate da Claude Code.

**Decise** (2026-07-26 / 07-28, valori nell'intestazione):

1. nome definitivo → `Active Mind Object Pascal`;
2. plugin ID definitivo → `com.activemind.pascal`, **permanente dopo la pubblicazione**;
3. dominio/package definitivo → `com.activemind.intellij.pascal`;
4. licenza → Artistic License 2.0;
6. riuso materiali I-Pascal → **nessun riuso**, implementazione indipendente (§7.3 di `docs/SPEC.md`).

**Decise** (2026-12-07, ADR-0004): PasBuild come secondo build system e Blaise come secondo compilatore;
ordine PasBuild/FPC → Blaise toolchain → dialetto Blaise; import esplicito, un solo modulo IDE; debug dei
programmi Blaise fuori ambito.

**Ancora aperte:**

5. repository pubblico o privato;
7. supporto Community/Ultimate dichiarato (dal 2026 le edizioni sono unificate: §0-bis punto 4);
8. sistema operativo primario;
9. compatibilità minima oltre 2026.2 — `until-build` è ancora non specificato; la matrice del Plugin
   Verifier copre dal 2026-10-31 entrambi gli estremi del branch 262 (§2.2 di `CLAUDE.md`), quindi la
   promessa è verificata *dentro* il branch e non oltre: bounding o allargamento restano da decidere;
10. strategia Marketplace (upload iniziale, screenshot, categoria e tag restano manuali);
11. governance e maintainer;
12. telemetria, presumibilmente nessuna;
13. politica security disclosure;
14. ~~**i rami condizionali morti: PSI o trivia?**~~ **Decisa il 2026-11-01: trivia** (ADR-0002, 1.31.0). Il
    ramo provatamente morto è un token di trivia per il parser, con la configurazione del file; il testo resta,
    grigio e modificabile, senza struttura. Come Lazarus e Delphi.

---

# 34. Rischi principali e mitigazioni

| Rischio | Impatto | Mitigazione |
|---|---|---|
| Grammatica troppo ampia subito | progetto bloccato | tranche incrementali e golden tests |
| Parser non tollerante | UX inutilizzabile | fixture troncate/error recovery |
| API JetBrains instabili | build rotta | target pinning, API pubbliche, verifier |
| Risoluzione lenta | freeze | stubs, indices, cache corrette |
| Falsi positivi semantici | perdita fiducia | feature conservative e multi-target |
| Conditional compilation | simboli incoerenti | fasi esplicite e config defines |
| Include contestuali | PSI ambiguo | navigation prima, semantica dopo |
| Toolchain cross-platform | bug path/process | command args strutturati e CI OS |
| Riuso I-Pascal senza licenza | rischio legale | clean implementation e audit |
| Debugger | enorme complessità | fette settimanali dalla 1.37.0 (ADR-0003): motore senza piattaforma, provato su `FakeGdb` e gdb vero |
| Refactoring corrompe codice | danno utente | preview, tests, rollout progressivo |
| Scope creep Delphi/Lazarus GUI | ritardi | non-obiettivi chiari |
