# Active Mind Object Pascal

Native Object Pascal / Free Pascal language support for IntelliJ IDEA — a PSI-based language plugin,
not an LSP wrapper and not a syntax highlighter. Free Pascal remains the final authority for
compilation; the plugin provides the interactive IDE experience around it.

- **Target IDE:** IntelliJ IDEA 2026.2.0.1 (build 262.8665.337), `since-build` 262
- **Pascal toolchain:** Free Pascal 3.2.3 (minimum supported: 3.2.2); GDB (18.1 in development) for debugging, Linux x86_64
- **License:** Artistic License 2.0 (see `LICENSE`)
- **Status:** 1.44.1, distributed as a ZIP for installation from disk (not yet on the Marketplace). Verified on
  IntelliJ IDEA 2026.2 and 2026.3.
  See `CHANGELOG.md` for what it does and what it does not.

## What it does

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
subtypes-only views. Where the Diagrams plugin is available there is also an **Object Pascal class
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

The plugin is distributed as a ZIP, built from source or downloaded from a CI run's artifacts.

```bash
./gradlew clean buildPlugin      # produces build/distributions/*.zip
```

Then in IntelliJ IDEA 2026.2.0.1 or newer:

**Settings → Plugins → ⚙ → Install Plugin from Disk…** → select the **ZIP** (do not extract it) →
confirm → restart the IDE. IntelliJ IDEA 2026.3 then asks where the plugin was installed from, so it can look
for updates: answer *installed from disk* (there is no update source yet).

After restarting, open a `.pas` file to confirm the language is recognised, then set the compiler path
in **Settings → Tools → Free Pascal** and press *Test toolchain*; it should report the detected
version, CPU and OS.

To update, build a new ZIP and install it the same way. To uninstall: **Settings → Plugins →
Installed → Object Pascal → Uninstall**. Uninstalling leaves your sources and any Lazarus
configuration untouched.

## Developing

Requires JDK 25 and IntelliJ IDEA 2026.2.0.1 as the target platform. The Gradle wrapper is committed;
Gradle itself is 9.5.0 and pinned by checksum.

```bash
./gradlew test                   # full suite, no external toolchain needed
./gradlew runIde                 # sandbox IDE with the plugin installed
./gradlew clean test verifyPluginProjectConfiguration verifyPluginStructure verifyPlugin buildPlugin
```

The last line is the full gate every change must pass; a release also runs the suite against the real RTL
(`FPC_SOURCE_DIR=/usr/share/fpcsrc ./gradlew test`). The suites that need installed software are opt-in,
because the ordinary tests must not depend on it:

```bash
FPC_EXECUTABLE="$(command -v fpc)" GDB_EXECUTABLE="$(command -v gdb)" ./gradlew fpcIntegrationTest --rerun   # fpc differential tests and the debugger against a real gdb
```

Generated lexer and parser sources live under `build/` and are never committed — they are reproduced
from `src/main/grammar/Pascal.flex` and `Pascal.bnf` on every build.

## Documentation

Three files answer three different questions, and nothing else belongs in them:

| Doc | Answers |
|---|---|
| `CLAUDE.md` | **The rules.** The contract every change is held to: constraints, workflow, testing and commit conventions. No history, no plans |
| `docs/ROADMAP.md` | **What is left.** The only forward-looking document: what a 2.0 would need, in what order, and what it would cost |
| `docs/HISTORY.md` | **What happened.** Append-only engineering log: how the current state was reached, which defects were found and why. The entry nearest the bottom is the current one |

Everything else is reference, in `docs/`:

| Doc | Contents |
|---|---|
| `docs/ARCHITECTURE.md` | How the plugin is put together, layer by layer |
| `docs/SCOPE.md` | Which dialects, file types and constructs are in scope |
| `docs/GRAMMAR-COVERAGE.md` | Which constructs are supported, and to what depth |
| `docs/GRAMMAR-DESIGN.md` | Lexer and parser foundational decisions |
| `docs/RESOLUTION.md` | How a name becomes a declaration |
| `docs/TESTING.md` | Testing strategy and fixture conventions |
| `docs/BUILD.md` | Prerequisites, sandbox, debugging, local installation |
| `docs/RELEASE.md` | Verification gates, CI, publishing, manual checklist |
| `docs/TROUBLESHOOTING.md` | Recurring failures and what to check |
| `docs/CONVENTIONS.md` | Code conventions in full |
| `docs/PLUGIN-XML.md` | Which extension point serves which feature |
| `docs/REFERENCES.md` | Official sources |
| `docs/VERIFICATION.md` | Fact-check of versions, APIs and toolchain, with sources |
| `docs/SPEC.md` | The original bootstrap and milestone specification (archive) |
| `docs/REPOSITORY.md` | The repository tree, layer by layer, and where the method lives (ex `CLAUDE.md` §5) |
| `docs/20260727_fable5.md` | Project analysis and the prescriptive road to 1.0 (2026-07-27; archive, like `docs/SPEC.md`) |
| `docs/decisions/` | Architecture decision records |
| `CHANGELOG.md` | What a user would notice, per release |

`src/main/grammar/CLAUDE.md` holds the rules that apply only when editing the grammar; Claude Code
loads it when working in that directory. `CLAUDE.local.md.example` is a template for personal,
machine-specific notes that are never committed.

Two of those rules are enforced rather than stated: `.claude/settings.json` registers hooks that
refuse any write under `build/generated/` and, when `Pascal.bnf` is edited, require
`PascalStubDefinition.stubVersion` to move with it. The second one exists because that rule was
written down and still got missed once, in 1.10.1.
