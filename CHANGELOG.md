# Changelog

All notable, user-visible changes to the Object Pascal plugin. Format based on
[Keep a Changelog](https://keepachangelog.com/en/1.1.0/); versions follow
[Semantic Versioning](https://semver.org/spec/v2.0.0.html).

Engineering detail — decisions, verified facts and things deliberately left out — lives in
`docs/HISTORY.md`. This file records only what a user of the plugin would notice.

## [Unreleased]

## [1.52.0] — 2026-12-19

Pascal Server Pages follow the server's current version: a page is judged by the interpreter written in Blaise,
with classes and Blaise's dates. Pascal files are read as before, plus one fix.

### Changed
- **Pascal Server Pages follow the server's current version.** A `.psp` page is now judged by the interpreter
  of the server's `main` branch (written in Blaise) and no longer by Pascal Script. A page may declare classes
  — fields, methods, constructors, `virtual`/`override`/`abstract`, `inherited`, properties,
  `private`/`protected`/`public` — and typed constants; `with`, sets and enumerated types, `in`, arrays of a
  fixed length, `goto`, procedure types, `Exit(value)`, a variable with an initial value and a declaration
  written in a `<% %>` block are marked as errors, as that server refuses them. Completion offers the
  interpreter's own names and keywords.
- **The message reads "A Pascal Server Page does not accept …"**, and names its form in single quotes (the
  doubled quotes of the earlier message were a defect).

### Added
- **Dates in a page.** `TDate`, `TTime`, `TDateTime`, `TDuration`, `TInstant`, `TTimeZoneOffset` with their
  fields and methods, `MakeDate`, `ParseDate`, `LocalNow`, `InstantNow`, `DateAddDays`, `IsDate`,
  `IsValidDate` and the rest, `DB.FieldDate`/`FieldTime`/`FieldDateTime`/`FieldInstant`: completed, with
  parameters and navigation. `Now`, `Date` and the two-argument `ParseDateTime` and `IsDate` are gone, as on
  the server.

### Fixed
- **A member after a call is found.** `MakeOuter(1).Inner.Depth`, `M.Make(2).Inner.<Ctrl+Space>` — a chain
  that goes on past what a function returns — lost navigation and completion from the second link on, in
  every Pascal file.

### Known limit
- A site still on the server's `fpc` branch (Pascal Script) is followed up to 1.51.0: from this version its
  pages show as errors forms that compile there.

## [1.51.0] — 2026-12-10

The Blaise release: the rest of the language as Blaise 0.16.2 reads it, what it refuses said where it stands,
and an editor that follows the project's compiler. A Free Pascal project is read as before, plus two fixes.

### Fixed
- **`WriteLn(X:0:2)` is read.** The width and decimals after an argument of `Write`, `WriteLn` and `Str` were a
  syntax error to the editor, in every Pascal file; the statement lost its highlighting and navigation.
- **`var` among the members of a class is read.** `private var FA: Integer;` — the word that says fields follow
  after a nested `type` or `const` section — made the whole class body an error.
- **A member after a specialized type resolves.** `TBox<Integer>.Make` — navigation and completion after the
  closing `>` — found nothing, in Free Pascal projects too.

### Added
- **Blaise: type-level members.** `private static var`, `public static const`, `static property` and a record
  field called `property` are read in a Blaise project, each with its name, navigation and completion.
- **Blaise: attributes before a type and a variable, and capture lists.** `[Table('people')] TPerson = class`,
  `[Weak] Shared: TOwner;` and `procedure [Weak Self] () begin … end` are read in a Blaise project.
- **Blaise: richer lambdas and inferred type arguments.** A lambda may have a local section before its block and
  parameters of a generic type, of an open array, or with a default value; `TList<>.Create()` is read.
- **Blaise: `sar`, octal numbers with separators, embedded files.** `A sar 1`, `&7_55` and a constant whose
  value is `{$EMBED 'file'}` or `{$EMBEDSTR 'file'}` are read in a Blaise project.
- **Blaise: the declarations it refuses are marked.** In a Blaise project `class function`/`class procedure`/
  `class constructor`/`class property` ("write `static`"), `stdcall`, `safecall`, `register`, `pascal`, `export`,
  `dynamic`, `message`, a parameter without a type, `packed array`/`packed set`/`packed class`,
  `class abstract`/`class sealed` and a property's `index`, `stored`, `default 1`, `implements` each carry an
  error saying why, as the compiler would; the declaration is still read.
- **Blaise: refused statements, expressions and names are marked.** A unary `+`, `Exit()`/`Break()`/`Continue()`
  with empty brackets, a block-scoped `var A, B: T`, and a declaration named `Exit`, `Break`, `Continue`,
  `virtual`, `override` or `external` — reserved words in Blaise — carry an error in a Blaise project.
- **Blaise: `Supports` is known without a `uses`.** It was reported as unresolved in a Blaise project.
- **Blaise in the editor.** In a Blaise project completion no longer offers `with`, `resourcestring`, `object` and
  `library` and does offer `sar`, `static` and `reference`; the `.with` postfix key is gone; `static`,
  `reference to` and the `Weak` of a capture list are coloured as keywords; Rename, Change Signature, Extract
  Routine and the new-member dialog accept `with` as a name and refuse `sar`, `Exit`, `virtual`…
- **Blaise skeletons.** In a Blaise project *New | Object Pascal File*, *New Class* and the live templates
  `unit`, `func`, `prop`, `propro` write Blaise: no `{$mode objfpc}`, and `Int32` where Free Pascal's say `Integer`.
- **Blaise: a lambda's untyped parameter has a type.** In `U := B -> B.Count` the parameter takes its type from
  the closure type on the left, so its members resolve, complete and navigate. Known limit: a lambda passed
  as an argument, and `(A, B) ->` when the two positions have different types.
- **Blaise: Quick Documentation for the compiler's own names.** `Ctrl+Q` on `Int32`, `Pos`, `Copy`, `MaxInt`,
  `Exit`… in a Blaise project shows a card that describes Blaise — `Pos` and `Copy` count from zero, `MaxInt`
  is 64 bits wide — for the 75 names measured; the others have none rather than Free Pascal's text.
- **Blaise: the directives are read as Blaise reads them, and the ones it passes over are marked.** Blaise
  0.16 knows `{$IFDEF}`, `{$IFNDEF}`, `{$ELSE}`, `{$ENDIF}`, `{$DEFINE}` and `{$UNDEF}`; `{$IF}`, `{$IFOPT}`,
  `{$ELSEIF}`, `{$IFEND}`, `{$I file}` and the `(*$…*)` form are ignored without a word. In a Blaise project
  each now carries a warning, the body of an `{$IF}` is code whatever its condition says, and the editor
  greys exactly what the compiler skips — which includes the `{$ELSE}` branch of an `{$IF}`. An included
  file no longer lends its declarations to the unit, since Blaise does not read it.

## [1.50.0] — 2026-12-10

A new project is created for the compiler and the build tool you choose.

### Added
- **New Project asks for the compiler and the tools.** *File → New → Project → Object Pascal* now lets you
  choose Free Pascal or Blaise and the path of its executable, the Free Pascal mode and source directory,
  whether PasBuild builds the project (and where `pasbuild` is), and what the project starts with: a console
  program, a library, a program and a library as two PasBuild modules, or nothing. *Test tools* runs what you
  named and shows the versions before the project is created. The project opens with the compiler already
  set, the sources written for it (a Blaise program has no `{$mode}` line; a Delphi-mode project says
  `{$mode delphi}`), and its run configurations ready — for a PasBuild project also the `compile` goal.

### Changed
- A PasBuild project created by the wizard names its compiler in `project.xml` (`fpc` with the minimum
  version, or `blaise`), so importing it no longer depends on the project's setting. The `debug` profile is
  written for Free Pascal only: its options are fpc's.

## [1.49.0] — 2026-12-10

In a Pascal Server Page the server's objects are completed, and completion no longer offers what the page's
compiler does not have.

### Added
- **Completion for what the server gives a page.** In a `.psp` page `Request`, `Response`, `Server`,
  `Session`, `Application` and `DB` are completed, and so are their members after the dot (`Request.Form`,
  `Response.Redirect`, `Server.HTMLEncode`, `DB.Query(…).EOF`…), the query class `TPspQuery` and the server's
  functions (`Write`, `FormatDateTime`, `FormatMoney`, `PasswordHash`, `IsEmail`…), each with its parameters,
  Parameter Info and Go to Declaration. The declarations are the plugin's own copy of what the server
  registers, checked against the server. *Known limits:* the objects a site adds itself (its "beans") and
  what `before.psp` or an included file declares are not known to the editor — which is why an unknown name
  in a page is still never reported as an error.
- **Members are offered after a call**, in every Pascal file: `Data.Query('…').`, `Open('…').` and
  `TFoo(X).` now list the members of what the call returns. The popup used to stay empty there.

### Fixed
- **Completion in a page no longer breaks the page.** Accepting a name that lives in a unit of the project
  could add `uses ThatUnit;` to a `.psp` page, which Pascal Script refuses — the page stopped compiling.
  Names of other units are no longer offered in a page.
- **A page is offered what its compiler has.** The popup in a page listed Free Pascal's names (`WriteLn`,
  `TObject`, `Format`…), which Pascal Script does not know, and keywords of forms it refuses (`class`,
  `uses`, `raise`). It now lists Pascal Script's own (`IntToStr`, `StrToIntDef`, `PadL`, `Trim`, `VarIsNull`…),
  every one checked on the server, and the statement keywords (`while`, `if`, `for`…) that were missing.

## [1.48.0] — 2026-12-07

Pascal Server Pages (`.psp`) open in the editor, judged by their own compiler, Pascal Script.

### Added
- **Pascal Server Pages (`.psp`) open in the editor.** A page is HTML with `<% statements %>`,
  `<%= expression %>` and `<%! declarations %>`; the HTML keeps the IDE's own HTML support (colours, tags,
  completion) and the blocks are read as Pascal — colours, syntax errors, folding, and navigation, completion
  and rename of the names the page itself declares, across blocks: the whole page is one script, as it is for
  the server. The compiler of a page is Pascal Script, which reads far less than Free Pascal: what it refuses
  — classes, pointers, `raise`, `on E: T do`, `for … in`, nested routines, default parameters, typed constants,
  `overload` and the other directives, `uses`, an empty `<%= %>` and more — is an error in the page, named
  ("Pascal Script does not accept class, interface and object types"). *Known limits:* the names the server provides at run time (`Request`, `Response`, `Session`,
  `Server`, `Write`…) are in no source, so they are neither completed nor checked — an unknown name in a page
  is never reported; *Reformat* leaves a page as it is; there is no Run or Debug for a page. Needs the IDE's
  HTML support, which IntelliJ IDEA always has.

