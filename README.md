# Active Mind Object Pascal

Native Object Pascal / Free Pascal language support for IntelliJ IDEA — a PSI-based language plugin,
not an LSP wrapper and not a syntax highlighter. Free Pascal remains the final authority for
compilation; the plugin provides the interactive IDE experience around it.

- **Target IDE:** IntelliJ IDEA 2026.2.0.1 (build 262.8665.337), `since-build` 262
- **Pascal toolchain:** Free Pascal 3.2.3 (minimum supported: 3.2.2)
- **License:** Artistic License 2.0 (see `LICENSE`)
- **Status:** 1.0.0, distributed as a ZIP for installation from disk (not on the Marketplace). See
  `CHANGELOG.md` for what it does and what it does not.

## What it does

**The standard library.** The Free Pascal sources are indexed as a read-only library, so `SysUtils`,
`Classes`, `Math`, `contnrs` and the rest complete, resolve and navigate like any other unit — including
the declarations they reach through `{$i}`, which is most of what `SysUtils` exports. The path is
detected; if nothing is found, install your distribution's FPC source package.

**Language.** `.pas`, `.pp`, `.p`, `.lpr`, `.dpr`, `.dpk`, `.inc` are recognised as Object Pascal, with
an error-tolerant parser: a broken declaration does not discard the rest of the file. Both `objfpc` and
`delphi` spellings are accepted, including generics in either form (`generic`/`specialize` and Delphi's
`TList<Integer>`), class/record/type helpers, operator overloading, `exports`, and `asm … end` blocks.

**Navigation and resolution.** Go to Declaration across units, Go to Symbol over units, types,
routines, constants, variables and members, Find Usages, and semantic Rename — all case-insensitive as
Pascal requires. Cross-unit lookups are served from stub indices, so opening a declaration does not
parse the unit that holds it.

**Editing.** Completion (keywords, compiler builtins, locals, imported symbols, members after `.`,
ranked by expected type) showing each routine's parameters and result, and offering names from the
standard library you have not imported yet — accepting one writes the `uses` clause. Parameter Info
opens when you type `(`. Also Quick Documentation, sixteen live templates, Optimize Imports, a
formatter that honours the Code Style page, folding, brace matching that pairs `end` with the block that
actually opened it, and a Structure View that shows a type's kind, a field's type, a method's directives
and the visibility sections their author wrote.

**Analysis.** Six inspections — unresolved reference, duplicate `uses` entry, unused `uses` entry,
unit/file name mismatch, routine declared but never implemented, unused local — each with quick fixes
where a fix can be applied without changing meaning. `{$IFDEF}` and friends are evaluated against the project's defines and
excluded branches are greyed out while staying fully editable; `{$I file.inc}` is navigable.

**Building and running.** Point the plugin at an `fpc` executable in **Settings → Tools → Free
Pascal**, test it with one click, then create a *Free Pascal* run configuration to compile a program
and run it in the IDE console. Compiler errors, warnings, notes and hints are parsed, and the ones
carrying a position are clickable.

**Lazarus.** *Tools → Import Lazarus Project…* reads a `.lpi` and offers its main source, search paths,
defines and target as additions to the Free Pascal settings, per build mode — showing exactly what will
change before it changes, never removing what you configured by hand, and never writing the Lazarus
files. A *Lazarus (lazbuild)* run configuration builds the project with `lazbuild`, with clickable
diagnostics.

Not yet: a debugger, and the heavier refactorings. `ROADMAP.md` says what a 2.0 would need and what it
would cost.

## Installing

The plugin is distributed as a ZIP, built from source or downloaded from a CI run's artifacts.

```bash
./gradlew clean buildPlugin      # produces build/distributions/*.zip
```

Then in IntelliJ IDEA 2026.2.0.1 or newer:

**Settings → Plugins → ⚙ → Install Plugin from Disk…** → select the **ZIP** (do not extract it) →
confirm → restart the IDE.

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
./gradlew clean test verifyPluginProjectConfiguration verifyPluginStructure buildPlugin verifyPlugin
```

The last line is the full gate every change must pass. One suite is opt-in, because the ordinary tests
must not depend on software being installed:

```bash
FPC_EXECUTABLE="$(command -v fpc)" ./gradlew fpcIntegrationTest   # differential tests vs a real fpc
```

Generated lexer and parser sources live under `build/` and are never committed — they are reproduced
from `src/main/grammar/Pascal.flex` and `Pascal.bnf` on every build.

## Documentation

| Doc | Contents |
|---|---|
| `CLAUDE.md` | The binding project specification — the contract every change is held to |
| `docs/SPEC.md` | Bootstrap and milestones 0–12, moved out of `CLAUDE.md` §6–§19 and §31–§32. History: why things are built the way they are, not a plan |
| `ROADMAP.md` | The only forward-looking document: what a 2.0 would need, and what it would cost |
| `CHANGELOG.md` | What a user would notice, per release |
| `docs/20260727_fable5.md` | Project analysis and the prescriptive road to 1.0 |
| `docs/ARCHITECTURE.md` | How the plugin is put together, layer by layer |
| `docs/RESOLUTION.md` | How a name becomes a declaration |
| `docs/STATUS.md` | Append-only engineering log: how the current state was reached. The entry nearest the bottom is the current one |
| `docs/VERIFICATION.md` | Fact-check of versions, APIs and toolchain, with sources |
| `docs/GRAMMAR-DESIGN.md` | Lexer/parser foundational decisions |
| `docs/GRAMMAR-COVERAGE.md` | Which constructs are supported, and to what depth |
| `docs/TESTING.md` | Testing strategy |
| `docs/decisions/` | Architecture decision records |