### Changed
- **PasBuild 1.10.0 is the oldest supported version.** *Test toolchain* now says when the `pasbuild` it finds
  is older — it used to call anything before 1.11.1 "untested". 1.10.0, 1.10.1 and 1.11.0 were tested and work;
  1.9.0 cannot be asked for a project's dependencies without downloading, so the import's question to it fails.

## [1.47.0] — 2026-12-07

Two tools join Free Pascal: **PasBuild** as a build system and **Blaise** as a compiler, with the editor reading
Blaise's own dialect in the projects that use it. A Free Pascal project that uses neither is read and built
exactly as before. (1.45.0 and 1.46.0 were the working names of the first two steps and were never published.)

### Added
- **Import a PasBuild project** (*Tools → Import PasBuild Project…*). The plugin reads a
  [PasBuild](https://github.com/graemeg/pasbuild) `project.xml` — single projects and multi-module ones, nested
  aggregators included — and marks each module's `src/main/pascal` as sources and `src/test/pascal` as tests,
  excludes each `target/`, and brings the defines of the project and of the profiles you choose, the main source
  and the unit paths into the Free Pascal settings. Everything is shown before it is applied. Running the action
  again reloads: what the previous import added is replaced, what you configured by hand is left alone.
  `project.xml` is never modified and nothing is imported just because a project was opened.

- **Dependencies of a PasBuild project in the editor.** When `pasbuild` is available, the import dialog offers
  (ticked) to ask PasBuild itself: on *Import* the plugin runs `pasbuild resolve --offline` — nothing is
  compiled, nothing is downloaded — and uses its answer for the directories, the defines and the executable.
  Source directories outside the project that the project compiles against (a unit path that leaves it, a
  sibling project) are indexed as a read-only library, **PasBuild Dependencies** under *External Libraries*:
  their units resolve, complete and open with Ctrl+Click. If PasBuild cannot answer — a dependency that is not
  installed, a broken file — the import goes ahead with what `project.xml` says and tells you PasBuild's reason.

- **A banner on a PasBuild `project.xml`.** Open one in a project where none was imported and the editor
  offers *Import PasBuild project…*; after an import, when a file of that project — the root or any module —
  no longer says what it said, it offers *Reload…*. A comment or a reformat is not a change. The banner only
  offers: nothing is imported until you click.

- **New Project → Object Pascal → PasBuild layout.** The wizard writes a `project.xml` (with a `debug`
  profile, so Debug works from the first minute), `src/main/pascal/Main.pas` and `src/test/pascal`, and the
  project opens already imported: sources and tests marked, `target/` excluded, a run configuration that builds
  through PasBuild when `pasbuild` is installed. `pasbuild init` is not run.

- **PasBuild goals as a run configuration** (*Run → Edit Configurations → PasBuild*, or right-click a
  `project.xml` → Run): `compile`, `test`, `package`, `clean` and the other goals, with profiles (`-p`), a module
  (`-m`), verbose and offline switches. A compile error in the console is a link to the file — PasBuild and fpc
  print only its name, so the plugin finds it among the project's sources, and offers no link when two files
  share that name. The `pasbuild` executable is taken from the configuration, else from the `PATH`.

- **Run and Debug through PasBuild.** A Free Pascal run configuration has a new switch, *Build with PasBuild*:
  Run then calls `pasbuild compile` on the imported `project.xml`, with the imported profiles, and starts the
  executable PasBuild produced; a multi-module project is built from its root, libraries first. Debug adds a
  profile of the project (`debug` unless you name another) — PasBuild has no way to pass a compiler flag from
  outside, so the debug information must come from `project.xml`. When that profile is missing, or passes no
  `-g`, Debug does not start and tells you the lines to add. A failed build shows the compiler's error.

- **Settings → Tools → Free Pascal → PasBuild executable.** Optional; empty means the `pasbuild` on the `PATH`.
  *Test toolchain* also asks PasBuild for its version and shows it; a version older than the one the plugin was
  tested with (1.11.1) is reported as untested, not refused.

- **Blaise as the project's compiler** (*Settings → Tools → Free Pascal → Compiler*). Choose
  [Blaise](https://github.com/graemeg/blaise) and set its executable: Run builds with `blaise`, and the editor
  follows the compiler —
  - `{$IFDEF BLAISE}` is live and `{$IFDEF FPC}` is greyed out, with Blaise's own symbols for the target
    (`LINUX`, `UNIX`, `WINDOWS`, `DARWIN`, `FREEBSD`, `CPUX86_64`, `CPUARM64`…);
  - Blaise's standard library and RTL sources, found from the `blaise.cfg` beside the executable, are indexed as
    **Blaise Sources** under *External Libraries*: `uses SysUtils` resolves into Blaise's `sysutils.pas`, not
    Free Pascal's;
  - a failed build reports each error at its file, line and column, also when Blaise names only the unit.

  Everything in the toolchain settings that Blaise has a word for is passed to it: unit paths, library paths,
  the unit output directory, defines, the target (`win64` becomes `windows-x86_64`, and so on) and the extra
  arguments, whole. An extra argument written for Free Pascal is respelled when Blaise has an exact equivalent
  (`-dNAME`, `-Fu`, `-Fl`, `-FU`); any other is passed as written, and if Blaise does not know it the build
  stops with Blaise's own message naming it. *Test toolchain* shows the Blaise version (0.16.0 is the minimum).
- **PasBuild projects that build with Blaise.** Importing a `project.xml` that declares `<compilers>` sets the
  project's compiler to the first one declared — the one PasBuild itself builds with — and the dialog shows it
  before you confirm. A Blaise error in a PasBuild console is a link to the unit it names.
- **The Blaise dialect, in Blaise projects.** When the project's compiler is Blaise, the editor reads the
  language Blaise compiles — and only then: a Free Pascal project is read exactly as before.
  - *What Blaise adds:* multi-line strings between `'''` lines, digit separators (`1_000`, `$FF_FF`),
    lambdas (`X -> X * 2`, `(A, B) -> A + B`), anonymous `function … begin … end` and `procedure … begin … end`,
    `reference to` routine types, a `var Name: Type := value;` among statements, `static` routines, attributes
    on members (`[Weak]`, `[Unretained]`), generic methods (`function TList<T>.Map<R>(…)`). Parameters and
    variables declared this way resolve, rename and complete like any other.
  - *What Blaise does not have* is a syntax error, as it is for the compiler: `with`, `goto` and `label`,
    `resourcestring`, `exports`, `library`, `constref`, `generic`/`specialize`, `object` types, helpers,
    variant records, `absolute`, `file of`, `string[N]`, `class var`, `+=` and its kin, a bare `inherited;`,
    interface GUIDs, program parameters, `uses … in`, `&name`, a global `operator`, and a call written
    without its parentheses (`Run;` — Blaise wants `Run();`). The words Blaise does not reserve (`exports`,
    `label`, `with`…) are ordinary names there.
  - *The names the compiler provides* are Blaise's: `Int32`, `UInt8`, `Float64`, `IntToStr`, `Format`,
    `LineEnding`… need no `uses`, and `Integer`, `Double`, `Char` are reported as unknown. Completion offers
    the same list. Expressions are typed with Blaise's types: an integer literal is an `Int64`, so
    *Introduce Variable* writes a declaration Blaise compiles.

### Changed
- **PasBuild is told which compiler to use.** Every PasBuild run started from the IDE passes `--compiler` with
  the executable set for the project's compiler, so the build and the editor are about the same binary. When no
  compiler executable is set, nothing is passed and PasBuild chooses as it does from a terminal.

### Fixed
- **A routine whose body is an `asm … end` block** is read as a routine with a body: the routines after it are
  no longer lost (it was most of the errors shown in the RTL's assembler units).
- **`E = class(TObject);`** — a class with an ancestor and no body, the way exception classes are declared —
  as the last type of its section no longer takes the routines after it as its methods.
- **`file of T`** is read as a type.
- **`function TList<T>.Map<R>(…)`** written outside its class (Delphi mode) is named `Map` and belongs to
  `TList`; it was named `TList` and belonged to nothing.
- **Setting the Free Pascal sources directory took effect only after reopening the project.** The RTL was
  indexed at the next open instead of when *Apply* was pressed; the same held for a Lazarus import that changed
  the target. Now the sources are indexed at once.

### Known limits
- *Build with PasBuild* is off by default: an existing configuration keeps calling `fpc`.
- A dependency installed in PasBuild's repository (`~/.pasbuild/repository`) is compiled units without
  sources: the build finds it, the editor cannot resolve its names, and the import says which ones.
- A reactor is one IDE module: two PasBuild modules declaring a unit of the same name are ambiguous.
- A directory compiled only on another platform (`<path condition="WINDOWS">`) stays visible in the editor; the
  import says which ones.
- **No debugging of Blaise programs.** The debugger drives GDB, and GDB does not read the debug information
  Blaise emits; Debug says so and does not start. Run works.
- **Two settings have no meaning for Blaise** and are not passed: the compiler mode (Blaise has one dialect) and
  the include paths (Blaise has no include files — `{$I file.inc}` is ignored by the compiler). The run
  configuration shows a warning when include paths are set.
- Only the `blaise.cfg` beside the executable is read for the library sources, not `~/.blaise.cfg`.
- Verified on Linux x86-64 with Blaise 0.16.2; Windows and macOS hosts have not been tried.
- The type of a lambda's untyped parameter is not inferred: features that need it say nothing rather than
  guess.
- Quick documentation has no card for a Blaise intrinsic (the existing cards describe Free Pascal's).

## [1.44.1] — 2026-11-07

### Fixed
- **The class diagram on IntelliJ IDEA 2026.3.** Opening a diagram filled the log with «Plugin to blame: Active
  Mind Object Pascal» threading errors, hovering a node threw out of the mouse handler, and the canvas could
  come up empty. 2026.3 forbids the read/write lock while a component paints, and the Diagrams plugin builds its
  nodes inside the paint: the node's icon and title, every member's label, icon, category and visibility are now
  computed when the diagram model is built and only read while drawing; the tooltip takes its own read action.
  Nothing changes on 2026.2.

### Changed
- The Plugin Verifier matrix now includes 2026.3 (`platformVerifyVersions`), next to 2026.2.0.1 and 2026.2.4.

### Known limits
- On 2026.3 the IDE asks, for every plugin installed from disk, «Unable to identify where … was installed from.
  Choose where it came from to receive updates». That is the IDE's update-source check, not a plugin fault:
  answer *installed from disk*. A custom plugin repository that removes the question is on the roadmap.

## [1.44.0] — 2026-11-03

### Added
- **RTL containers shown as their contents.** A `TStringList` (or a `TStrings` holding one), a `TList`, a
  `TObjectList`, a `TFPList` and a `TFPObjectList` read `TStringList (3 items)` in the Variables view and expand
  into their items: the strings of a string list, the pointers of a list, the objects of an object list with
  their real class and fields. The raw fields are still there, in a *Fields* group under the items. Items
  come a hundred at a time, like arrays.
- **`TDateTime`, `TDate` and `TTime` read as dates and times** (`2026-11-03 10:30:15`), **`Currency` as a
  decimal** (`12.3456`), instead of a count of days and an integer scaled by ten thousand.

### Changed
- The VMT pointer fpc puts first in every object (`_vptr$TOBJECT`) is no longer listed among the fields.

### Known limits
- A list is recognised by its declared class, or by its run-time class for a `TStrings`; a `TList` variable
  holding a `TObjectList` shows pointers. Generic `TFPGList<T>`, `TDictionary` and `TCollection` are not yet
  read.

## [1.43.0] — 2026-11-03

### Added
- **Completion and navigation in the debugger's expression fields.** Evaluate, watches, and a breakpoint's
  *Condition* and *Log* fields are now code resolved in the scope of the frame or of the breakpoint's line:
  typing `Anagrafica.` offers the fields, properties and methods of `TAnagrafica`; the routine's locals and
  parameters, the file's globals and everything its `uses` brings in complete and resolve (Ctrl+click reaches the
  declaration); a name that does not exist is underlined. Only expression words are offered as keywords.

### Changed
- The Evaluate dialog no longer offers the *Code fragment* mode: GDB evaluates expressions, not statements.

### Known limits
- `Self.` has no member completion yet, in the editor as in the debugger. An unresolved name in the field is
  underlined but has no "add unit to uses" fix, which would edit the field instead of the program.

## [1.42.0] — 2026-11-03

### Added
- **Stop on exceptions.** A new entry, *Pascal Exceptions*, in the Breakpoints dialog (Ctrl+Shift+F8), on by
  default: the program stops where an exception is raised, caught or not, with the exception's class and
  message in the debug console and in a balloon, the `raise` line selected in the frames — the RTL frames above
  it are not listed — and the exception object at the top of the Variables view, expandable like any other.
  An exception raised inside the RTL, `StrToInt('abc')` for one, stops at your line that called it. Disable the
  entry to run through exceptions, or set it to log instead of suspending.

### Known limits
- Every raise stops: no filter by class and no "uncaught only" yet. An object raised that is not an
  `Exception` shows its class name only.

## [1.41.3] — 2026-11-03

### Fixed
- **Numeric breakpoint conditions compared nothing.** Since 1.41.0 a condition GDB evaluated itself — `Pos = 3`,
  `I = 1`, `Count = Total` — was run with C semantics, where `=` assigns: the breakpoint stopped on every hit and
  the variable read the compared value ("`Pos` stays 3 on every record"); a condition with `<>` or `and` never
  held. GDB's language is `auto` and is C until the program first stops, which is when the plugin registers the
  breakpoints; it is now pinned to Pascal from the start. Conditions with a string, and those calling a getter of
  another unit, were decided by the plugin and were right.

## [1.41.2] — 2026-11-03

### Fixed
- **Routines of library units are no longer called by the debugger.** `Stream.Position` on a `TFileStream`, in a
  condition or in Evaluate, answered a random number since 1.41.1 and moved the file position: the installed
  RTL's debug information describes `FileSeek`'s `Int64` parameters as `LONGINT`, so GDB passed the wrong
  arguments to the system call. Such a property is now refused with the reason instead; getters and routines
  of your own units — compiled with the debugger's `-gw3` — are still called.

### Known limits
- `TStream.Position` and `Size` on file streams cannot be read in the debugger; a `TMemoryStream`'s `FPosition`
  and `FSize` fields can.

## [1.41.1] — 2026-11-03

### Fixed
- **Getters and routines of other units work in conditions, Evaluate and watches.** `Stream.Position = 3` as a
  condition, or `Stream.Position + 2 = Stream.Size`, never held: `Position` is read through `TStream.GetPosition`,
  a routine of the `classes` unit, and GDB cannot resolve a routine of another compilation unit by name from the
  current frame — although it lists it. The same was true of a getter with logic in any unit of yours (since
  1.38.0 only the main program's worked). Such calls are now evaluated by file scope in GDB's C language mode,
  in one atomic bracket, and their values substituted into the Pascal expression. A condition with such a call
  is decided by the plugin on each hit.

## [1.41.0] — 2026-11-02

### Added
- **Breakpoint conditions**, written in Pascal in the breakpoint's *Condition* field: `I = 3`,
  `(Count > 5) and not Done`, `Anagrafica.IdAnagrafica > 100`. Properties and getters are rewritten as in
  Evaluate. GDB evaluates the condition itself; one that compares a string (`Anagrafica.RagioneSociale =
  'Rossi'`) is decided by the plugin on every hit, which costs a round trip and is a little slower. A
  condition GDB cannot take marks the breakpoint invalid with the reason; one that fails while the program
  runs is reported once and stops anyway.
- **Log breakpoints**: *Suspend: none* with "Breakpoint hit message" or "Evaluate and log" prints to the
  debug console without stopping.
- **Temporary breakpoints** (*Remove once hit*), and **Run to Cursor** (`Alt+F9`): a temporary breakpoint at
  the caret and a continue.

### Known limits
- No hit count: the platform has no field for it. `Length(...)`, indexed properties and routines that cannot be
  called are as unavailable in a condition as in Evaluate.

## [1.40.2] — 2026-11-02

### Fixed
- The debug console no longer opens with `&"warning: GDB: Failed to set controlling terminal …"`. GDB's child
  printed it on the program's terminal because the pseudo-terminal was already another process's controlling
  terminal; the holder now opens it in console mode and leaves it to the program. Output and `ReadLn` input
  are unchanged.

## [1.40.1] — 2026-11-02

### Fixed
- **The debug console shows the program's output again, and sends it input.** `WriteLn` lines never appeared in
  the debug tab's Console: on 2026.2 the platform creates the console but does not attach it to the debug
  process's handler, so the program's terminal was emitting to nobody. The plugin attaches it now; fpc-style
  `file(line,col)` positions in a runtime error are clickable, as in Run.

## [1.40.0] — 2026-11-02

### Added
- **Set Value…** on a scalar in the Variables view, in Evaluate and in watches: integers, floats, booleans,
  chars, enums and pointers are written in place (`30`, `clRed`, an expression such as `N + 1`). Strings,
  records, arrays and objects do not offer it: an AnsiString is reference counted and a write from the
  debugger would not honour it.
- **A breakpoint moves to the line it really stops on.** Put on a line without code — a declaration, the
  blank line before `begin` — it used to stay there with a tooltip naming the real line; now the marker
  moves to that line, keeping its enabled state and suspend policy. A breakpoint already on that line
  absorbs it.

## [1.39.1] — 2026-11-02

### Fixed
- A `String` in a unit without `{$H+}` — a ShortString — showed as `"{...}"` in Evaluate, watches and the
  Variables view since 1.39.0: GDB's variable objects describe a ShortString as an aggregate, and the
  evaluated text (`'20100'`) was no longer asked for. Short strings, and `String[N]`, read as text again.

## [1.39.0] — 2026-11-02

### Added
- **Records, objects and arrays expand in the Variables view, in Evaluate and in watches.** A record shows its
  fields, an object its fields with those of its ancestors alongside (no `TObject` node to open first), a pointer
  to a record the record, an array its elements a hundred at a time with "N more". Strings, sets, enums and
  `nil` objects are leaves. An object reads `TAnimal @ 0x7ffff7f97340`, a record `{X = 3, Y = 4}`.
- **Globals.** The Variables view of a program's main body was empty: a program's variables are globals, which
  GDB does not list as locals. A *Globals* group now holds the file's `var`s — a program's, or a unit's interface
  and implementation — expanded by itself when there are no locals.
- **Locals and arguments are named as the source names them** (`Result`, `Total`, `Values`), not as the debug
  information spells them (`RESULT`, `TOTAL`).

### Known limits
- Values cannot be changed from the debugger yet. Properties are not among an object's fields (the debug
  information has fields only). Each expansion reads GDB afresh; nothing is cached between stops.

## [1.38.1] — 2026-11-02

### Fixed
- The value shown in place of a refused call (`IntToStr(X)` → the value of `X`) carried its explanation in
  the type slot, which the IDE prints in braces *before* the value. It is now a short grey comment after
  it: `12  = Anagrafica.FIdAnagrafica; IntToStr not called: its String result cannot come back from a call
  made by GDB`.

## [1.38.0] — 2026-11-02

### Fixed
- **Evaluate and watches understand properties.** `Anagrafica.IdAnagrafica` answered "Type TAnagrafica has no
  component named IdAnagrafica": GDB reads the debug information, which has fields but no properties read
  through a getter. The plugin now rewrites the expression before asking: a property whose getter merely
  returns a field becomes that field (`Anagrafica.FIdAnagrafica`, strings and records included); a getter
  with logic and a scalar result is called (`GetDoubled(Anagrafica)`); `Self` becomes the `this` GDB knows.
  Methods with a scalar result can be called the same way (`Anagrafica.Score`).
- **A call the debugger must not make is refused, not attempted.** Calling a routine that returns a string,
  a record or an array — `IntToStr(X)`, a getter returning `String` — crashed the program inside GDB. Such a
  call is now refused with the reason, and for a call the value of its argument is shown instead
  (`IntToStr(Anagrafica.IdAnagrafica)` shows `Anagrafica.IdAnagrafica`). As a safety net GDB is told to
  unwind on a signal, so an expression it does evaluate can no longer leave the program broken.
- A type computed from the index before its file was opened lost all its members once the file was loaded;
  found by the rewriter, it could affect any feature that holds a type across that moment.
- GDB's error messages reached the IDE with terminal colour codes; styling is off on the MI channel now.

### Known limits
- Properties with an index, and getters with logic returning a string or a record, cannot be evaluated.
  Intrinsics (`Length`, `High`) are not in the debug information.

## [1.37.0] — 2026-11-02

### Added
- **The debugger, first slice — Linux x86_64 with GDB.** The *Debug* button on a *Free Pascal* run configuration
  builds with debug information (`-g -gw3 -O-`, after your own extra arguments so they do not undo it), starts
  the program under GDB and stops on your breakpoints. Line breakpoints in Pascal files, added or removed
  while the program runs too; a breakpoint on a line without code is reported on the line GDB chose. Continue,
  pause, stop; step over, into and out — *into* stays in your own code and skips the RTL. The call stack with
  a click to every frame; the variables and arguments of each frame, with strings shown as text and objects
  with their type. The program's own console: output as it is written, and what you type reaches `ReadLn`.
  Stop ends GDB and the program together; a program that exits by itself reports its exit code.
- **GDB executable** in *Settings | Tools | Free Pascal*: empty means the `gdb` on PATH; the page says
  which one it found.
- Evaluate and watches work for what GDB's Pascal expression parser understands: variables, fields, indexing,
  arithmetic, case-insensitively.

### Known limits (next slices)
- Records, classes and arrays are shown as GDB prints them (`{X = 3, Y = 4}`); their fields do not expand
  yet. No conditional breakpoints, no Run to Cursor, no stop on exception. Properties (`List.Count`) and
  intrinsics (`Length(S)`) cannot be evaluated: they are not in the debug information. Linux only.

## [1.36.0] — 2026-11-02

### Added
- **Five forms from the parser's long tail**, found by measuring the Free Pascal sources: string literals
  joined by juxtaposition (`'Hello'#13#10'World'`, `#27'['`); the `absolute` clause and the variable directives
  `cvar`, `export`, `external`, `public` after a declaration; the C-style compound assignments `+=`, `-=`, `*=`,
  `/=` (on by default in `objfpc`); a calling convention written after a procedural type
  (`TCallback = procedure(Buf: PChar); cdecl;`); and a unit whose `implementation` holds a `uses` clause and
  nothing else before `initialization`, which used to lose its initialization section as an error. Two more
  from the first corpus run of this release: a calling convention after a procedural *variable*
  (`Hook: procedure(X: Integer); cdecl;`) and enumeration values assigned with `:=` (`mBase := 200`).
- The compound assignments count as assignments everywhere `:=` did: formatter spacing, data flow in Extract
  Routine, the expected type ranking in completion (`A += <caret>` expects `A`'s type).
- The stub version moved to 15 (a grammar change), so the first start after updating reindexes once.

## [1.35.0] — 2026-11-02

### Added
- **Parameter Info opens by itself after choosing a method.** Picking `WriteDWord` from the popup writes
  `Stream.WriteDWord()` with the caret inside and shows `d: Cardinal` at once — the parameter the caret is in,
  highlighted, following the caret from argument to argument — as typing `(` already did.
- **Inside the parentheses, the expected type ranks first.** In `Show(<caret>)` the variables of the first
  parameter's type come first, in `Show(1, <caret>)` those of the second; on a method call the same. Ranking
  only, never filtering: everything stays offered, and when two overloads disagree on the type at that position
  the list keeps its ordinary order.

## [1.34.0] — 2026-11-01

### Added
- **The member popup opens on the dot.** Typing `Stream.` shows the members of `Stream` at once — methods with
  their parameters, properties and fields with their declared type, inherited members, each with an icon — no
  `Ctrl+Space` needed. A dot in `3.14`, `0..3`, `end.`, a comment or a string opens nothing.
- **Documentation beside the popup.** Every completion item built from a declaration carries it, so the
  documentation card (automatic, or `Ctrl+Q` on the selected item) shows the signature, the comment above the
  declaration, its kind and its file — the same card `Ctrl+Q` shows in the editor.
- Choosing a method with parameters from the popup inserts `()` and leaves the caret inside; a parameterless
  one gets no parentheses. Fields and properties show their type (`Int64`) instead of the word `field`.

### Known limit
- A compiler builtin in the popup (`WriteLn`) has no documentation card: the platform's hook for that is
  experimental and the plugin does not use experimental API. `Ctrl+Q` on it in the editor works (1.33.0).

## [1.33.0] — 2026-11-01

### Added
- **Quick Documentation for the compiler builtins.** `Ctrl+Q` on `WriteLn`, `Length`, `SetLength`, `Inc`,
  `Exit`, `High`, `Integer`, `Pointer`, `MaxInt` and the rest of the names the compiler provides without a
  declaration shows the signature, a description and the reason `Ctrl+B` has nowhere to go. Shown only when the
  name does not resolve: with the FPC sources configured, `Abs`, `Pi` or `TObject` are real declarations and
  their own documentation wins.

## [1.32.0] — 2026-11-01

### Added
- **The implicit `System` unit** (and `ObjPas` in the `objfpc`/`delphi` modes). Every file imports them as the
  compiler does, before its `uses` clause: `Halt`, `ParamStr`, `Pi`, `TObject`, `TClass`, `IUnknown` and the rest
  of `System`'s interface resolve and complete without being named. A class that names no ancestor descends from
  `TObject`, so `Ctrl+B` on `.Free`, `.Create`, `.ClassName`, `.InheritsFrom` lands in `objpash.inc` for any class —
  yours or the RTL's — on both the PSI and the stub path.
- The forms the `System` unit is written with: `string[N]` (the short string with a length), codepage strings
  (`type AnsiString(CP_UTF8)`), a global `property` at unit level, and bracketed routine directives
  (`[public, alias: 'FPC_SysEntry'];`).
- The stub version moved to 14 (the type stubs now record whether they are a class, an object, an interface or a
  record), so the first start after updating reindexes once.

## [1.31.0] — 2026-11-01

### Changed
- **A conditional branch the configuration proves dead is skipped by the parser** (ADR-0002, decided with
  the project owner). Its text stays in the file, greyed out and editable, but as one opaque block: no
  structure, no completion, no rename inside it. In exchange the live branch parses alone, so a conditional
  *inside* a construct — `Array[0..{$ifdef CPU16}32766{$else}32767{$endif}]`,
  `({$IFDEF FPC_HAS_CONSTREF}constref{$ELSE}const{$ENDIF} IID: TGUID)` — no longer breaks the declaration
  around it. This is what Lazarus and Delphi do. A branch the plugin cannot decide is still parsed on both sides.
- **The standard classes resolve.** `sysutilh.inc` and `classesh.inc` now parse to their end: `Ctrl+B`,
  completion and Parameter Info work on `Exception`, `TStream`, `TStringList`, `TFileStream` and their
  methods (`Exception.CreateFmt`, `TStringList.Add`, …).
- **A forward declaration no longer hides the class.** `TStream = class;` followed by the complete
  declaration used to win every lookup by name: `Stream.Read` found no member and `Ctrl+B` landed on the
  one-liner. The complete declaration is preferred everywhere a name is looked up.

### Added
- `array of const` parameters and `class property` declarations. A visibility word after a nested `type` or
  `const` section is no longer reported as an error, and a type or constant still being typed (`TFoo` without
  its `=`) no longer costs the declarations after it.
- The stub version moved to 13, so the first start after updating reindexes once.

## [1.30.0] — 2026-11-01

### Added
- **Four type forms the RTL headers are written with**, each of which used to stop the parse of the whole
  `type` section after it: `TFileName = type string;` (a distinct type), `TExceptionClass = class of Exception;`
  (a class reference), an interface GUID given as a constant (`interface [SGUIDObserved]`) or a literal, and
  **variant records** (`case Kind: Integer of 0: (Lo, Hi: Word); …`, nestable, with empty branches). Fields in a
  variant branch are members: `R.Lo` resolves and completes.
- **`type` and `const` sections inside a class body** (`TFPList` declares `TDirection` and its constants that
  way). A nested constant is a member: `TFPList.DefaultCapacity` resolves.
- The stub version moved to 12 (a grammar change), so the first start after updating reindexes once.

### Known limit
- `sysutilh.inc` and `classesh.inc` still do not parse to the end: what stops them now is a conditional
  *inside* a construct — `array[0..{$ifdef CPU16}32766{$else}32767{$endif}]`,
  `QueryInterface({$IFDEF FPC_HAS_CONSTREF}constref{$ELSE}const{$ENDIF} IID: TGUID; …)` — where both branches
  reach the parser. `Exception`, `TStringList`, `TFileStream` and their methods therefore still have no
  declaration to go to. This is a design decision, not a grammar fix (`docs/ROADMAP.md`, open question 14).

## [1.29.0] — 2026-11-01

### Added
- **Hint directives on declarations.** `deprecated` (with or without a message), `platform`, `experimental`,
  `unimplemented` and `library` are accepted after a constant, type, variable or record/class field, alone or
  stacked (`platform deprecated;`), as they already were on routine headings. The RTL uses them freely:
  `TSearchRec.Time` in `filutilh.inc` carries `deprecated 'use TimeStamp instead'`, and that single field used to
  stop the parse of the whole fragment — so `FileExists`, `FileOpen`, `FileAge`, `FindFirst` and the rest of
  the `SysUtils` file API had no declaration to go to. `Ctrl+B` on them now lands in `filutilh.inc`.

### Fixed
- **A broken field no longer costs the whole record.** A record body tolerates a stray `;` between members,
  as a class body already did, so error recovery after an unparsable field keeps the fields, methods and
  properties that follow — and the declarations after the record. In `TSearchRec` the field that still does
  not parse is `FindHandle : {$ifdef …}Pointer{$else}THandle{$endif};`: a conditional *inside* a type, where
  both branches reach the parser. That field is reported as an error and everything around it is kept.
- The stub version moved to 11 (a grammar change), so the first start after updating reindexes once.

## [1.28.1] — 2026-11-01

### Fixed
- **Go to Declaration on a name a unit exports through an include.** `Ctrl+B` on `IntToStr`, `ExtractFileExt`
  or any other routine the RTL declares in an `.inc` fragment said "Cannot find declaration to go to",
  while completion offered the same name: resolution looked only in the used units' own files, and the
  declaration's text is two includes below `sysutils.pp`. The lookup now covers every fragment a used unit
  includes, for navigation, overload resolution and Parameter Info alike.

## [1.28.0] — 2026-11-01

### Changed
- **The indices honour conditional compilation.** A declaration inside a branch the configuration proves
  dead gets no stub: it does not resolve from another unit, is not offered by completion or Go to Symbol,
  does not appear in the class hierarchy, and inside its own file a name resolves past it to the live
  declaration. A symbol that exists only under `{$IFDEF WINDOWS}` no longer answers when building for
  Linux. What the plugin cannot decide — an unknown symbol in a library file or an include fragment,
  `{$IF declared(…)}`, `{$IFOPT}` — keeps both branches, as before.
- **Changing the target, the mode or the defines rebuilds the indices at once**, from Settings or from a
  Lazarus import: the stubs of every Pascal file are recomputed and the open editors reparsed, so
  navigation agrees with the editor without reopening the project. Expect a pause proportional to the
  number of Pascal files, the RTL included.
- A `{$I file.inc}` inside a dead branch contributes no declarations to the including unit.
- First start after the update reindexes Pascal files once (`stubVersion` 10).

## [1.27.0] — 2026-11-01

### Added
- **Target and defines in Settings › Tools › Free Pascal.** Target OS and CPU (empty means the host) and
  the conditional defines passed to fpc as `-d`. Applying them re-evaluates every `{$IFDEF}` in the open
  editors at once; the RTL directories indexed follow the target as before.
- **The compiler's predefined symbols are known.** `LINUX`, `UNIX`, `CPUX86_64`, `CPU64`, `ENDIAN_LITTLE`,
  `FPC`, `VER3_2`, `FPC_OBJFPC`, every `FPC_HAS_*` feature flag, `FPC_FULLVERSION` and the other version
  macros (3.2.2 baseline) — the list `fpc -va` prints, per target, mode and CPU. `{$IFDEF WINDOWS}` is grey
  on Linux without configuring anything; `{$IFDEF FPC_HAS_FEATURE_ANSISTRINGS}` is live.
- `-dX` flags written in the extra compiler arguments count as defines.

### Changed
- **Two readings of an unmentioned symbol.** In a unit, program or library of the project a symbol that
  neither the configuration nor the compiler defines is undefined, as fpc would conclude. In a file of the
  Free Pascal sources and in an include fragment it is unknown, and neither branch is greyed: the RTL
  tests symbols the compiler sets internally and symbols other includes define, and a fragment does not
  know its includer's defines. What *is* known — another OS, another CPU, another version, another mode —
  stays decidable everywhere.
- Importing a Lazarus project now applies the imported target and defines to the editor immediately.

## [1.26.0] — 2026-11-01

### Added
- **`{$IF expr}` and `{$ELSEIF expr}` are evaluated**: `defined(X)`, `undefined(X)`, a bare symbol, `not`,
  `and`, `or`, `xor`, parentheses, `true`/`false`, and comparisons between numbers and the version macros
  (`FPC_FULLVERSION >= 30000`). A condition the plugin cannot decide — `declared(…)`, `sizeof(…)`,
  `option(…)`, `{$IFOPT}` — leaves both branches alone rather than guessing. `{$MODE X}` defines `FPC_X`.

### Fixed
- An `{$IF}`, `{$IFOPT}` or `{$ELSEIF}` no longer closes the *enclosing* conditional: each opens a frame of
  its own, so the `{$ENDIF}` that follows it closes it and not the `{$IFDEF}` around it. Before, code after
  such a construct inside an `{$IFDEF}` was judged as if it were at top level.
- A `{$DEFINE}` written inside a top-level inactive branch is no longer applied. Only a *nested* dead branch
  used to suppress it.
- The greyed-branch message now says why the branch is dead: `'X' is defined in this configuration` under an
  `{$IFNDEF X}`, `an earlier branch of this conditional is the active one` under an `{$ELSE}`. It used to say
  `'X' is not defined` in both cases.

### Changed
- Branch evaluation runs on the lexer over the file's text instead of walking the whole PSI tree for a
  handful of directive leaves — the same pass per highlighting, a fraction of the allocations.

## [1.25.0] — 2026-11-01

### Added
- **Move to another unit.** `F6` (or *Refactor | Move…*) on a routine, type, constant or variable declared
  at unit level: choose the destination unit and the declaration moves — a routine's heading into the
  target's interface and its body into the target's implementation, a class together with every one of
  its method bodies, a constant into the target's `const` section when that is the last one there. Every
  file that still names the declaration gets the target in its `uses`, in the interface clause when it
  names it there and in the implementation clause otherwise, so no new cycle of interface imports is
  created; the target imports the units the moved text draws on, the source included when the text uses
  something the source still exports. A preview lists the references when they live in other units. The
  move stops with a conflicts dialog when the target already declares the name, when the moved text uses
  something the source keeps private, when the target is not a unit, or when the two interfaces would have
  to import each other. One undo restores both files.

## [1.24.0] — 2026-11-01

### Added
- **Extract Routine.** *Refactor | Extract | Routine…* (`Ctrl+Alt+M`) on selected statements of one
  block, or on one expression. The selection becomes a routine placed right before the one it came from
  — or a `private` method of the class, declared in the class body and defined after the class's last
  method, when taken from a method; a program's main block gets the routine before `begin`. Parameters
  come from how the selection uses each local or parameter of the enclosing routine: read only, by
  value; written and still needed afterwards, `var`; written before it is read and never needed again, a
  local of the new routine. An argument passed to a `var` parameter, a `for` control variable and the
  builtins that write their argument (`Inc`, `SetLength`, `Val`, …) count as writes. An expression
  becomes a function whose result type is the expression's. The selection is replaced by the call.
  Refused, with the reason shown, when the result would not mean the same: a partial statement, `Exit`
  or `Halt`, a `Break`/`Continue` whose loop stays behind, `goto`, `Result` in a function, `inherited`,
  a selection inside `with`, a nested routine, a variable whose type cannot be written in a parameter
  list, an expression whose type is not known, or a name already in scope.

## [1.23.0] — 2026-11-01

### Added
- **Change Signature.** *Refactor | Change Signature…* (`Ctrl+F6`) on a routine — its heading, its body or
  a call to it. Add, remove, reorder and rename parameters, change their type or their passing mode
  (`const`, `var`, `out`, `constref`); a new parameter takes a default value in the heading or a value
  written at every existing call. Both halves of the routine are rewritten, every call in the project is
  updated — a call without parentheses gets its argument list — and, with the checkbox on, so are the
  overrides in descendant classes together with their `inherited` calls. Changing an override changes the
  method it overrides: the root of the chain is what the dialog shows. A usage preview opens when calls
  live in other units, and a conflicts dialog stops the refactoring for a duplicate or invalid name, a
  default before a mandatory parameter, a name a body already declares, or a call that could also mean
  another overload. `A, B: Integer` stays grouped when the two still match. Operators and the result type
  are not changed here.

## [1.22.0] — 2026-11-01

### Added
- **`inherited Foo(x)` is a reference.** Go to Declaration reaches the ancestor's method — the nearest
  one that declares the name, across units, with overloads told apart by the number of arguments. Find
  Usages of a virtual method now lists the `inherited` calls in its overrides, and renaming it renames
  them. A bare `inherited;` navigates to the method it overrides.

### Changed
- The indices are rebuilt once at the first start after the update: the grammar changed to carry the
  reference, so the stub version moved from 8 to 9. Nothing else changes in what is indexed.

## [1.21.0] — 2026-11-01

### Fixed
- **The members of a class now resolve inside its method bodies.** In `procedure TFoo.Bar;` a bare
  `FCount`, `Helper` or `Count` is the field, method or property of `TFoo` — or of an ancestor, across
  units, with Pascal's visibility rules (`strict private` never, `private` within the unit). Until now
  these names resolved to nothing, so Go to Declaration did not go, Find Usages and Rename missed every
  use inside the class's own methods, completion did not offer the members there, and **Safe Delete
  removed a field used only by its methods without reporting a conflict**. Nested routines of a method see
  the members too; a parameter or a local of the same name still wins, as in the compiler.

## [1.20.1] — 2026-11-01

### Fixed

- **Override Methods was missing from the Structure View and `Alt+Insert` menus.** The 1.17.0 action
  worked from the diagram only: its menu entry had no text, and the IDE leaves an action without text
  out of every menu. *Generate | Override Methods…* now appears on a class, in both places, as described.

## [1.20.0] — 2026-11-01

### Added
- **Move a declaration between the interface and the implementation.** `Alt+Enter` on a routine, type,
  constant or variable declared at unit level offers *Move to interface section* or *Move to
  implementation section*, whichever applies, with a preview. For a routine the body stays where it is:
  moving to the interface copies the heading — directives included — after the last interface
  declaration; moving to the implementation removes the heading, and a comment written above it follows
  it to the body. A type, constant or variable moves with its comment; the last entry of a section takes
  the keyword along so none is left empty; into the interface it joins a section of the same kind when
  that is the last declaration, and into the implementation it goes right after the `uses` clause, before
  anything that might refer to it.
  Refused, with the reason shown, when the move would change what compiles: a heading that would expose a
  type the implementation keeps private, a symbol from a unit named only in the implementation `uses`, a
  declaration another unit still uses, a routine with no body to leave behind, a routine already declared
  in the interface. Methods are not offered — a method belongs to its class.

## [1.19.0] — 2026-11-01

### Added
- **Safe Delete.** *Refactor | Safe Delete* (`Alt+Delete`) on a routine, a type, a constant, a property,
  or a variable or field that declares a single name. Usages are searched across the project — in every
  spelling, as Pascal requires — and if any remain they are listed and nothing is deleted. A routine
  loses both halves at once, whichever one you started from; deleting a class takes its method bodies
  with it; a constant that was the last of its `const` section takes the keyword along, so no section
  is left standing empty. A recursive call inside the routine being deleted does not count as a usage.
  A field named in a property's `read` or `write` clause is reported as a conflict, because that clause
  is not a reference the search would find on its own.
  Not offered on a parameter — removing one is Change Signature — nor on `A, B: Integer`, where the
  two names share one declaration: split it first.

## [1.18.0] — 2026-11-01

### Added
- **Postfix completion.** Type an expression as a statement, add a key, press Tab: `Done.if` becomes
  `if Done then` with the caret on an indented line below. Seven keys: `.if`, `.ifn` (`if not (…) then`),
  `.nil` and `.notnil` (`= nil` / `<> nil`), `.for`, `.while` and `.with`. The whole statement
  expression is wrapped, so `A + B.if` gives `if A + B then`. `.for` reads the type: an integer counts
  `for I := 0 to N - 1 do`, an array runs `for I := Low(A) to High(A) do`, and on a string or an
  unknown type the key is simply not offered — the two loops are not interchangeable and guessing would
  compile into the wrong one. `.nil` is kept off integers and `.with` off interfaces for the same reason.
  The keys work only where a statement can stand: not on the right of `:=`, not in a `uses` clause, not
  in a comment or a string. They appear in the completion popup as you type, alongside the members, and
  can be switched off one by one in *Settings | Editor | General | Postfix Completion*.

## [1.17.0] — 2026-11-01

### Added
- **Override Methods.** On a class — from the Structure View, from `Alt+Insert`, or from its node in
  the class diagram — *Override Methods…* lists the `virtual`, `dynamic` and `abstract` methods of its
  ancestors that it has not overridden yet, each labelled with the ancestor that declares it. Tick the
  ones you want and the plugin writes the declaration with `override` into the same visibility section
  the ancestor used, and a complete body after the class's own methods: `inherited Foo(A, B);` for a
  procedure, `Result := inherited Calc(X);` for a function, `inherited Create(AOwner);` for a
  constructor. An **abstract** ancestor gets an empty body instead, because `inherited` on an abstract
  method compiles and aborts at run time. Signatures are copied from the ancestor's heading verbatim,
  so `const`, `var` and default values survive. One undo removes everything.
  The nearest ancestor decides: a method redeclared with `reintroduce` and no `virtual` hides the
  virtual behind it, and an intermediate `override` is listed once, from the class that last declared
  it. A method the class already declares with the same name and arity is not offered; one with the
  same name and another arity is, and is written with `overload; override;`.
  `TObject` cannot be resolved — `System` is never in a `uses` clause — so its virtual methods
  (`Destroy`, `AfterConstruction`, `BeforeDestruction`, `ToString`, `Equals`, `GetHashCode`,
  `DefaultHandler`) are listed from a built-in table of Free Pascal 3.2.2's declaration and marked as
  such. Generic classes and generic methods are not handled yet and say so.

## [1.16.0] — 2026-11-01

### Added

- **Properties that still touch the field can be routed through the new accessors.** A class whose
  `property Nome: string read FNome write FNome;` has no getter or setter leaves them as dead code the
  moment you generate them. Generating accessors for such a field now asks — once, with the list of
  clauses that would change and the box already ticked — and rewrites `read FNome write FNome` into
  `read GetNome write SetNome`. Generation and rewriting are one command, so one undo puts everything
  back.

  Only the side whose accessor will exist is offered: generating getters only never re-points `write`
  at a setter that was never written. `index`, `stored` and `default` clauses name other things and are
  left alone, and a property already using accessors offers nothing.

  **This is the only operation in the plugin that rewrites existing code**, which is why it asks. Two
  consequences are named in the dialog rather than buried: a property with a function getter can no
  longer be passed as a `var` argument, and a `published` property of a `TPersistent` descendant will
  run the setter while loading from a stream.

  Nothing changes for a field with no such property: the four *Generate* entries stay as instant as
  they were.

## [1.15.3] — 2026-10-31

### Fixed

- **The suggested unit name froze after two characters.** Typing `TClienteStrano` in *New Derived Class*
  offered `UC` instead of `UClienteStrano`: writing the suggestion into the field fires a text-removal
  event first, and the field read that empty text as you clearing it by hand, which is what stops the
  suggestion from following. It follows to the end now, and still stops the moment you type a unit name
  of your own.

## [1.15.2] — 2026-10-31

### Fixed

- **Collapsing classes in the diagram did nothing when clicked.** The actions changed the right state
  and asked the wrong thing of the canvas: refreshing a node's *presentation* updates its text and
  icons, not which members it contains — and the contents, with the node's size, are recomputed only on
  request. The diagram now redraws the way the platform's own category switch does. Collapse All and
  Expand All also compact the layout, because once every node has shrunk the old spacing is empty space.

- Adding a field or a property from the diagram now resizes the node that gained it, instead of leaving
  the member invisible until the next refresh — the same defect, in the write actions.

### Changed

- *Collapse All Classes* and *Expand All Classes* are in the diagram's **context menu**, not on its
  toolbar. The 1.14.0 notes said toolbar; that was wrong.

## [1.15.1] — 2026-10-31

### Fixed

- **The diagram's write actions were only reachable by a shortcut nobody would find.** On a class node
  they lived behind `Uml.NodeIntentions`, which borrows its key from *Show Intention Actions* —
  `Alt+Enter` — so right-clicking a node, which is the first thing anyone does, showed nothing of them.
  The **Generate** submenu is now in the diagram's own context menu, with exactly what the Structure
  View offers on the same selection. `Alt+Enter` still works and is still the only way to fold a single
  class.

## [1.15.0] — 2026-10-31

### Added

- **The class diagram writes code now, not just reads it.** Three operations on a class, from the
  diagram node, from the Structure View, and from `Alt+Insert`:

  - **Field…** — name, type and visibility. The section is created if the class has none.
  - **Property…** — you type the property name and the type, and the plugin writes the backing field in
    `private`, both accessors in `protected`, the property in `public`, and both bodies in
    `implementation`, complete, exactly as *Generate* has since 1.12.0. The dialog previews all four
    lines before anything is written, so `Importo` → `FImporto` is visible rather than explained.
  - **Derived Class…** — creates a new unit next to the parent's file, with the parent in `uses` and the
    class declared, ready to compile. On the canvas the new class appears as a node immediately.

  Each is **one** undo. Nothing existing is ever rewritten: a name that is already taken is refused with
  a reason, and a refusal writes nothing at all — not a field without its property, and not a unit
  without its class.

### Fixed

- Folding a class in the diagram no longer takes an undo slot. 1.14.0's collapse actions asked the
  platform to wrap them in a write command, which a presentation-only change has no business doing.

- `Alt+Insert` with the caret on a class's **name** now offers the new entries. The name is not inside
  the `class … end` node, so requiring one found nothing in exactly the place a reader puts the caret.

## [1.14.0] — 2026-10-31

### Added

- **The class diagram can hide what is inside a class.** A diagram with every field, property and method
  of every class on show stops being readable at about the fourth node, and the question a class diagram
  is opened for is usually the shape of the hierarchy, not the contents of each box. Two entries in the diagram's
  context menu now collapse **all** classes to their names and expand them again, and the node action
  (*Hide or Show Members*, on `Alt+Enter`) does one class at a time.

  Collapsing survives a refresh, so folding a class and then typing does not unfold it, and a class that
  appears after *Collapse All* starts collapsed too. Nothing is edited: it is presentation only, and it
  costs no relayout, so the diagram does not jump around when a class is folded.

  The toolbar's category switch still works alongside this and does something different: it hides a
  *kind* of member — all fields, say — across every class at once.

### Changed

- `1.13.0` claimed the diagram's nodes, edges and member filtering could not be tested automatically.
  That was wrong: building the model needs no canvas. They are tested now, and the only thing left to a
  real IDE is the drawing itself.

## [1.13.1] — 2026-10-31

### Fixed

- **The class diagram threw a `ClassCastException` as soon as a tooltip appeared.** Hovering a field or
  a method inside a node crashed with `PascalRoutineDeclImpl cannot be cast to PascalTypeDecl`: the
  diagram API hands its callbacks whatever the mouse is over, not the node's own type, and the plugin
  had declared those callbacks as taking a type declaration. Every one of them now accepts any element,
  and a tooltip on a member shows the member.

  The diagram itself was drawing correctly; only the hover was broken. If 1.13.0 is installed, replace
  it — 1.13.0 is not usable with the mouse inside a node.

## [1.13.0] — 2026-10-31

### Added

- **See every class in the project, and how they are related.** `Ctrl+H` on a class or interface opens
  a type hierarchy: the chain of ancestors above it, every type that derives from it below, and a
  supertypes-only and subtypes-only view alongside. It reads the whole project, not the current file,
  and it works in every IDE with no extra plugin.

- **An Object Pascal class diagram**, where the Diagrams plugin is available. Every class and interface
  the project declares appears as a node, with a solid arrow for inheritance and a dashed one for
  implementing an interface. A node lists the members the class itself declares — fields, properties
  and methods, each a category you can switch off — and a visibility filter cuts them down to
  `private`, `protected` or `public`. Saved diagrams reopen on the same classes after a rename.

  Only classes and interfaces are nodes: records, `object` types and class helpers are not. Members
  inherited from an ancestor are shown on the ancestor's node, not repeated on every subclass.

- **"Which types derive from this one?" is now a real question.** The answer used to require reading
  every type in the project; a new index answers it directly, and it works for interfaces too, so the
  implementors of an interface are reachable from the interface for the first time.

### Changed

- An ancestor the compiler could not resolve — usually a missing `uses` — is shown as an unresolved
  dependency rather than drawn as inheritance. The diagram says what is known, not what is likely.

- **The first start after this update reindexes.** The new relation had to be added to the stored
  index, and an index whose contents change without its version changing is an index that answers from
  stale data.

## [1.12.0] — 2026-10-31

### Added

- **Generate getters, setters and properties.** Select one or more fields of a class in the Structure
  View, right-click, and *Generate* offers getters, setters, both, or both plus properties. The same
  four items are on `Alt+Insert` in the editor. The accessors are declared in `protected`, the
  properties in `public`, and the bodies go after that class's last method in `implementation` — with
  the assignment written in the setter and `Result :=` in the getter, so nothing has to be filled in
  afterwards.

  The naming follows the convention in your code rather than Delphi's: `FImporto` yields
  `GetImporto`, `SetImporto(Importo: Currency)` and `property Importo`, with the parameter named after
  the property and not `Value`. What already exists is left strictly alone — an accessor that is
  already declared, already implemented, or already a property is skipped, matched case-insensitively
  and per owning class, so generating twice is harmless and never produces a duplicate method. A field
  without the `F` prefix is reported instead of generated, because the property would collide with the
  field's own name. One undo removes the whole generation.

  Fields of records, objects, interfaces, helpers and `class var` are out of scope for now.

## [1.11.0] — 2026-07-28

### Changed

- **The plugin is now called Active Mind Object Pascal.** "Object Pascal" was generic enough to be
  confused with the other Pascal plugins on the Marketplace. The plugin ID is unchanged, so this is a
  rename and not a new plugin.

### Added

- A plugin icon, a real Marketplace description, vendor contact details, and release notes generated
  from this changelog — the four things that make the listing page a page rather than a placeholder.
- Signing and publishing are configured and read their credentials from the environment, so an ordinary
  build neither signs nor publishes.

## [1.10.3] — 2026-07-28

### Fixed

- **The module 1.10.2 promised was written to disk but never came alive.** It was created while the
  wizard was still assembling the project, at which point the IDE's workspace model has nothing behind
  the module yet: the `.iml` and `modules.xml` appeared, configuring the module's roots failed with
  `Cannot find module entity`, and the project ended up exactly as before — which from the outside looks
  like nothing happened at all. The wizard now records the request and creates the module once the
  project is open, the same way it already waits to open the generated file.

## [1.10.2] — 2026-07-28

### Fixed

- **A project created by the New Project wizard had no module, so nothing in it was indexed.** Without a
  module there is no content root, and without a content root the IDE indexes no files at all. The
  result is the hardest kind of failure to notice: everything that works on one file keeps working —
  highlighting, formatting, completion inside the unit that declares a type — while everything that
  crosses a file boundary is silently empty. Reported as member completion working only in the declaring
  unit. New projects now get a module with the source directory marked as a source root; a project that
  already has modules is left exactly as it is.

## [1.10.1] — 2026-07-28

### Fixed

- **Code completion could die outright, leaving an empty popup with no explanation.** The stub index on
  disk had been built by an older grammar: 1.6.0 and 1.7.0 changed how some constructs parse without the
  stub version moving, so the stored trees no longer matched what the parser produced. Touching an
  affected library file — `pparser.pp` in the reported case — threw
  `Stub count doesn't match stubbed node length` from inside a completion contributor and took the whole
  session with it. Most visibly this made member completion look confined to the unit declaring the
  type. **The index rebuilds itself once on first start after this update.**
- **Completion no longer parses whole library files to read their names.** Working out which unit a
  candidate came from loaded the file's syntax tree — a quarter of a megabyte, once per candidate, while
  you type. It now comes from the index, with the unit's own spelling preserved.

## [1.10.0] — 2026-07-28

### Added

- **Optimize Imports** (Ctrl+Alt+O). Removes the units a file imports and never names, and the
  duplicates within a clause, in one command. A clause left with nothing in it is removed entirely
  rather than becoming `uses ;`. Nothing is reordered: alphabetising a `uses` clause is not safe in
  Pascal, where initialization sections run in dependency order and a later import can shadow an
  earlier one.
- **An inspection for an unused unit**, greyed out like any unused symbol. It decides by *name*, not by
  resolution, and stays silent wherever it cannot be sure: a file containing `{$I}`, a unit that exports
  an operator, a unit whose source cannot be read. A unit imported only for what its `initialization`
  does will still be reported — which is why it is a weak warning and why the removal is offered rather
  than applied.
- **Live templates**: `beg`, `ifb`, `fori`, `whileb`, `repeat`, `casof`, `tryf`, `trye`, `proc`, `func`,
  `cls`, `rec`, `prop`, `propro`, `unit`, `wr`. They expand in code and stay ordinary words inside a
  comment or a string.

### Fixed

- **The Code Style page's spacing switches now do something.** They were offered and ignored — the
  spacing was fixed in the formatter, so turning off "space around assignment operators" changed
  nothing. Every option shown is now honoured, except around generic brackets, where a space would stop
  the code compiling. A colon defaults to tight on the left, as Pascal writes it, rather than to the
  platform's Java-shaped default of a space on both sides.

## [1.9.1] — 2026-07-28

### Fixed

- **Sorting the Structure panel no longer swaps the two halves of a unit.** With *Sort by name* on,
  `implementation` appeared above `interface`, because the sorter is applied to every parent including
  the file itself and "implementation" precedes "interface" alphabetically. The sections are not two
  names to be put in order — they are one order, fixed by the language. Everything inside each of them
  still sorts, and a program's declarations still sort.

## [1.9.0] — 2026-07-28

### Added

- **Icons in the Structure panel**, taken from the platform's own set: a class looks like a class, a
  record like a record, an interface like an interface, and fields, properties, variables and constants
  each like themselves. A routine declared inside a type gets the method icon and one declared at unit
  level the function icon — the distinction Java's own tree draws — and an `abstract` method is marked
  as one. The visibility sections carry the same three badges Java uses.

### Fixed

- **Sorting alphabetically now sorts by name.** It sorted by the whole label, and every label starts
  with its keyword, so `procedure Add` was filed under *p*: an alphabetical order in which every routine
  in the file sat under the same letter. `interface` and `implementation` sort independently of each
  other, since no comparison ever crosses between them.

## [1.8.0] — 2026-07-28

### Added

- **The Structure panel now says what it is looking at.** A type is labelled with its kind —
  `TCliente (record)`, `TArchivio (class)`, and `object` or `interface` where that is what was written.
  A field shows its type (`Id: Integer`), a property its signature without the accessors, and a method
  the directives that change what it is: `procedure Describe override`,
  `procedure Guard virtual abstract`.
- **Members are grouped under the visibility sections their author wrote** — `private`, `strict
  protected`, `public`, `published` — and clicking a heading goes to the keyword. A type with no
  sections gets none invented for it: the default visibility depends on the mode and on `{$M+}`, so a
  heading there would sometimes be a lie about the code.

## [1.7.0] — 2026-07-28

### Fixed

- **One unrecognised line no longer erases a whole class.** `default;` — the marker that makes an
  indexed property the class's default — was not parsed, and because a class body is optional the parser
  abandoned the entire body: the methods were thrown out to the level of the `interface` section, the
  type declarations after it broke, and the Structure panel and the formatter both showed the wreckage.
  `default;` now parses, and a member the parser cannot read costs that member alone. Corpus: 43.5% of
  Free Pascal's own files parse with no errors at all, up from 42.6%.
- **Reformatting a class.** The visibility markers sit with `class` and `end` and the members they govern
  one level in, as every Pascal editor lays them out. A declaration split across lines — a property with
  its accessors underneath, a `specialize` on the next line, a call with one argument per line — has its
  continuation set in, and a closing bracket left on its own line returns to the level of the line that
  opened it. `TList < Integer >` becomes `TList<Integer>`, which is also the only form that compiles.
- **Methods appear inside their class in the Structure panel**, along with fields and properties, instead
  of beside it. A generic type is listed under its own name rather than under the word `generic`.

### Added

- **Parameter info opens when you type `(`.** It could always answer; nothing asked it. It also
  understands a qualified call now — `Archivio.Add(` shows what `Add` takes on that receiver, which is
  most of the calls in object-oriented Pascal.

## [1.6.0] — 2026-07-28

### Added

- **Completion shows what a routine takes and returns.** `Shorten` now reads
  `Shorten(const Value: AnsiString; Limit: Integer)` with `AnsiString` in the type column, instead of
  saying only "routine". The passing mode is part of it — `var` and `out` decide whether your own
  variable is written to, which is exactly what you need to know before choosing between two routines.
  Methods reached through a dot and names offered for import get the same treatment.
- **`private`, `protected`, `public`, `published`, `automated` and `strict` read as keywords.** They
  cannot be keywords to the lexer, because Free Pascal allows them as ordinary identifiers, so a field
  genuinely called `Public` still reads as a name.

### Fixed

- **Reformatting now indents what it should.** `uses` items sat against the left margin, and the body of
  a `try`, a `case`, a `repeat` or an `if` without a `begin` kept whatever indentation it arrived with —
  the formatter indented compound blocks and declaration sections and nothing else. `finally`, `except`,
  `until` and `else` stay level with the statement they belong to.
- **`try … except … end` without an `on` handler parses.** The commonest form of exception handling
  there is: the parser matched the `except` and left the statements after it outside the try, so
  everything below was mis-parsed and mis-indented.

## [1.5.0] — 2026-07-28

### Added

- **Completion knows the standard library.** The Free Pascal sources are indexed as a read-only library,
  so `SysUtils`, `Classes`, `Math`, `StrUtils`, `contnrs`, `fpjson` and the rest of the RTL and the
  `fcl-*` packages behave like any other unit: their routines, types and constants are completed, Ctrl+Click
  opens the declaration, and Quick Documentation works. Only the parts that apply to your target are
  indexed — `fpcsrc/rtl` contains a full RTL for twenty platforms, and indexing them all would let an
  Atari `SysUtils` answer a question about Linux.
- **A name you have not imported is still offered, and importing it is automatic.** Type `IntToSt` in a
  program with no `uses SysUtils` and `IntToStr` appears, marked with the unit it comes from; accepting it
  writes the `uses` clause. These entries rank below everything already in scope and appear only once you
  have typed a prefix, so they never bury a local variable.
- **Declarations that reach a unit through `{$i}` are part of its interface.** This is what makes the
  standard library usable at all: `SysUtils` declares four routines of its own and reaches `IntToStr`,
  `Format` and `FileExists` through two levels of include. Symbols are composed, never text — each file
  keeps its own meaning.
- The Free Pascal source directory is detected automatically and can be set in
  **Settings | Tools | Free Pascal**. If nothing is found, install your distribution's FPC source package
  (`fpc-src` on Fedora, `fpc-source` on Debian and Ubuntu).

### Changed

- Completing a `uses` clause now offers library units, not only the project's own.

## [1.4.2] — 2026-07-28

### Fixed

- **Running a program no longer freezes the IDE or fills the log with an error.** The compiler was
  waited for on the UI thread, so the whole IDE was blocked for the duration of the build and the
  platform logged a `Synchronous execution on EDT` error for every run. The build now runs in the
  background behind a progress dialog, and Cancel stops the compiler instead of merely closing the
  dialog.
- **The build now uses the project's Free Pascal settings.** Unit, include and library search paths, the
  output directories, the defines, the target OS and CPU and the extra arguments were all stored and then
  dropped: the compiler was invoked with the build mode and the main source and nothing else. This is
  most visible in the two places that write those settings for you — a project created by the new project
  wizard ignored its own output directories, and a Lazarus import changed nothing about how the project
  built. A program whose units live in another directory now compiles.

### Repository

- `.gitignore` ignored the plugin's own `run` package. The pattern meant for the IDE sandbox directory
  matched every directory called `run`, so the run configuration sources had never been committed and a
  fresh clone did not compile. The sandbox patterns are now anchored to the repository root.

## [1.4.1] — 2026-07-27

### Fixed

- **Class methods and class variables are parsed**: `class function`, `class procedure`,
  `class constructor` and `class var`, both in a class body and in the implementation that defines
  them. 570 of the files shipped with Free Pascal use one of these forms, which made it the largest
  remaining gap. Corpus: 42.6% of files now parse with no errors at all, up from 41.0%, and the total
  error count fell by 10%.

## [1.4.0] — 2026-07-27

### Added

- **Pressing Enter after `begin` closes the block.** The matching `end;` appears below, lined up with
  its `begin`, and the caret waits indented between them. Silent where it would be wrong: a `begin` that
  already has its `end`, and one inside a comment or a string.

### Fixed

- **Renaming a routine now renames both of its halves.** A unit declares a routine in its `interface`
  and defines it in its `implementation`; a class declares a method and defines it as `TPerson.Describe`.
  Those are two declarations, not a declaration and a reference, so renaming one used to leave a unit
  that no longer compiled while looking as though the refactoring had worked. Procedures, functions,
  methods, constructors and destructors, in both directions. Overloads are matched on name *and* arity,
  so a two-parameter routine never drags along its three-parameter namesake.
- **The class in `procedure TPerson.Describe;` is now a real reference to the type**: Ctrl+Click reaches
  it, Find Usages lists it, and renaming the class updates every implementation.

## [1.3.1] — 2026-07-27

### Fixed

- **New files from a template came out corrupted.** `File → New → Unit` wrote `{ objfpc}{+}` instead of
  `{$mode objfpc}{$H+}`: the `$` opens a variable reference in the template engine, and the undefined
  references were dropped when the file was created. The test that should have caught this rendered the
  template a cheaper way than the IDE does, and that way keeps them.
- **A program can now be run from its file.** Right-click a `.lpr`, `.dpr` or a `.pas` holding a
  `program`, or use the gutter, and a *Free Pascal* configuration is created for it. Recognition is by
  the `program` header rather than the extension, so a unit is never offered as something to run.
- **A new project arrives with a run configuration**, so it can be run immediately instead of after a
  detour through Edit Configurations.

## [1.3.0] — 2026-07-27

### Added

- **Keywords are shown in bold**, as every Pascal editor since Turbo Pascal has. Only the style is
  contributed: the colour still comes from your colour scheme, including one you edited yourself.

### Fixed

- **Creating a new Object Pascal project reported an unhandled exception** (`lateinit property
  mainSplitters has not been initialized`). The wizard tried to open the generated program while the
  project window did not yet exist. The project was still created correctly; the file now opens once
  the window is up.

## [1.2.0] — 2026-07-27

### Added

- **Object Pascal files are shown in a fixed font** — Courier New, or the closest installed substitute:
  Lucida Console, then Liberation Mono (which is metric-compatible with Courier New by design), then
  DejaVu Sans Mono, Menlo, Consolas. If none is installed nothing is overridden, rather than naming a
  font that would silently fall back to something arbitrary.

  The platform has no per-language font, so only the editors of Pascal files are affected: each is given
  a bound delegate of the current colour scheme that inherits every colour and size and overrides the
  family alone. Your colour scheme is never modified. Turn it off, or name a different font, under
  **Settings → Tools → Free Pascal → Editor**.

## [1.1.0] — 2026-07-27

### Added

- **New Project → Object Pascal.** Creates the three directories a Free Pascal build actually needs —
  sources, compiled units, executable — and writes them into the project's settings in the same step,
  together with a runnable main program. Deciding them one at a time in a settings dialog afterwards is
  what this replaces. An `fpc` on `PATH` is picked up automatically; one you chose is never overwritten.
- **File → New → Object Pascal File**, with unit, program and include skeletons. Each pins
  `{$mode objfpc}`, because the compiler's default is neither dialect this plugin targets, and each is
  parsed by a test — a skeleton that does not compile is worse than no skeleton.

### Fixed

- **The project's Free Pascal settings never reached the compiler.** Unit, include and library search
  paths, both output directories, defines, target and extra arguments were stored, shown, and then
  dropped: the build ran with the compiler, the main source and the mode alone. This also meant the
  Lazarus import, which writes into exactly those fields, had no effect on a build.

## [1.0.1] — 2026-07-27

### Fixed

- **Settings → Tools → Free Pascal: *Test toolchain* tested the wrong path.** It read the path last
  saved rather than the one in the field, so on a fresh install — the moment you first use it — it
  probed an empty string and reported `Not a usable Free Pascal compiler:` with nothing after the
  colon. It now tests what is in the field, and an empty field says what to enter instead of blaming
  the compiler.

## [1.0.0] — 2026-07-27

First release. Distributed as a ZIP for installation from disk; not published to the JetBrains
Marketplace. Requires IntelliJ IDEA 2026.2.0.1 or newer and, for building and running Pascal, Free
Pascal 3.2.2 or newer.

### Added

- **Language and file type** — `.pas`, `.pp`, `.p`, `.lpr`, `.dpr`, `.dpk`, `.inc` are recognised as
  Object Pascal, with a file icon and configurable syntax highlighting.
- **Lexer and error-tolerant parser** for programs, units, libraries and include fragments:
  declaration sections, routines, classes, records, interfaces, statements and expressions. An
  incomplete declaration no longer discards the rest of the file.
- **Editor features** — comment/uncomment, folding, Structure View, word selection, quote handling,
  and brace matching that pairs `end` with the block that actually opened it (`begin`, `case`,
  `class`, `record`, `object`, `try`) rather than with the nearest `begin`.
- **Formatter** with Pascal code-style settings (two-space indent by default), verified idempotent
  on the supported constructs and guaranteed not to alter string contents or move compiler
  directives.
- **Navigation and resolution** — Go to Declaration for units, types, routines, parameters, locals
  and members, including across units and through inheritance; `with` statements inject the
  receiver's members into scope; visibility is honoured, so private members are not offered outside
  their type.
- **Introduce Variable** (Refactor | Extract): declares a local for the selected expression, and declines
  with a reason when it cannot infer a type rather than guessing one.
- **Conditional compilation**: `{$IFDEF}` and friends are evaluated against the project's defines, and
  branches this configuration excludes are greyed out — while staying fully editable.
- **Include navigation**: Ctrl+Click on `{$I file.inc}` opens the fragment.
- **More of the language parses**: operator overloading, `exports`, numeric labels, escaped identifiers
  such as `&begin`, and `asm … end` blocks.
- **Type-aware completion**: in an assignment or a variable initialiser, candidates of the expected type
  are ranked first — without ever hiding the others.
- **Completion** for keywords, compiler builtins (`WriteLn`, `Integer`, `Length`, …), local scope,
  unit-level and imported symbols, and members after `.`.
- **Quick Documentation** showing the signature, kind, file and any documentation comment above a
  declaration.
- **Parameter Info** for calls, including overload sets.
- **Find Usages and Rename**, case-insensitive as Pascal requires, semantic rather than
  search-and-replace, with comments and string literals left alone by default.
- **Overload sets** are exposed as multiple targets when a call cannot be narrowed to one candidate,
  instead of silently picking the first.
- **Generics**, in both dialects: FPC `generic TList<T>` / `specialize TList<Integer>` and Delphi's
  `TList<Integer>`, including constraints, several type parameters, nesting, generic routines and
  specialized ancestors. A type argument is substituted for its parameter, so `TBox<TPerson>.Item`
  offers `TPerson`'s members while `TBox<TCar>.Item` offers `TCar`'s.
- **Class, record and type helpers** — `class helper for T`, `record helper for T` and
  `type helper for T` contribute their members to the extended type, with the precedence Free Pascal
  applies: one active helper per type, and a helper hides a same-named member of the type it extends.
- **Add unit to `uses`**: a quick fix on an unresolved name that offers the units actually declaring it,
  and writes the import into the right section.
- **Inspections**: a routine declared but never implemented (with a fix that generates the body), an
  unused local variable, an unresolved name (compiler builtins such as `WriteLn` and `Integer` are known and
  never flagged), a unit listed twice in the same `uses` clause, and a `unit` declaration whose name
  does not match its file — each with a quick fix.
- **Interface implementation markers** in the gutter, linking a member to the interface member it
  implements.
- **Free Pascal build and run**: point the plugin at an `fpc` executable in
  *Settings | Tools | Free Pascal*, test it with one click, then create a Free Pascal run
  configuration to compile a program and execute it in the IDE console. Compiler errors, warnings,
  notes and hints are parsed, and the ones carrying a position are clickable.
- **Go to Symbol** for units, types, routines, constants, variables, fields, properties, methods and
  enum members, served from indexes so typing in the popup does not parse the project.

### Changed

- Units are now located through an index keyed on the name in `unit X;` rather than by matching file
  names, so a unit resolves even while its file is being renamed, and namespaced units resolve under
  their full name.

### Fixed

- Only one name of a multi-name declaration resolved: in `function Add(A, B: Integer)` the second
  parameter was reported as unknown, and a record declaring `X, Y: Integer` offered only `X` in
  completion.
- Resolving a name that was not declared locally parsed **every Pascal file in the same directory**,
  on every highlighting pass. Units, types, routines, constants and variables now resolve through
  indexes instead.
- Namespaced units (`unit Models.Person;`) did not resolve from a `uses` clause, and a unit header
  reported only the last segment of its name as the unit name.

- Completion after a chain of two or more links (`O.Inner.`) returned nothing. Single-link
  completion always worked, which is why it went unnoticed.

### Added, Lazarus (Milestone 9)

- **Lazarus project import, read-only.** *Tools → Import Lazarus Project…* reads a `.lpi` and offers
  its main source, search paths, defines, output directory and target as additions to the Free Pascal
  settings, per build mode. The dialog shows exactly what will change before anything changes; nothing
  already configured is removed or overwritten, and the Lazarus files themselves are never written.
  Paths still containing an unexpanded macro are listed as skipped rather than imported.
- **`lazbuild` run configuration**, with build mode, target OS/CPU, widget set and a rebuild switch.
  Compiler diagnostics in its output are clickable. If `lazbuild` is on `PATH` no configuration is
  needed.
- `.lpi` and `.lpk` open as XML instead of as unknown files.

### Fixed, parser

- An `interface` section alternating routine declarations with `type` sections froze the editor. The
  parse was not merely slow but **uncancellable**, so the IDE could not recover from it. Found by
  parsing the whole Free Pascal source tree, on `packages/winunits-jedi/src/jwasspi.pas`.
- An operator that names its result — `operator + (const A, B: TV) R: TV;`, which fpc accepts — was
  reported as a syntax error.

### Known gaps

- `SysCall` and `location 'd1'` register bindings (Amiga, MorphOS) are not parsed.
- Lazarus path macros (`$(TargetCPU)`, `$(ProjOutDir)`, …) are recognised but not expanded: a path
  using one is reported as skipped rather than guessed at.
- Importing does not follow later edits of the `.lpi`; re-run the import to pick them up.
- In Delphi mode, `Foo(A < B, C > (D))` is read as a generic call rather than two comparisons. It
  still parses without errors, so nothing is flagged as invalid; only that expression's structure is
  wrong. Distinguishing the two needs to know whether `Foo` is generic, which the parser cannot ask.
- Completing after a `.` on a type from another unit still parses that unit: listing *all* members of a
  type cannot be answered by a name-keyed index. Looking a single member up does not.
- No debugger yet.
