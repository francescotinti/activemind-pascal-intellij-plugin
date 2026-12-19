# Project status

**Version:** **1.11.0** (2026-07-28).
**Phase:** milestones 0–10 delivered; milestone 11 (performance and corpus) in progress; milestone 12
(debugger) not started.
**Last updated:** 2026-10-31.
**Branch:** `main`.

This file is an append-only engineering log, oldest first: how the current state was reached, and what
each session found. The sections below are therefore **history, not status** — the entry nearest the
bottom is the current one. `CHANGELOG.md` records what a user would notice per release; `ROADMAP.md` is
the only forward-looking document; `CLAUDE.md` is the contract, with the bootstrap and milestone
specification in `docs/SPEC.md`.

## Current state, in short

- 616 tests green. Plugin Verifier: `Compatible` against `IU-262.8665.337`, no deprecated,
  experimental or internal API.
- Working: editing, folding, Structure View, formatter, navigation, completion including the standard
  library, Find Usages, Rename, Introduce Variable, Implement Methods, inspections with quick fixes,
  FPC build and run, read-only Lazarus import. **No debugger.**
- Corpus: **43.5 % of Free Pascal's own 7 595 source files parse with zero error elements**, at 6.2
  error elements per 1000 lines over 3.06 M lines, with zero exceptions and zero files abandoned.
- Marketplace: descriptor, icons, description, vendor data and release notes are in place. The first
  upload, screenshots, category and tags still need a person.
- One decision carried too long: `until-build` is unset while the verifier checks exactly one build.
  Either bound it or widen the matrix.

## Milestone 0 — acceptance results (local machine, 2026-07-26)

Run with Gradle 9.5.0 on JVM 25.0.3 against IntelliJ IDEA 2026.2.0.1 (`IU-262.8665.337`):

| Command | Result |
|---|---|
| `./gradlew --version` | ✅ Gradle 9.5.0, Launcher JVM 25.0.3 |
| `buildPlugin` | ✅ `build/distributions/object-pascal-intellij-0.1.0-SNAPSHOT.zip` |
| `verifyPluginProjectConfiguration` | ✅ passes |
| `verifyPluginStructure` | ✅ passes |
| `verifyPlugin` (Plugin Verifier) | ✅ **`com.activemind.pascal:0.1.0-SNAPSHOT against IU-262.8665.337: Compatible`** — also reported eligible for dynamic enable/disable without IDE restart |
| Gradle wrapper | ✅ generated; `gradle-wrapper.jar` SHA-256 matches the verified `497c8c2a…a9c7` |
| `runIde` sandbox | ✅ sandbox `IU-2026.2.0.1` starts; plugin **loads without exceptions** (0 ERROR in log; the "problems loading plugins" entries are bundled Ultimate-only plugins, unrelated). Deployed descriptor confirms `<id>com.activemind.pascal</id>`, `since-build="262"` |

**One blocking defect found and fixed during validation:** the spec's plugin ID
`com.activemind.intellij.pascal` made `verifyPlugin` fail — JetBrains forbids the word
`intellij` in a plugin ID (`TemplateWordInPluginId`, since 2024-03-26). ID changed to
**`com.activemind.pascal`** (see `CLAUDE.md` §0-bis item 7). This is exactly the class of
defect only a real run can surface: the Plugin Verifier was not executable in the remote
sandbox because `*.jetbrains.com` was blocked.

**Milestone 0 is complete.** The only remaining optional check is installing the ZIP into a
second, non-sandbox IDEA instance (`Install Plugin from Disk…`) — the sandbox run already proves
the descriptor loads.

## Where we were (2026-07-26)

The specification (`CLAUDE.md`, authored separately) has been **verified, not assumed**. Every
pinned version, build-DSL signature, platform API and the legal baseline were checked against
authoritative 2026 sources. Result: **0 critical findings** — the spec is accurate and internally
consistent. Details and sources in `docs/VERIFICATION.md`.

Design foundations for the highest-risk component (lexer/parser) are decided in
`docs/GRAMMAR-DESIGN.md`. The native-PSI architecture choice is recorded in
`docs/decisions/ADR-0001-native-psi-plugin.md`.

## Deliverables of the bootstrap phase

| File | Purpose |
|---|---|
| `docs/VERIFICATION.md` | Fact-check of all versions/APIs/toolchain + legal + environment constraint, with sources |
| `docs/GRAMMAR-DESIGN.md` | Five decided lexer/parser foundations (case-insensitivity, directives, includes, recovery, token model) |
| `docs/GRAMMAR-COVERAGE.md` | Living coverage matrix seeded with tranches A–E |
| `docs/TESTING.md` | Test pyramid, fixtures, FPC differential layer, corpus license discipline |
| `docs/decisions/ADR-0001-native-psi-plugin.md` | Architecture decision: native PSI plugin |
| `docs/HISTORY.md` | This file |
| Milestone-0 bootstrap | `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `plugin.xml`, `PascalBundle.{kt,properties}`, `.gitignore`, `.editorconfig`, `gradle-wrapper.properties`, `README.md` — **authored, validate locally** |

## Decisions recorded

- **Repository license:** **Artistic License 2.0** (decided 2026-07-26; `LICENSE` present,
  verbatim SPDX text).
- **I-Pascal reuse:** **not permitted** — I-Pascal ships with no license (verified). Clean
  implementation is mandatory (`docs/VERIFICATION.md` §6).
- **Architecture:** native PSI plugin (ADR-0001).
- **Plugin ID:** `com.activemind.pascal` (decided 2026-07-26). Must not contain `intellij`;
  permanent once published. The Kotlin package `com.activemind.intellij.pascal` is unaffected.

## Spec deltas — applied to `CLAUDE.md` §0-bis

The seven corrections found in this phase are recorded in the spec's "Errata verificata" section
(which has since grown to eleven: items 8–11 came from later sessions — the FPC baseline, the stub
version tied to the grammar, the wizard that cannot create a module, and the project without a module
that indexes nothing):
`pathToParser`/`pathToPsiRoot` not legacy · bundled JFlex 1.10.17 / Grammar-Kit 2023.3.4 ·
2026.1 threading deprecations (incl. `OSProcessHandler.waitFor`) · IDEA unification ·
`since-build=262` (docs typo `261`) · FPC severities · **plugin ID must not contain `intellij`**.

## Environment note

The remote authoring session cannot reach `*.jetbrains.com` (403 CONNECT), so platform-dependent
Gradle tasks do not run there; they run on this local machine, which has IntelliJ IDEA 2026.2.
See `docs/VERIFICATION.md` §7. Consequence learned in practice: defects that only the Plugin
Verifier can surface (like the plugin-ID rule) must be caught by a local run before any release.

## Task 3 — file type (done, TDD)

`PascalLanguage`, `PascalFileType`, `PascalIcons` + light/dark SVGs, registered for
`.pas .pp .p .lpr .dpr .dpk .inc`. 4 tests, all green; `verifyPlugin` still **Compatible**.

Two findings worth keeping:

1. **The spec's snippet `Language("Object Pascal", true)` does not compile** — `Language`'s
   second parameter is `vararg mimeTypes: String`, not a case-sensitivity flag. Pascal's
   case-insensitivity lives in the lexer and in name resolution
   (`docs/GRAMMAR-DESIGN.md`), not in `Language`. Used `Language("Object Pascal")`.
2. **A wrong icon path is not detectable by tests.** `IconLoader.getIcon()` silently returns a
   valid-sized placeholder, so asserting on the icon object passes even with a bogus path
   (confirmed by mutating the code). The test therefore asserts the SVG *resources* are on the
   classpath — which does catch an unpackaged icon (confirmed by deleting one). A wrong path in
   code remains a manual-sandbox check.

## Tasks 4–5 — lexer, parser, PSI (done)

`Pascal.flex` + `Pascal.bnf` are live and wired into the build; 150 PSI classes are generated.
Added `PascalLexerAdapter`, `PascalParserDefinition`, `PascalFile`, `PascalTokenSets`,
syntax highlighter + factory, and a colour settings page. **25 tests green**
(4 file type, 8 lexer, 13 parser); `verifyPlugin` still **Compatible**.

The lexer implements the decisions from `docs/GRAMMAR-DESIGN.md`: one identifier rule plus a
`Locale.ROOT` keyword table, directives separated from comments by the `$` after the opener,
unterminated comments/strings emitted as a single recoverable token, and a catch-all rule that
guarantees progress (no zero-length loops).

Three defects found by running the suite, each worth remembering:

1. **`recoverWhile` swallowed the following declaration.** Grammar-Kit applies it after *every*
   invocation, not only after a failure, so recovery ate the next `const`/`var` entry. Fixed by
   stopping recovery at `IDENTIFIER`, where the next declaration begins.
2. **`program` could not have declaration sections** — the root rule went straight from header to
   `begin`, so `var I: Integer;` failed to parse.
3. **`clean` + build produced no lexer.** `generateLexer` reported UP-TO-DATE with its output
   already deleted, because `pathToClass` was unset and the task could not declare its output
   precisely. Fixed with explicit `targetRootOutputDir` + `pathToClass` (and `mustRunAfter(clean)`),
   satisfying the §6.3.1 requirement that a clean build regenerates everything.

Not yet done in this area: golden AST dumps, `.inc` fragment tests, generics/helpers
(tranche D), and semantic work (stubs, indices, resolution) — all still ahead.

## Milestone 3 — editor experience (done)

Commenter, brace matcher, folding, Structure View, formatter and code-style settings.
**38 tests green**; `verifyPlugin` **Compatible with no deprecation warnings**.

Scope decisions and findings:

1. **Brace matcher covers only unambiguous pairs** — `()`, `[]`, `begin/end`, `repeat/until`.
   `end` also closes `case`, `class`, `record`, `object`, `try` and `asm`; a token-level matcher
   cannot distinguish them and would highlight the wrong opener, so those pairs are deliberately
   left out until context-aware matching exists (CLAUDE.md §10.4 warns about exactly this).
2. **Structure View had to skip a grammar-only node.** The BNF wraps every section in a
   `declaration` rule, so the tree stopped at `interface`/`implementation` and showed nothing
   inside. Sections and `declaration` are now traversed transparently.
3. **`getDefaultCommonSettings()` is deprecated** and the Plugin Verifier flagged it; replaced
   with `customizeDefaults(...)`. Verified: the warning is gone.
4. **Formatter is conservative by construction**: it never reorders nodes, returns `null` spacing
   next to comments and compiler directives, and leaves string contents alone. Idempotence
   (`format(format(x)) == format(x)`) is asserted on programs, classes, control flow and
   directive-laden code.

Three of the initial failures were defects in the tests, not the code: reformatting must run in a
`WriteCommandAction`, folding regions only exist after the highlighting pass, and toggling a line
comment twice needs a selection because the action moves the caret.

## Milestones 4–5 — named PSI, references, resolution (partial)

The plugin now understands names: **Ctrl+Click, Find Usages and Rename work.**
**52 tests green**; `verifyPlugin` **Compatible**, no deprecated API.

Delivered:
- `toPascalKey()` — the single canonical name normaliser (`Locale.ROOT`, never the system
  locale). Every comparison and lookup goes through it.
- `PascalNamedElement` + one shared mixin for const/type/var/field/property/routine/enum
  member/parameter/unit headers, wired via Grammar-Kit `implements`/`mixin` so no generated
  class is hand-edited.
- `PascalScopes` — resolution walking outwards from the reference (innermost names first),
  with sections and the grammar-only `declaration` node traversed transparently.
- `PascalUnitResolver` — `uses` items navigate to the declaring file via the platform's
  file-type index, never by scanning the filesystem.
- References on identifiers, **type mentions** and unit names; `PascalFindUsagesProvider`;
  working rename that rewrites references through freshly parsed nodes.

Verified behaviour: locals, constants, parameters, routines, types and units all resolve;
resolution and Find Usages are case-insensitive; an inner declaration shadows an outer one;
unknown names stay unresolved; occurrences inside string literals are neither counted as
usages nor rewritten by rename.

Findings:
1. **Type references needed their own mixin.** They travel through `simpleType`/`qualifiedName`,
   not `referenceExpr`, so Ctrl+Click on a type silently did nothing until that was added.
2. **Mixin classes must not be named like the generated ones.** `PascalReferenceExprImpl`
   collided with Grammar-Kit's own output in the same package; renamed to `...Mixin`.
3. **`handleElementRename` updates the reference text, it does not rename the declaration.**
   The first implementation threw instead, breaking rename entirely.

Deliberately NOT done yet (still open for these milestones): stub indices (unit/type/routine
stubs with versioned serialization), member resolution through a receiver (`obj.Field`),
inheritance and helper lookup, overload resolution, and cross-unit resolution of symbols
(only unit FILES resolve today, not symbols imported from them).

## Milestone 6 — completion and quick documentation (partial)

Code completion and Quick Documentation work. **62 tests green**; `verifyPlugin` **Compatible**.

Delivered:
- `PascalCompletionContributor` — levels 1–3 of CLAUDE.md §13.1: contextual keywords, the lexical
  scope (parameters, locals, nested routines) and the file's top-level declarations. Marked
  `DumbAware`: everything comes from local PSI, so it keeps working during indexing.
  Keywords are position-aware (statement keywords only inside a block, section keywords only
  outside), parentheses are inserted only for routines that actually take arguments, and
  completion is suppressed inside comments, directives and string literals.
- `PascalDocumentationTargetProvider` on the current Documentation Target API, with rendering
  split into `PascalDocumentationRenderer` so it can be tested directly. Shows signature, kind
  and source file, and lifts the comment lines immediately above a declaration as its docs —
  a blank line breaks the association and a compiler directive is never treated as documentation.

Findings:
1. **Reference `getVariants()` duplicated every suggestion.** The platform merges reference
   variants with contributor results, so each declaration appeared twice. `getVariants()` now
   returns nothing; the contributor is the single source (it also supplies keywords and type text).
2. **A single match is auto-inserted and never opens the popup**, leaving
   `lookupElementStrings` null — a test asserting only on the popup passed for the wrong reason
   while the duplicate existed, and broke once it was fixed.
3. **Comments live outside the declaration node.** `declaration` wraps it, so the doc comment is a
   sibling of the wrapper; the renderer climbs wrappers before looking backwards.

Not claimed here: member completion after `.`, type-aware (level 5) completion and Parameter Info
— all three need the type system.

## Type system, member access and cross-unit symbols (done)

The plugin now resolves through types. **76 tests green**; `verifyPlugin` **Compatible**.

Delivered:
- `PascalType` — a small sealed model that keeps **Unknown separate from Error**: "we could not
  work it out" must never be shown to the user as "this is wrong" (CLAUDE.md §20.2).
- `PascalTypeInference` — types of declarations and type refs, following **aliases** to the type
  that actually has members, with a depth bound so a cyclic alias cannot hang the IDE.
- `PascalMembers` — members of a class/record **including inherited ones**, walking ancestors with
  a visited set (a cyclic hierarchy in broken code is common, and must not loop).
- `PascalMemberResolution` + a reference on `receiver.member`, so Ctrl+Click lands on the field or
  method. Chains stay navigable segment by segment.
- **Member completion after `.`** — offers only the receiver's members, not the whole scope.
- `PascalImportedSymbols` — symbols from units in `uses`, enforcing that **only the interface
  section is public**: declarations in `implementation` never leak to consumers (§12.2). Local
  declarations always shadow imported ones.

### A real grammar bug the tests exposed

Member resolution failed for **fields but worked for methods**, which was the clue. The cause was
in the grammar, not the resolver: `visibilitySection ::= 'strict'? IDENTIFIER` matched *any*
identifier, so in

```pascal
TPerson = class
  Name: string;
end;
```

`Name` was consumed as a visibility marker and `: string;` became an `ERROR_ELEMENT` — the whole
class body failed to parse. Visibility markers are **contextual keywords** (ordinary identifiers to
the lexer), so the rule now requires a negative lookahead (`IDENTIFIER !(':' | ',' | '=' | '(')`)
and `fieldDecl` is tried first. Two parser tests covering a class with fields, methods, visibility
and a property were added — the earlier parser suite had no such case, which is why this slipped
through.

Still open: overload resolution, `with` statements, class/record helpers, generics instantiation,
visibility *enforcement* during resolution (markers parse but private members are still offered),
and stub indices for large-project scale.

## Closing the open items (done)

**89 tests green**; `verifyPlugin` **Compatible**.

- **Visibility is now enforced in completion.** Private/protected members are no longer offered
  from outside the declaring type — offering them is worse than offering nothing, because it
  suggests code that will not compile. Ctrl+Click still resolves them, so reading existing code
  keeps working. Markers are contextual keywords, so they are matched by text.
- **`with` injects members into scope.** `with Person do Name := 'x'` resolves, and completion
  offers the receiver's members. Multiple receivers are searched right-to-left, so the last one
  wins on a name clash, per the Pascal rule.
- **Parameter Info** shows names, `const`/`var`/`out`/`constref` modifiers, types and defaults,
  highlights the active argument, and lists **all overloads** rather than picking one.
- **`.inc` fragment tests** — declaration-only, statement-only and directive-only fragments parse
  without an error cascade, closing a gap the earlier suite never covered.

Findings:
1. **`with` caused a StackOverflowError.** Typing the receiver walked the scope chain, met the same
   `with`, and recursed. The receiver is now resolved in the scope *outside* the statement.
2. **Visibility markers were never seen.** The body's direct children are `memberDecl` wrappers,
   so `member.parent` is the wrapper, not the class body; the lookup now searches inside wrappers.
3. **A test used invalid Pascal.** `const Label: string` cannot compile — `label` is a reserved
   word for `goto` labels. The lexer was right to refuse it; the test was wrong.

### Still deliberately open

- **Stub indices.** Unit lookup uses the platform file-type index, which is correct but does not
  scale like stubs on projects with thousands of units. This is a performance concern (Milestone
  11), not a correctness one, and a large enough change to deserve its own PR.
- **Overload *selection*.** All candidates are shown in Parameter Info, but call references do not
  pick a single overload — deliberate, since choosing arbitrarily would be worse than offering the
  set (CLAUDE.md §12.6).
- **Generics instantiation, class/record helpers, interface implementation mapping.**
- **Context-aware brace matching** for `case`/`class`/`record`/`try` … `end`.

## PR 1 — heritage, interfaces, cross-unit inheritance (done)

Three **active defects** fixed — these produced wrong answers, not missing ones.
**99 tests green**; `verifyPlugin` **Compatible**.

1. **Cross-unit inheritance was dead.** `inheritedMembers` called `ancestor.reference?.resolve()`,
   but `qualifiedName` had no mixin so the reference was always `null`; it silently fell back to a
   current-file-only search. Earlier tests passed only because base and derived lived in one file.
   Fixed with a dedicated `ancestorRef` rule + mixin — deliberately NOT a mixin on `qualifiedName`,
   which also carries every declaration name and would create self-references.
2. **Interface members were injected as phantom members.** Completion on a `TFoo = class(TBar, IBaz)`
   offered `IBaz`'s methods even when `TFoo` never implemented them. A class now inherits from its
   **base class only**; an interface still inherits from its parent interfaces.
3. **`a.b.c` was not typed.** The middle segment was looked up lexically instead of as a member of
   `a`; chains now type through their own receiver.

Also: `PascalHeritageResolver` classifies ancestors **without guessing** — anything unresolvable
goes to `unclassified`, never to `baseClass`. Gutter marker for implementation → interface member,
matching on name **and** kind **and** arity (arity counts identifiers: `A, B: Integer` is 2).
`PascalParameterInfoHandler` now uses the canonical `toPascalKey()` and consults imported units.
Removed the stray `Test.pas` that had been committed from manual testing.

**Not done, deliberately**: interface→implementors navigation (needs a project-wide scan, forbidden
by §12.5 without an index — becomes cheap with stubs) and an "unimplemented member" inspection (too
many false positives: method resolution clauses, `implements` delegation, abstract classes).

## PR 2 — contextual brace matching (done, closes §10.4)

`end` now matches the keyword it actually closes: `begin`, `case`, `class`, `record`, `object`
and `try`. **106 tests green**; `verifyPlugin` **Compatible**.

`PairedBraceMatcher` maps a token to exactly ONE opposite, which is why only `begin`/`end` and
`repeat`/`until` could be registered before. The fix is `NontrivialBraceMatcher` (via
`PairedBraceMatcherAdapter`), whose `getOppositeBraceTokenTypes` returns a **list**. It must be
registered on the **`braceMatcher`** file-type EP — `lang.braceMatcher` only accepts the
one-to-one interface.

The non-obvious part: overriding `getOppositeBraceTokenTypes` alone changed nothing, because
`getBraceTokenGroupId` returned **-1** for `case`/`class`/`record`/`try` — they were not recognised
as braces at all, so the matching machinery never asked about them. They now share `begin`'s group.

**Deliberately not paired**, to avoid being wrong:
- `asm` — the token is lexed but no rule uses it, so `asm … end` does not parse at all.
- `interface` — it is both a unit section (not closed by `end`) and a type kind
  (`IFoo = interface … end`, which is). Distinguishing them needs a look back for `=`; a matcher
  that is right half the time is worse than one that stays silent.

First brace-matching tests in the project (7), including a broken-file case.

## PR 3 — overload resolution (done, closes §12.6 initial phase)

References are now **poly-variant**: an overload set has several legitimate targets and
`PsiReferenceBase` had no way to expose them — it silently returned the first.
**112 tests green**; `verifyPlugin` **Compatible**.

- New `PascalOverloads` — one collector shared by reference resolution and Parameter Info, so the
  two can no longer disagree about what a call might target.
- Arity filtering counts declared **identifiers**, not parameter nodes (`A, B: Integer` is arity 2),
  and treats defaulted parameters as a range (minimum..maximum), so `Greet('hi')` matches
  `Greet(Name: string; Loud: Boolean = False)`.
- When the set does not narrow to one, `multiResolve` returns all of it and `resolve()` returns
  null — §12.6: *"Non scegliere arbitrariamente un overload quando la semantica è incerta"*.
- Parameter Info deliberately does **not** filter by arity: while typing, the argument list is
  incomplete and the full set is what the user needs.

**A conceptual mistake worth recording**: the first version treated every duplicated name as an
overload set, which broke three existing shadowing tests. In Pascal **only routines overload**;
a variable, constant or type with the same name is *shadowed* — the innermost wins and the outer
ones are invisible. Treating shadowing as ambiguity turns correct code into a false multi-target.

## PR 4 — class, record and type helpers (done)

`TFoo = class helper for TBar` used to degrade silently: `helper` was swallowed as a field name and
`TBar` became a second visibility section. **127 tests green**; `verifyPlugin` **Compatible**.

Landed in three verified steps, so a regression could be attributed to one of them:

1. **`PascalParserUtil`** (Java, under `src/main/java`) — our own subclass of
   `GeneratedParserUtilBase`, wired through the `parserUtilClass` root attribute. Java rather than
   Kotlin because the generated parser inherits that base class's statics through it. This
   regenerates the *entire* parser, so it landed alone and was verified green before any rule
   changed. `<<contextualKeyword "helper">>` generates
   `contextualKeyword(builder_, level_ + 1, "helper")` — confirmed by reading the generated source,
   not assumed.
2. **Grammar** — `helperSuffix ::= <<contextualKeyword "helper">> classHeritage? FOR typeRef` with
   **`pin=3`**. The pin sits on `FOR`, the first token that can only mean a helper. Pinning on the
   marker instead would commit the parser the moment it saw the word, turning an ordinary member
   called `helper` into an unrecoverable error; with the pin on `FOR` the rule backtracks and
   `helper` is re-read as a field. There is a test for exactly that.
3. **Semantics** — `PascalHelpers` (discovery, cached per file) plus a reordering of
   `PascalMembers`: at each level of the hierarchy the active helper comes first, then the declared
   members, then what is inherited. That is what makes a helper hide a same-named member of the type
   it extends while a member of a derived class still beats a helper on its ancestor.

Discovery never scans the project (§12.5): a helper only applies where its declaration is visible,
so the candidate set is the current file plus the interface sections of the units in `uses` — which
`PascalImportedSymbols` already provides. Matching is by declaration **identity**, falling back to
the name only for primitives, which have no declaration.

### What the compiler settled (differential tests, fpc 3.2.3)

Four behaviours were verified by compiling instead of reasoning, and two of them contradicted the
implementation as first written:

| Program | fpc 3.2.3 |
|---|---|
| two helpers for the same class | **only the last is usable** — a call into the earlier one fails with *"identifier idents no member"* |
| helper on an ancestor + helper on a descendant | both apply, independently |
| derived helper extending an unrelated type | rejected: *"Derived class helper must extend a subclass of X or the class itself"* |
| `record helper for Integer` in `objfpc` | rejected — it is Delphi syntax; `objfpc` needs `type helper for` with `{$modeswitch typehelpers}` |

The first row forced a real change: the initial version merged the members of every matching helper,
which would have offered code the compiler rejects. Only one helper is active per type.

The last row exposed a genuine gap — `type helper for` is the *only* way to extend a primitive in
`objfpc`, the dialect this plugin targets first (§3.1), so `typeHelperType` was added rather than
leaving helpers unusable there. It also invalidated one of the fixtures written earlier: a
`record helper for Integer` test that claimed to be `objfpc` now carries `{$mode delphi}`. The
parser stays deliberately mode-agnostic — permissive is right for an IDE, and FPC remains the
authority on what compiles.

### Deliberately not done

- **Helper heritage traversal.** `heritageOf` was extended to read the ancestor list inside a helper
  suffix, then reverted: because a derived helper must extend a subclass of its base helper's type,
  the existing per-level ancestor walk already contributes the base helper's members, and there is
  no *legal* program that can observe the difference (a helper type cannot be instantiated). The
  test written to justify it turned out to pass with the change reverted — untestable speculative
  code, so it is out (Appendix E).

## PR 5 — generics, FPC and Delphi (done)

**173 tests green**; `verifyPlugin` **Compatible**. Two commits, so the risky half is isolated from
the safe one.

### Commit A — FPC `generic` / `specialize`

Zero ambiguity: in objfpc every `<` that opens a type-argument list is preceded by a keyword. Every
fixture was compiled with fpc 3.2.3 first, which settled four things:

| Question | fpc 3.2.3 |
|---|---|
| separator between type parameters | `;` separates GROUPS, `,` separates names within a group — so in `<T: TBase, U>` the `U` is a second CONSTRAINT on T |
| `<T: constructor>` | **rejected** ("Illegal expression"); `<T: class>` and `<T: record>` are fine |
| `specialize` in ancestors / return types | required in objfpc, in every type position |
| `>>` in nested specializations | two GT tokens; no lexer special case needed |

**Two pins were renumbered** and the grammar says why inline: `typeDecl` 2 → 4 and `routineDecl`
1 → 2. With `GENERIC?` at position 1, an unchanged pin would sit on an optional element — which
always matches — committing the parser to that rule on sight of anything and turning every stray
word into a cascade of errors. That failure is silent, which is what makes it dangerous.

Substitution lives at the **single point where a member's type is computed** (`typeOfMemberIn`)
rather than being threaded through the member API: a generic's members are one set of declarations
shared by all specializations, so only the receiver's substitution separates `TBox<TPerson>.Item`
from `TBox<TCar>.Item`. An arity mismatch binds what it can — half a substitution is still useful
while the user is typing, and reporting an error there would be a false positive.

### Commit B — Delphi `<T>`

Here `<` is genuinely ambiguous, so the anti-regression suite **was** the acceptance criterion: 12
comparison forms, all green before and after. The guard is a zero-width external rule with three
layers, and each layer is justified by a test that fails without it:

1. **balanced** `<`/`>` within 48 tokens — bounds the scan;
2. **content**: only identifiers, dots, commas, `string`, `file`, `^`. A number or a string literal
   rules the construct out. This is what saves `WriteLn(A < 5, C > (D))`, everyday code that the
   follow-token rule alone cannot rescue;
3. **follow token**, in expressions only: a type-argument list can be continued only by `.` or `(`.
   This is what saves `WriteLn(A < B, C > D)` — a matching `>` really is there, so balance alone is
   not enough.

Type positions use layers 1–2 only: a type position cannot hold a comparison in practice, and
requiring a `.`/`(` there would reject `L: TList<Integer>;`.

**One residual ambiguity, documented and pinned by a test**: `Foo(A < B, C > (D))` — which fpc
compiles as two comparisons — is structurally identical to the generic call `Max<Integer>(3, 7)`.
Telling them apart requires knowing whether `Foo` is generic, i.e. semantic information a parser
must not reach for. Rejecting `(` as a follow token would fix this shape and break every explicit
generic call, a recognised Delphi idiom, so the trade-off goes the other way. The damage is
contained: **no parse error**, so no red squiggle on valid code — only that one expression's
structure is wrong.

### Deviation from the plan, and why

The plan called for detecting `{$mode delphi}` so the bracket syntax would only be enabled where it
is lawful. **Not done.** Directive *evaluation* is §20.4 phase 2, and building it here would put a
conditional-compilation subsystem inside the generics PR, against §0.9. The discriminator does not
need it: it is driven by shape, not by dialect. The parser therefore stays permissive — the same
stance already documented for helpers, with FPC remaining the authority on what compiles.

### A defect this work uncovered

**Chain completion was broken for every type**, not only generics: `O.Inner.<caret>` offered an empty
popup while `I.<caret>` worked. The contributor passed the whole postfix expression, which during
completion also contains the dummy identifier the platform inserts at the caret; member lookup then
searched for that dummy name. It now passes the identifier leaf. Chained *resolve* already worked
(PR 1), which is exactly why nobody noticed — and why the generics substitution tests failed at
first for a reason that had nothing to do with generics.

**The formatter would have broken generics**: `.around(LT).spaces(1)` rewrote `TList<Integer>` as
`TList < Integer >`, which does not compile. Four `aroundInside` rules for the parameter and argument
lists come first, since `SpacingBuilder` is first-match-wins, and a companion test asserts ordinary
comparisons are still spaced.

## PR 6 — stub indices, unit stage (done)

**194 tests green**; `verifyPlugin` **Compatible**. The unit-name stub index is live, on the current
API: `LanguageStubDefinition` + `StubRegistryExtension` + `StubIndexExtension`. The obsolete
`IStubFileElementType` is not referenced anywhere, so `PascalParserDefinition.getFileNodeType()` stays
an ordinary `IFileElementType` — the platform learns about Pascal stubs from the extension point.

### The blocker was a bug in my test, not in the product

The first attempt was abandoned on the strength of this exception:

```
PsiInvalidElementAccessException: stub hierarchy is invalid:
StubRef has null containing file stub        (StubBasedPsiElementBase.getNode)
```

and a diagnosis that `PsiFileStubImpl` must be the wrong tree root. **That diagnosis was wrong.** A
probe of the live wiring showed everything already correct:

| Probe | Result |
|---|---|
| `PsiFileImpl.getStubDescriptor()` | `LanguageStubDescriptorImpl(Object Pascal)` — the new path is wired |
| `descriptor.fileElementType` | `FILE` — a plain `IFileElementType` **is** accepted |
| `descriptor.fileElementSerializer` | `PascalFileStubSerializer` |
| `getStubFactory(UNIT_HEADER)` | `PascalUnitHeaderStubFactory` |
| `getElementTypeForStubBuilder()` | `null` — the obsolete path, correctly unused |
| `header.name` on an open file | `Models.Person`, no exception |

The real cause was a test line: `PascalUnitHeaderStubImpl(null, names)`. A non-file stub with a null
parent is malformed — it has no containing file stub by construction — and the framework's post-test
validation tripped over it while trying to render the element. The lesson is the one from PR 4 in a new
costume: an exception surfaced by a test is not evidence about the product until the product is probed
directly. Reaching for an architectural explanation first cost an entire attempt.

### What is asserted

Nine tests, and the load-bearing one goes end to end **without opening the file**:
`StubIndex.getElements` hands back a `PascalUnitHeader` built by `createPsi` from a deserialized stub,
so reading its name exercises `serialize`, `deserialize` and `createPsi` together and proves the name
did not come from a parse. That is the structural substitute for a wall-clock threshold — it says what
regressed, and it cannot pass for the wrong reason.

Also covered: normalised keys (only the key form is stored), a namespaced unit indexed under its full
name and *not* under its last segment, lookup among 40 units, unknown units yielding null, and a unit
found by its declaration when the file name disagrees — which the old file-name matching could not do
at all.

Mutation-checked: removing the file-element-type serializer registration breaks 8 of the 9 tests;
removing the `getIElementType()` override breaks highlighting.

### Verified facts worth keeping

| Fact | How it was established |
|---|---|
| `fallbackStubElementType="com.intellij.psi.tree.IElementType"` in the BNF is load-bearing | the generated constructor is `PascalUnitHeaderImpl(PascalUnitHeaderStub, IElementType)` — read from the generated source, not assumed |
| `getIElementType()` must be overridden as `= elementTypeImpl` | otherwise the first highlighting pass dies with *"Not a stub type: UNIT_HEADER"*, because the inherited `getElementType()` casts to the obsolete `IStubElementType` |
| the override only compiles if the base declares `StubBasedPsiElement<T>` | `getIElementType` is a *default* method on that interface, not on `StubBasedPsiElementBase` |
| the stub-tree ROOT needs its own serializer via `registerStubSerializer(fileElementType, …)` | without it the index is **silently empty** — no error, no warning |
| a stubbed rule cannot share `PascalNamedElementImpl` | it extends `ASTWrapperPsiElement`; a stubbed element must extend `StubBasedPsiElementBase`. Hence `PascalNamedElementSupport`, holding the naming logic both bases delegate to. The plan did not anticipate this |
| adding a stub index makes test fixtures index on setup, and indexing cancels the daemon | highlighting tests then fail with *"You must not cancel daemon inside highlighting test"* and need `DumbModeTestUtils.waitForSmartMode(project)` first |
| `unit Models.Person;` declares the unit "Models.Person" | the one declaration whose name is the whole dotted string; stub and AST must agree or the answer depends on whether the file was parsed |

### Two plan premises that measurement contradicted

**"Latent dumb-mode bug".** The claim was that `PascalCompletionContributor` is `DumbAware` but
reaches `FileTypeIndex`, risking `IndexNotReadyException`. Measured: with `isDumb == true`,
`FileTypeIndex.getFiles` returns results and does not throw — file-type data comes from the VFS, not
from parsed content. No guard was added there, because a "return empty when dumb" façade would have
*degraded* working behaviour. The genuinely dumb-unsafe query is the new stub one, and
`PascalUnitResolver` guards exactly that, falling back to file names while indexing.

**The `isContentsLoaded` assertion.** It needs `PsiFileImpl.isContentsLoaded`, which lives in an
`impl` package §4.5 rules out, and every public alternative measures document caching rather than
parsing — which stub *indexing* legitimately triggers. A first attempt was written, found to be
vacuous, and deleted rather than kept as a test that passes for the wrong reason. The
`StubIndex.getElements` round trip above replaces it and is stronger.

## Milestone 4 — declaration stubs, indices and Go to Symbol (done)

**207 tests green**; `verifyPlugin` **Compatible**. Stub version bumped to 2.

Stubs for `typeDecl`, `routineDecl`, `constDecl` and `varDecl`, three indices (`PascalTypeIndex`,
`PascalRoutineIndex`, `PascalConstantIndex`), imported-symbol resolution rewired onto them, and
`PascalGotoSymbolContributor`.

### A serious defect this uncovered

**Resolving one unresolved name parsed every Pascal file in the directory.**
`PascalScopes.visibleDeclarations` climbed out of the `PsiFile` to its `PsiDirectory`, whose children
are the sibling *files*, and `declarationsDirectlyIn` asked each child for its element type — which
loads its AST. On every highlighting pass, for every name that was not local. The walk now stops at the
file, which is also the semantically correct boundary: everything beyond it arrives through `uses`, via
the indices.

This is exactly what the plan hoped a performance assertion would catch, and it was caught by a
*structural* one. The canary is `StubBasedPsiElement.getStub()`: it is non-null only while a file's AST
has not been loaded, so asserting that a cross-unit resolution yields a **stub-backed** element proves
no parse happened. It is public API, deterministic, and it names the regression instead of merely
noticing a slowdown — which is why it beat the `isContentsLoaded` approach that §4.5 ruled out.

### Design decisions worth recording

- **No section stubs.** The plan called for stubbing `interfaceSection`/`implementationSection` so §12.2
  would remain expressible. Instead each declaration stub stores an `interfaceVisible` flag, computed
  once at stub-build time when the PSI is available. §12.2 is fully expressible, with one boolean
  instead of two element types, two factories and two mixins.
- **Implementation-section declarations ARE indexed**, and marked not-interface-visible. §12.2 governs
  what an *importer* sees; Go to Symbol is the author asking about their own project, where a
  unit-private declaration is a legitimate destination. Importers filter on the flag; the chooser does
  not.
- **One index for constants and variables.** §11.5 names only `PascalConstantIndex`, and every caller
  wants the same thing from both — a value-carrying name visible from another unit — so a second index
  would double the on-disk cost to express a distinction no query makes.
- **`resolveAll` instead of enumerate-and-filter.** `PascalOverloads` used to pull every imported
  declaration and filter by name, which dragged a full PSI walk back onto the resolution path. It now
  looks the name up. `importedDeclarations` still enumerates — completion genuinely needs the whole set
  and no name-keyed index can produce it cheaply — but it is cached per file now, where it used to
  re-walk every used unit on **every miss**.
- **`ChooseByNameContributorEx`**, not the older `ChooseByNameContributor`: the extended form streams
  names and elements through processors, so the popup never materialises every symbol in the project to
  show ten of them.

### Two mistakes of mine, for the record

A fixture declared `unit Library;` — and `library` is a **reserved word**, so the file did not parse and
four index tests failed as though the index were broken. The same shape as the earlier `const Label`
fixture: when an index looks empty, suspect the fixture before the index.

`getName()` on the stub-backed base had been left reading the AST during the abandoned spike. That
silently defeats the entire point — results stay correct, paid for with a parse per lookup — and it was
caught only because the stub-backed assertion is ordered before anything that could load the AST.

### Member stubs (done, closing Milestone 4)

Stubs for `fieldDecl`, `propertyDecl` and `enumMember`, plus `PascalMemberIndex`. Methods are indexed in
**both** `PascalRoutineIndex` and `PascalMemberIndex`: a `routineDecl` inside a class body is both, and
which index a caller reaches for depends on whether it is resolving `Something.Method` or a bare name.
Stub version bumped to 3.

One index for all member kinds, because every query asks the same question — "is there a member called
this?" — and splitting by kind would multiply the on-disk cost to express a distinction the caller then
discards by checking the PSI type anyway.

**Pascal member visibility (`private`/`protected`/…) is deliberately not stored.** It is decided by the
last marker preceding the member in the body, so recording it would mean either duplicating that scan into
the stub or storing a value a later edit invalidates. It is only consulted once a type is already being
inspected, at which point the body is loaded anyway.

`classType`/`recordType` themselves are NOT stubbed. They carry no name of their own — the enclosing
`typeDecl` does, and that is already stubbed — so a stub for them would add a tree level and serialize
nothing.

### A test of mine that passed for the wrong reason

`testMemberCompletionAcrossUnitsDoesNotParseTheDeclaringUnit` was green, and its name was a lie. It
asserted only that an *unrelated* unit stayed unparsed; it never checked the declaring one. Measuring it
showed the declaring unit **is** parsed — `stub == null` after completion.

The reason is structural, not an oversight: completion needs *all* members of a type, and a name-keyed
index cannot answer "everything belonging to X", so `PascalMembers` still walks the class body. Named
lookup (`Item.Caption`) is already answerable from the index, which is what Go to Symbol now uses —
members, properties and enum members are all reachable there.

The test now asserts the measured reality, including the null stub, and says why. Making enumeration
stub-based will therefore make it fail and prompt an update rather than changing behaviour silently. That
would need either a second index keyed by owner, or a walk down the type's own stub tree.

## Milestone 4 — closed

Type and member resolution no longer parse the declaring unit. **270 tests green**; `verifyPlugin`
**Compatible**. Stub version 5.

The earlier conclusion — "completion needs *all* members of a type, and a name-keyed index cannot answer
that" — was looking at the wrong index. A type's member stubs are **direct children of its own stub**,
because `classType` is not stubbed and `DefaultStubBuilder` attaches deeper stubs to the nearest stubbed
ancestor. "All members of X" is therefore answerable from X's stub, with no index involved at all.

**Three separate parses had to go**, and each was invisible until measured:

1. `namedTypeOf` read `typeRef` to decide what kind of type it had. Now the stub carries `declaresBody`,
   which distinguishes `TWidget = class … end` from an alias like `TId = Integer` — an alias must still be
   followed, so it falls through to the PSI.
2. Member enumeration walked the class body. Now it reads the stub's children — but only when the type
   declares no ancestors, since inherited members need the ancestor *resolved* and the stub deliberately
   stores only `ancestorNames` (resolution during stub building is forbidden by §11.5).
3. **Helper discovery enumerated every declaration of every used unit** — the least obvious of the three,
   and it sat squarely on the member-completion path. Helpers are now indexed by the type they EXTEND
   (`PascalHelperIndex`), which is the only question ever asked of them.

### A correction to an earlier decision

The member-stub round argued against storing Pascal visibility in the stub, on the grounds that it is
derived from the last marker preceding the member and "a later edit would invalidate it". **That reasoning
was wrong**: stubs are rebuilt whenever the file changes, so a stored derivation cannot go stale. Without
it the choice was between parsing on every member lookup and silently offering private members to
importers. It is stored now, and `PascalVisibility.of` reads it before falling back to the body scan.

### A latent inconsistency this exposed

`Width, Height: Integer` is one declaration with two names, and the two paths disagreed about which name
it had: the PSI took the **last** identifier, the stub the **first**. A field's name therefore depended on
whether its file happened to be parsed — the hardest class of bug to reproduce.

They now agree on the first name of a declaration list, while a *qualified* name still takes its last
segment. The rules differ because the parts mean different things: in `A, B: Integer` both names are
declared and the first is simply primary, whereas in `TPerson.Describe` the earlier segments name an owner.
The index knows every name regardless, so lookup by `Height` still works.

### What remains

A full `completeBasic()` still ends with the declaring unit parsed — the resolution and member layers no
longer do it, which is asserted directly against the API where the measurement is unambiguous, but
something else in the completion pipeline touches the file. Isolating that is the next step; it is a
narrower question than the three above, all of which were in this plugin's own code.

Member *inheritance* also still falls back to the PSI, by design: walking an ancestor needs it resolved,
and resolving during stub building is not allowed. Closing that would mean resolving ancestors lazily at
query time from `ancestorNames`.

## Milestone 8 — Free Pascal toolchain, build and run (done)

**258 tests green** (6 skipped: the opt-in fpc integration suite); `verifyPlugin` **Compatible**, no
deprecation warnings.

Toolchain settings, detection, command building, diagnostics parsing, clickable errors in the console,
and a run configuration that compiles then executes.

### Everything about fpc was measured, not assumed

The compiler is the authority on its own behaviour (§35), so every flag and every output shape was
captured from fpc 3.2.3 before a line of parsing was written.

**The diagnostics have THREE shapes, not one.** The specification sketch in §15.8 shows only
`file(line,col) Severity: text`. Real output also contains:

```
errs.pas(7,11) Error: Identifier not found "Somma"     <- position with column
errs.pas(10) Fatal: There were 1 errors compiling ...  <- line, NO column
Fatal: Compilation aborted                             <- no position at all
Error: /usr/bin/ppcx64 returned an error exitcode      <- no position at all
```

A pattern demanding a column silently drops the two lines that tell the user the build stopped. Both
shapes are covered, and mutation-checked: tightening the pattern to require a column kills two tests.

**`Target OS: Linux for x86-64` has the exact shape of a diagnostic.** So does every banner line. The
parser therefore requires the prefix to be a *known* severity rather than any `Word:` — mutation:
accepting any word breaks three tests. The severity set is the five fpc actually emits (Fatal, Error,
Warning, Note, Hint); the `INFO`/`UNKNOWN` from the original sketch are gone, because nothing produces
them and an unreachable branch invites code that pretends to handle it.

**Flags verified by compiling with them**: `-Mobjfpc`, `-Mdelphi`, `-d<NAME>` (confirmed to reach
`{$IFDEF}`), `-Fu`, `-Fi`, `-Fl`, `-FU`, `-FE` (confirmed to place the executable), `-T<os>`, `-P<cpu>`,
and the probes `-iV`, `-iTP`, `-iTO`.

### Threading, deliberately

§0-bis point 3 flagged that `OSProcessHandler.waitFor()` now logs an error on the EDT or under a read
lock, and warned it would hit this milestone. It does not, because nothing calls it: probing and
compiling both go through `ExecUtil.execAndGetOutput` with an explicit timeout, and the compile runs
inside `startProcess`, which the platform already calls off the EDT. Avoiding the API entirely means a
later refactoring cannot reintroduce the violation. The toolchain probe additionally asserts it is not on
the EDT.

"Test toolchain" runs in a background task with a progress indicator and reports into a label — §15.4
asks for non-modal messages and asynchronous validation for external processes.

### Security posture (§27.1)

Arguments are built as a **list** and handed to `GeneralCommandLine`; no shell is ever involved. A path
with spaces therefore needs no quoting, and extra arguments are split on whitespace but never
interpreted — `-O2 ; rm -rf /tmp/x` arrives as inert arguments that fpc rejects. There is a test for
exactly that, and one asserting no argument carries quotes.

### Choices worth recording

- **Extra arguments come last, before the source**, so a user can deliberately override any flag the
  builder emitted. That is the only thing that makes a free-text field worth having, and there is a test
  pinning the ordering.
- **The target is never guessed.** With no OS/CPU configured, no `-T`/`-P` is emitted and fpc uses its own
  default — inventing one would break cross-compilation setups silently.
- **Version comparison is numeric and range-based** (§0-bis point 8): `3.2.10` must outrank `3.2.9`, and
  the minimum supported release stays 3.2.2 while the development baseline is 3.2.3.
- **Detected values are never persisted.** Version, CPU and OS are probed on demand; storing them would
  leave stale data in `.idea/pascal.xml` after a compiler upgrade (§15.2).
- **`ConfigurableProvider`, not `instance=`**, because the settings page needs the project and
  `BoundConfigurable` has no no-arg constructor for the platform to call.
- **The DSL's own browse field**, because the listener-based `TextFieldWithBrowseButton` API is deprecated
  and §0.6 rules deprecated APIs out. The first version used it and produced a warning.

### The fpc suite is opt-in, and verified to be

`PascalFpcIntegrationTest` skips entirely without `FPC_EXECUTABLE`, as §22.4 requires — checked both ways:
6 skipped without it, 6 run and pass with it, covering hello-world, a program with two units through a
unit path **containing a space**, output directories, defines reaching conditional compilation, both mode
flags, and that the parser matches what this compiler really prints.

```
FPC_EXECUTABLE="$(command -v fpc)" ./gradlew test --tests '*PascalFpcIntegrationTest*'
```

### Not done, and deliberately

Lazarus `lazbuild` (Milestone 9), the debugger (Milestone 12), and a build-view integration — the console
filter already makes diagnostics clickable, which is what §15.11 asks for; a second presentation of the
same data can wait for a reason to exist.

## Milestone 10 — inspections (first tranche)

**281 tests green**; `verifyPlugin` **Compatible**. Two inspections, each with a quick fix, a description
page and both a positive and a negative test.

- **Duplicate unit in a `uses` clause** + *Remove duplicate unit*. Needs no resolution, only the text of
  the clause, so it cannot produce a false positive from an incomplete symbol table. Case-insensitive, as
  Pascal is. The fix removes the separating comma too — deleting the item alone would leave `uses A, , B;`,
  and a quick fix that emits broken syntax is worse than the warning it resolved.
- **Unit name does not match file name** + *Rename unit to match the file*. FPC requires the two to agree,
  so a mismatch is a compile error rather than a matter of taste. A namespaced unit may be stored under its
  full name or its last segment, and both are accepted. The fix renames the *declaration* only: renaming
  the file would touch every `uses` clause referring to it, which is a refactoring needing a preview (§17.3
  lists it separately).

### The spec's first inspection is deliberately NOT implemented

§17.1 puts **unresolved reference** at the top of the list. Building it now would be a mistake: §12.7's
builtin symbol provider does not exist, so the resolver knows nothing about `WriteLn`, `Integer`, `Result`
or anything else from `System`. The inspection would underline most of a correct program.

§17.2 makes a low false-positive rate the primary requirement, and §34 records "falsi positivi semantici →
perdita fiducia" as a top risk. An inspection that fires on correct code is worse than one that does not
exist, so this one waits for the builtin provider. That is the prerequisite, not more inspection work.

Three others from §17.1 are held back for the same kind of reason, each with a specific cause rather than a
general one:

| Inspection | Why not yet |
|---|---|
| unused imported unit | a unit may be needed only for its `initialization` section, an operator overload or a helper — none of which look like a reference |
| `forward` without implementation | the implementation may arrive through an `{$I}` include, which is not composed into the unit yet (§20.5) |
| unused local variable | a variable used only inside `asm … end` would be flagged, and `asm` is tokenized but not parsed |

### Quick-fix discipline

Both fixes edit one declaration, locally and reversibly, and neither can break another file. That is the
§17.3 boundary: anything whose blast radius crosses a file belongs to refactoring, with a preview, not to a
quick fix.

## Milestone 11 — performance and scalability (measured)

**285 tests green** (6 skipped: opt-in fpc); `verifyPlugin` **Compatible**.

§18.2 is explicit that the budgets are *to be measured, not presumed*, and §18.6 asks for the figures to
be recorded here. These are real measurements from a synthetic corpus, not estimates.

### Reference machine and corpus

AMD Ryzen 9 7900X3D (24 threads), 61 GB RAM, Linux, JBR 25, IntelliJ IDEA 2026.2.0.1 test fixture.
Corpus: generated units, each with one class (a field and a method), one constant and one routine —
roughly the shape of ordinary Pascal code, and deliberately uniform so cost attaches to *count* rather
than to one pathological file.

### Figures

| Operation | Corpus | Measured |
|---|---|---|
| first index query (triggers indexing) | 800 units | 8 ms |
| index query, warm | 800 units | **0.19 ms** |
| unit resolution by name | 800 units | **0.07 ms** |
| cross-unit type resolution | 800 units | **0.14 ms** |
| member completion across units | 800 units | 184 ms |

Against §18.2: navigation from an index is budgeted under 100 ms and comes in at **0.07–0.19 ms**, three
orders of magnitude clear. Local completion is budgeted under 200 ms; cross-unit *member* completion
measures 184 ms — inside the budget but the one figure near it, and the first completion in a session
carries the residual parse noted under Milestone 4.

### Scaling, which matters more than any single figure

Per-query cost as the corpus grows 100 → 400 → 800 units: **0.275 → 0.210 → 0.105 ms**. It does not grow;
the decline is JIT warming. Unit lookups behave the same (0.025 → 0.025 → 0.015 ms). That is the shape an
index should have, and it is the evidence behind the claim — not a threshold.

Parsing, per statement, on files of 1 000 → 8 000 statements after warm-up: **0.0070 → 0.0025 → 0.0010 →
0.0011 ms**. Flat, so parsing is linear in file size as §18.2 requires; 8 000 statements parse and walk in
9 ms.

### A performance test of mine that proved nothing

The first version of `PascalScalabilityTest` compared per-query cost across corpus sizes and claimed to
prove constant-time lookup. **Mutating the resolver to bypass the index entirely did not trip it** —
because at a few hundred files a linear scan simply is not slow. The comparison could not distinguish the
two shapes, and presenting it as proof would have been false confidence.

It was rewritten into two honest kinds of assertion:

- **structural**, which is exact: on a 400-unit corpus, resolving a type, typing it and enumerating its
  members must all leave the declaration stub-backed. `getStub()` is non-null only while a file's AST has
  not been loaded, so this is deterministic and names the regression. Verified by mutation: removing the
  stub path from `namedTypeOf` trips it.
- **shape**, for parsing, where an 8× file genuinely would expose a quadratic parser.
- plus one **explicitly labelled smoke alarm** for order-of-magnitude regressions.

An earlier structural attempt was also too weak: it stopped at reference resolution, which returns a
declaration without ever *typing* it, so the mutation slipped through. The test now exercises the whole
chain — resolve, type, enumerate — because only the last two can load a file.

### Cache audit (§18.4)

Every cache goes through `CachedValuesManager` keyed on a `PsiFile` with
`PsiModificationTracker.MODIFICATION_COUNT` as its dependency: `PascalHelpers` candidates,
`PascalImportedSymbols` used-unit files and imported declarations. No service holds PSI, no `VirtualFile`
is cached without invalidation, and every resolution object is stateless. The platform's own leak
detection runs at teardown of all 285 tests, which is the standing check that nothing is retained.

## Builtin symbols, unresolved-reference inspection, fpcIntegrationTest task

**299 tests green** (6 skipped); `verifyPlugin` **Compatible**.

### §12.7 — builtin symbol provider

`PascalBuiltins`: predefined types, intrinsic routines, predefined constants, and the contextual `Result`
and `Self`. **Every name was verified by compiling with it**, in a program with no `uses` clause at all,
against fpc 3.2.3.

That check paid for itself immediately: **`IntToStr` and `StrToInt` are not intrinsics** — they live in
`SysUtils`. Listing them, as a from-memory list surely would have, would have made the plugin accept code
the compiler rejects: the opposite failure to a false positive, and just as damaging. `New`/`Dispose` went
the other way — their probe failed only because an untyped `Pointer` cannot be allocated that way, not
because they are absent.

The table carries a `VERSION` so anything derived from it can be invalidated, and is structured so a
provider reading the RTL of the *configured* toolchain can replace it later, as §12.7 prefers.

### §17.1 point 1 — unresolved reference

The inspection §17.1 lists first, and the one held back longest: without the table above it would have
underlined `WriteLn`, `Integer` and `Result` in every correct program. It stays silent wherever the
evidence is incomplete — a builtin, a file with a parse error (the parser has already spoken, §17.2), a
file using compiler directives (conditional compilation is not evaluated yet, §20.4, so a declaration may
sit in a branch the plugin cannot see), or a qualified name, where the receiver's type drives resolution.

### The defect it immediately found

`function Add(A, B: Integer)` — and the inspection reported **`B`** as unresolved in a perfectly correct
program.

`A, B: Integer` is ONE PSI element declaring TWO names, and scope resolution compared the element's single
`getName()`. So exactly one of the two ever resolved, and *which* one depended on how `getName()` happened
to pick — which had itself changed when the AST and stub were aligned earlier. Member completion had the
same gap: a record with `X, Y: Integer` offered only `X`.

`PascalDeclaredNames` now answers "every name this declaration introduces", reading the stub where there is
one, and resolution and completion both use it. Three tests cover it: a multi-name parameter, a multi-name
variable, and a multi-name field in completion.

This is the argument for building the inspection at all, in one example: it is a consistency check over the
resolver, and it found a bug the resolver's own tests had never posed.

### §22.4 — `fpcIntegrationTest`

The task the specification names now exists. Two things about it are deliberate:

- it takes the **classpath** from `test`, because the IntelliJ Platform plugin puts the platform jars and
  the Kotlin stdlib there (this project bundles no stdlib of its own, §2.2) — a classpath assembled from
  `sourceSets` dies with `NoClassDefFoundError: kotlin/Pair`;
- it does **not** copy that task's system properties or JVM arguments. Those install the platform's own
  class loader, which only works alongside the rest of the harness; taking half of it makes the JVM fail
  to start outright. These tests are plain JUnit — platform *classes*, not the platform *runtime*.

Verified both ways: 6 run and pass with `FPC_EXECUTABLE`, 6 skip without it.

## Add unit to `uses`, and builtins in completion (M10 / M7 / M6)

**308 tests green** (6 skipped); `verifyPlugin` **Compatible**.

### §17.3, §14.4 — "Add missing unit to uses"

Offered as a fix on an unresolved name, listing the units that actually declare it. **Only possible now
that declarations are indexed**: answering "which unit declares `TCircle`?" used to mean parsing every file
in the project, exactly the scan §12.5 forbids.

Candidates are restricted to **interface-visible** declarations, because importing a unit does not expose
its `implementation` section (§12.2). A fix that would not actually fix anything is worse than no fix, and
there is a test for it.

The clause is written into the **interface** `uses` when one exists, since a name used in the interface
section cannot be satisfied by an implementation import, and a new clause is created after the file's
header when there is none. A test asserts the name *resolves* afterwards — the only assertion that proves
the fix worked rather than merely edited text.

A bug worth recording: the first version silently did nothing on `program` files, because it anchored on
`unitHeader` and a program has a `programHeader`. It failed on exactly the files most likely to have no
`uses` clause yet.

### §13.1 level 1, §12.7 — builtins in completion

Completion never offered `WriteLn`, `Integer` or `Length`: the names existed nowhere until the builtin
table did. They are offered now, **after** the scope declarations, so a local called `Copy` outranks the
intrinsic — the local is what the code at the caret means.

They are presented in Free Pascal's conventional casing (`WriteLn`, not `writeln`): the sets are stored
normalised because that is what lookup needs, but a lower-cased name in a popup reads as a mistake.

## Milestone 10 — second tranche, and "Implement Methods" (M7)

**320 tests green** (6 skipped); `verifyPlugin` **Compatible**. Five inspections now, plus the fix that
resolves the fourth.

- **Routine declared but not implemented** (§17.1 point 4) + **Generate implementation** (§14.4 "Implement
  Methods"). The generated heading is **copied verbatim** from the declaration, never rebuilt from its
  parts: a reconstruction has to re-emit parameter modifiers, defaults, calling conventions and generic
  parameters, and one lost in translation gives a body whose signature silently differs — which FPC
  rejects with an error pointing at the wrong line. A test declares `function Add(const A, B: Integer)`
  precisely to check `const` survives.
- **Unused local variable** (§17.1 point 6), scoped to variables declared inside a routine. A unit-level
  variable can be read by any importer, and deciding it is unused needs a project-wide search that §12.5
  rules out of an on-the-fly inspection.

`PascalInspectionGuards` now holds the conditions under which any inspection reasoning about *absence*
must stay silent — parse error, compiler directive, `asm` block — because each one re-deriving them is how
such a list drifts apart.

### Two bugs of mine, both caught by tests

**Arity counted type names.** `signatureOf` counted every IDENTIFIER in the parameter list, so
`(A: Integer)` came out as arity 2 and every single-parameter routine matched every two-parameter one —
defeating the §20.6 rule the signature existed to honour. It now counts inside the identifier lists only.

**PSI insertion produced an inconsistent stub tree.** Adding the generated routine as a PSI child made the
platform's consistency check fail: the tree did not match a re-parse of the same text. That is a real
inconsistency, not a test artefact — a stub tree disagreeing with its file is what corrupts navigation
later. The fix now inserts *text* and lets the parser produce the tree, which is consistent by
construction. This is generation, not renaming, so Appendix E's objection to string surgery does not
apply: nothing existing is rewritten.

### Still deliberately absent

| §17.1 | Why |
|---|---|
| unused parameter | an overriding method must keep its signature, so an unused parameter is often required; flagging it is noise |
| unused imported unit | a unit may be needed only for its `initialization` section, an operator overload or a helper — none of which look like a reference |
| unreachable code | needs control-flow analysis that does not exist |
| result possibly unassigned | needs data-flow analysis that does not exist |

## Milestone 6 — type-aware completion (level 5)

**325 tests green** (6 skipped); `verifyPlugin` **Compatible**.

A candidate whose type matches what the position expects is promoted, through
`PrioritizedLookupElement` — the platform's own ranking channel, so this cooperates with the IDE's
ordering instead of fighting it.

**Ranking, never filtering.** Every test asserts both halves: the matching candidate is promoted *and*
the non-matching one is still offered. Getting the expected type wrong must cost the user a worse
ordering, never a candidate they cannot reach — which is also why `PascalExpectedType` returns null
freely instead of reaching for a plausible answer.

Recognised positions: the right-hand side of an assignment, and a variable initialiser. A **parameter
position is deliberately not attempted**: it needs overload resolution against a partially typed argument
list, which is a different problem, and a half-right answer there would demote the correct candidate.

Mutation-checked: removing the priority boost breaks the two ranking tests while the "still offered" ones
stay green, which is exactly the split that proves ranking and availability are independent.

## Remaining constructs, conditional compilation and include navigation

**353 tests green** (6 skipped); `verifyPlugin` **Compatible**. Every construct below was compiled with
fpc 3.2.3 before a grammar rule was written for it.

### The five constructs that were tokenized but not parsed

- **Operator overloading** — `operator + (…)`, `operator := (…)`. A routine named by a *symbol* rather than
  an identifier, which `qualifiedName` could never match.
- **`exports` clause**, including the `name 'X'` / `index N` qualifiers, which are contextual keywords.
- **Numeric labels** — `label 1; … 1:`. Labels could only be identifiers, and a labelled statement had no
  rule at all.
- **Escaped identifiers** — `&begin`, which lets a reserved word be used as a name. It shares its opener
  with the `&777` octal literal, so the lexer rules are ordered to try the identifier first; a test uses
  `&end := &777` to pin both down in one line.
- **`asm … end`**, as an **opaque** block. The body is consumed token by token via a new
  `consumeAnyToken` external rule. The plugin has no business parsing assembly, but it does need to know
  where the block ends — and a test asserts the statement *after* an `asm` block still parses, which is
  the whole point.

### §20.4 phase 2 — conditional compilation

`{$IFDEF}`, `{$IFNDEF}`, `{$ELSE}`, `{$ENDIF}`, `{$DEFINE}` and `{$UNDEF}` are evaluated against the
project's defines, and inactive branches are greyed out.

**Nothing is removed from the PSI**, as §20.4 requires: the excluded code stays parsed, editable and
navigable, and a test asserts exactly that. Removing it would be the easy implementation and the wrong
one — the user could no longer edit the branch this configuration does not build.

`{$DEFINE}` and `{$UNDEF}` inside a file are honoured in source order on top of the project's, which is
what makes a unit that sets its own flags behave. A conditional nested inside a dead branch is dead
whatever it says, and is reported once rather than twice.

Two deliberate limits: `{$IF <expression>}` is **not** evaluated — that is phase 3, and an unrecognised
conditional leaves everything after it *active*, because showing code as live when it might not be is the
safer error. And the compiler's own target-dependent symbols are **not** invented; guessing them would
grey out real code on a mismatch.

The defines come from the toolchain configuration rather than a second list of their own: a symbol that
changes what FPC compiles and a symbol that changes what the editor greys out must be the same symbol, or
the editor is lying.

### §20.5 phase 1 — include navigation

`{$I file.inc}` and `{$INCLUDE file.inc}` are Ctrl+Click-able, with the reference covering the path only so
a click lands where the user aimed. Resolution is relative to the including file, which is what FPC tries
first; the configured include paths are deliberately not consulted yet, since a wrong guess navigates to
the wrong file — worse than not navigating.

`{$I+}` and `{$I-}` are the I/O-checking switch, not includes, and there is a test for that overlap.

Composing an include's declarations into the including unit remains a later phase, and §20.5's rule stands:
an include is never implemented by pasting text into the document, because the same fragment can be
included from several units with different meanings.

## Milestone 7 — Introduce Variable (§14.4)

**360 tests green** (6 skipped); `verifyPlugin` **Compatible**. Wired into Refactor | Extract through
`RefactoringSupportProvider`.

The decision is split from the edit — `PascalIntroduceVariable` returns a *plan* — so what to declare,
where, and whether it is safe at all can be tested without an editor. That split matters more here than
usual, because **refusing is a large part of the behaviour**.

Pascal offers no `var x := expr` in the dialect targeted first, so a declaration needs an explicit type.
When the type cannot be inferred the refactoring **declines and says why**, rather than guessing: a wrong
type produces code that does not compile, at a place the user did not choose. Four of the seven tests are
refusals — unknown type, outside a routine, a partial selection.

`typeOfExpression` was added for it, and is deliberately narrow: a literal, a name, a member chain.
**Arithmetic is not folded** — `A + B` is Unknown even when both operands are Integer — because the result
type depends on promotion rules and on operator overloads, and a plausible-looking answer would be wrong
exactly where it matters. A one-character literal types as `Char`, not `string`, which is what Pascal says.

Two details that are easy to get wrong and are pinned by tests: the generated name is checked against the
real **scope** rather than against the file's text, so it cannot shadow something the surrounding code
still refers to; and the expression is replaced **before** the declaration is inserted, because inserting
first shifts every offset after it — including the one being replaced.

### The heavier refactorings, and why not yet

| §14.4 | Why not |
|---|---|
| Extract Routine | needs data-flow to decide which locals become parameters and which become results; getting it wrong silently changes behaviour |
| Change Signature | must update every call site across units, which needs the call graph and a preview |
| Safe Delete | needs the same usage search as Find Usages plus a conflict UI; the search exists, the conflict model does not |
| Optimize Uses | rests on "unused import" analysis, which is unsafe while a unit can be needed only for its `initialization`, an operator overload or a helper |

Each of those is a prerequisite problem rather than a UI problem, which is why none was started
half-way.

## WP1 — Continuous integration (done)

`.github/workflows/` existed nowhere: 40 commits and 360 tests had only ever run on one developer
machine. That was the project's largest operational risk and the cheapest to remove, which is why the
roadmap put it first.

**`build.yml`** — on push to main and on every PR: test, then
`verifyPluginProjectConfiguration verifyPluginStructure verifyPlugin`, then `buildPlugin`, uploading the
ZIP as an artifact. A second job installs Free Pascal and runs the differential suite.

Three deliberate details:

- **Gradle caching is not optional.** Resolving the IntelliJ Platform pulls the IDE distribution
  (~2 GB); without a warm `~/.gradle/caches` every run re-downloads it.
- **The §25.1 template's conditional grammar step is gone.** It guarded a milestone-0 state where the
  grammars might not exist; `test` has depended on `generateLexer`/`generateParser` since Task 5.
- **Ubuntu ships fpc 3.2.2**, which is the *minimum supported* release (§2.1, §0-bis point 8) while
  development happens on 3.2.3. The FPC job therefore doubles as the lower-bound check the
  specification asks for: a differential test failing only there is a finding about 3.2.2, not a flake.

**`compatibility.yml`** — weekly and on demand, `verifyPlugin` only, archiving the verifier report so a
failure can be diagnosed without reproducing it locally. Scheduled rather than per-push because nothing
in this repository changes the answer; the IDE does.

Action majors were re-checked against the GitHub API rather than taken from the specification
(§35): checkout v7, setup-java v5, gradle/actions v6, upload-artifact v7 are all current.

The whole sequence was run locally from a cold configuration cache before being committed — the point
of a CI file is that it works, and a workflow that has only ever been read is not evidence.

**22 merged remote branches deleted**, each verified to be an ancestor of `main` first, so no commit
was lost. `origin` now carries `main` alone. (The first attempt failed atomically because
`--format='%(refname:short)'` renders `origin/HEAD` as bare `origin`, which slipped past the filter and
took the whole push down with it.)

## WP2 — Repository hygiene (done)

**364 tests green** (6 skipped); `verifyPlugin` **Compatible**.

**README rewritten.** It had claimed "pre-implementation / bootstrap" and "Nothing has been built or
validated in CI yet" for forty commits, and referred to `CLAUDE.md` as "to be added in Task 1". It now
describes what the plugin does, how an end user **installs it from ZIP** (§23.8 — select the ZIP, do not
extract), how to set up the toolchain, and how to develop; the "not yet" list is explicit so nothing is
promised that does not exist (§3.1).

**`docs/ARCHITECTURE.md`** and **`docs/RESOLUTION.md`** written — both required by the §5 layout and
§7.2, both absent until now. ARCHITECTURE describes the five §4.2 layers and where each lives, why
`PascalParserUtil` is Java, the stub design and the `getStub() != null` performance invariant, the
threading rules actually in force, and the one case-insensitivity function. RESOLUTION describes the
pipeline in the order the code tries it, the two independent visibility rules, heritage classification,
the three compiler-verified helper facts, overloads, generics substitution, dumb-mode fallbacks, and
what resolution deliberately does not do.

**The three hardcoded refusal strings** in `PascalIntroduceVariable.kt` now come from `PascalBundle`
(§24.5). A test compares the refusal against the bundle rather than against a copy of the wording, so
rephrasing a message does not break it — only bypassing the bundle does.

### A real gap the coverage sweep uncovered

Reviewing `GRAMMAR-COVERAGE.md` row by row, the `uses` clause claimed completion support. Probing it
showed the popup was **empty**: `PascalUsesItemMixin.getVariants()` returned the unit names, but
reference variants are not merged into completion for that element. Measured, not assumed.

Unit-name completion now lives in the contributor, scoped so a `uses` clause offers *only* units — a
local, a keyword or a builtin there would bury the single useful answer — and excluding the unit being
edited, since a unit cannot use itself.

Then the popup showed every name **twice**, which was also my doing: with the contributor added, the
mixin's `getVariants()` became a second source and the platform merged them. `getVariants()` is now
empty, exactly as `PascalIdentifierReference` resolved the same collision earlier.

One test was rewritten mid-flight for honesty: `BasePlatformTestCase` shares its light project — and
therefore its index — across test classes in a run, so a `uses` popup legitimately contains units the
test never wrote. Asserting exact membership there would be asserting the run order. The test now
asserts the *property* (non-empty, duplicate-free) and membership is asserted where it is meaningful,
against the resolver in `PascalUnitIndexTest`.

The matrix was also corrected where it **understated** Tranche A: unit headers, `uses`, declaration
sections, routines, parameters and simple references all have working resolution and completion and had
been marked planned. Two rows were corrected in the other direction: `goto`/label parses but label
references do not resolve, and operator *calls* do not resolve to their overload.

### Not verified

The CI workflows from WP1 are committed and their command sequence was run locally from a cold
configuration cache, but the repository is **private** and this session has no authenticated GitHub
access, so **the first actual workflow run is unconfirmed**. Someone with access should check the
Actions tab once, particularly that the Gradle cache warms on the second run.

## WP3 — real-corpus harness (partial: two parser defects fixed, one serious finding open)

**370 tests green** (6 skipped); `verifyPlugin` **Compatible**. The corpus baseline is **not** complete —
see the open finding at the end, which is worth more than the baseline would have been.

### The harness

`corpus/manifest.json` records what is tested without committing it (§18.5): the local `fpc-src` tree
(8 322 files, 894 k lines in the RTL alone) and, for CI, archives pinned to `release_3_2_2` — the
*minimum* supported compiler, so CI tests the lower bound. `fetchCorpus` downloads and checksums them;
`corpusTest` runs the parser over whatever is configured.

```
PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest
```

### Two real defects the corpus found, both compiler-verified

**Forward class declarations.** `TA = class;` is valid FPC and did not parse — `classType` required
`END`. Generated bindings contain hundreds inside a single `type` section.

**Constant aggregates.** `(1, 2, 3)` for arrays and `(Field: value; Field: value)` for records did not
parse at all. This was the expensive one: an RTL codepage table with 256 record aggregates nested inside
one array aggregate — in a file of **543 lines** — stalled a run indefinitely, because every inner
aggregate failed and the outer one retried around each failure. Fixing it dropped the error count over
the first 200 RTL files from **23 705 to 1 500**, a 94% reduction, and the whole charmaps directory now
parses in 9 seconds.

Both fixes carry a correctness test *and* a cost guard (300 forward declarations, 256 aggregates, with a
time bound), because a fix that is correct but still quadratic solves nothing here.

### RESOLVED: the open finding was a parser hang reachable from ordinary code

`rtl/darwin/console.pp` (3 475 lines, a C header conversion) stalls the parser — and **a 20-second
watchdog does not interrupt it**. The run sat on that one file for ~290 seconds despite an active
`ProgressIndicator` cancellation.

Grammar-Kit's generated parser calls `ProgressIndicatorProvider.checkCanceled()` in its recursion guards,
so a parse that ignores cancellation is not merely slow: it is somewhere those guards never reach — a
lexer loop, or a construct that spins without recursing. **In the IDE that is a frozen editor**, which is
a more serious defect than any number of error elements.

The bisect was mechanical once the harness named its own position: prefixes of the file every 100 lines,
then every 10, narrowed it to ten lines that turned out to contain nothing special — just more function
declarations, identical in shape to the ones before. The cause was therefore not a construct but
**accumulation**, and a synthetic reproduction pinned it exactly: **thirty body-less function declarations
in an interface section are enough to hang the parser**.

`routineBody` begins with `declaration*`, so it was attempted for every routine, including the body-less
ones that fill an interface section. Each attempt swallowed the following declarations, failed to find
`begin`, and backtracked; the next attempt repeated it one declaration further along.

**This was reachable by opening ordinary Pascal code** — nearly every real unit declares more than thirty
routines in its interface. It stayed invisible because every fixture in the suite used a handful.

The fix is a zero-width guard, `routineHasBody`, in two steps: if the next token opens a body or a local
declaration section the answer is yes — a body-less declaration is never followed by `var` — and otherwise
a short bounded scan for `begin`/`asm`, stopping at `implementation`. That last step is what separates the
two shapes that look identical at one token: an interface section has no `begin` at all before
`implementation`, while a routine whose nested routine precedes its body does.

Running out of window answers "no", which is the safe direction: a body that really was there becomes a
local error rather than a hang.

Measured after the fix: 800 declarations parse in 1 978 ms with zero errors, where 30 used to hang
indefinitely. A residual superlinear term remains — 0.67 ms per declaration at 100, 2.46 at 800 — and it is
**not** the guard's scan: shrinking that window from 2 000 tokens to 64 changed nothing. Worth chasing, but
2 seconds for 800 declarations is a slow file, not a frozen editor.

### Corpus baseline (2026-07-27)

The run that could not finish now takes **35 seconds**.

| | |
|---|---|
| Files | 1 636 (3 skipped, over 20 000 lines) |
| Lines | 738 697 |
| **Exceptions or hangs** | **0** — the one hard guarantee (§8.4, §9.10) |
| Clean parses | 653 (**39.9%**) |
| Error elements | **5 769** |
| Runtime | 25 s |

Cumulative across the triage rounds so far: **135 081 → 5 769 error elements (−95.7%)**, clean parses
32.0% → 39.9%, and the run that once could not finish at all now takes 25 seconds. Floor now 0.38.

### First triage round: nested record aggregates

One construct accounted for **115 458 of the original 135 081 error elements** — 85% of the total, in two
files. The RTL's generated Unicode tables hold 4 065 nested aggregates, every one of them shaped

```pascal
(CategoryData : 232; …; SimpleUpperCase : (byte0 : $00; byte1 : $00; byte2 : $00;); …)
```

The nesting was already handled; what was not is the **trailing separator before the closing paren**.

Verified with fpc 3.2.3, and the distinction is worth encoding rather than smoothing over: a trailing
**semicolon** is valid — it terminates the last field, exactly as in a record type declaration — while a
trailing **comma** in an array aggregate is rejected. Accepting both would make the plugin agree with code
the compiler refuses, which is the mirror image of a false positive and no better.

Total error elements fell from 135 081 to **19 572**. The floor is now 0.31.

### Second triage round: routine directives with arguments

The Win32/WinCE family — `func.inc` (1 010 errors), `coredll.inc` (840), `winprocsh.inc` (695) and
siblings — was indeed one construct:

```pascal
function AccessCheck(…): WINBOOL; external 'advapi32' name 'AccessCheck';
function GetRandomRgn(…): WINT; stdcall; external 'gdi32';
```

`routineDirective` accepted only a bare word before its semicolon, so every argument broke the
declaration. Directives now take arguments. These words — `external`, `stdcall`, `register`, `safecall`,
`varargs` — are **contextual keywords**: ordinary identifiers everywhere else, so they stay out of the
lexer's keyword table.

Fixing that exposed a flaw in the body guard from the previous round. `external` and `forward` say the
body lives elsewhere, so a routine carrying either must not take one — but the guard saw the `begin` that
starts the enclosing **program or library** and handed the main block to the routine, leaving the program
with no body at all. `routineTail` now has two alternatives and an import marker that ordinary directives
cannot swallow.

Worth noting how it surfaced: the first fixture written for the fix used `procedure F; register;` with no
body, which fpc rejects — so the initial failure was a bad fixture. Correcting the fixture to valid code
made the *real* defect visible underneath it. A test that fails is not yet evidence of where the fault is.

Errors fell 19 572 → **5 769**, clean parses 32.6% → **39.9%**, runtime 37 s → 25 s.

The next queue is Amiga/MorphOS library bindings (`doslibf.inc`, `execf.inc`, 262 and 195 errors) and
embedded ARM register maps — two smaller families, ~1 100 errors between them.

`CLEAN_SHARE_FLOOR` is set to 0.28, just under the observed figure. Two triage queues are written for
every run — worst by error count, and slowest — because *slow* and *wrong* need different fixes.

32% is a starting point, not a result. The next rounds take the worst files from the report, reduce each
to a minimal fixture, verify the construct with fpc, fix, and raise the floor.

### What this exercise cost, and why

The first hour produced nothing because the harness was instrumented *afterwards*: Gradle buffers a test
task's output until it finishes, so "slow" and "hung" were indistinguishable. Progress now goes to a
**file**, with the current filename, per-file timing, heap usage and a per-file watchdog.

Three self-inflicted detours, recorded so they are not repeated:

- A throwaway probe class was left in the **default test source set**, so `./gradlew test` ran it and
  hung on the pathological file. That was misread as "I broke the build", and a bisect of the Gradle
  changes followed — which wrongly blamed `jvmArgumentProviders.addAll(...)`, the one line that is
  actually required (the platform's `--add-opens` live there, and without them the test JVM does not
  start at all). The build had never been broken.
- A `pkill` killed the shell's own process group, losing a file that was believed written.
- The stalling file was first identified by reproducing the harness's file ordering in a script. That was
  wrong — `Path`'s natural order is per-segment, not the string order a script produces — and the wrong
  file was blamed. The harness now records its own position instead of it being inferred.

## Milestone 9 — Lazarus, read-only (2026-07-27)

Three facts decided the design, all taken from the 485 `.lpi` files Lazarus 4.8 ships rather than from
documentation, because there is no published schema and the format has drifted across nine versions:

- repeated elements appear **both** numbered (`<Unit0>`) and bare (`<Unit>`), sometimes in files of the
  same vintage, so both spellings are read and document order is what counts;
- `MainUnit` is an **index** into that list — §16.3's warning is literal, and an index addressing nothing
  now yields no main unit rather than a neighbouring one;
- `PathDelim` declares the separator the file was written with and agrees with the paths inside in all
  485 files, so a Windows-authored project reads correctly on Linux without guessing.

The macro inventory §16.4 demands is the 16 macros those files actually use. None is expanded: expansion
needs the surrounding Lazarus installation and the active mode, and a path with an unexpanded macro is
reported as skipped rather than imported as a directory that does not exist.

Import computes a **plan** which is displayed and only then applied, and which only ever adds. That is
what makes §16.6's "never destructive" checkable by the person clicking Import rather than merely
promised in a method body. Five mutations of the planner — overwrite an existing target, import macro
paths anyway, re-add configured paths, clobber the main source, replace instead of append — are each
caught by a test.

`lazbuild` is a **separate** run configuration type. It answers a different question from fpc: it reads
the `.lpi` and decides the flags itself, including package dependencies the plugin does not model.
It builds and does not run the result, because a Lazarus project's entry point is frequently a GUI
application whose executable path would have to be guessed. Option spellings came from `lazbuild --help`
on the installed 4.8, and the generated command line was used to build a real project — with a space in
its path and a non-default build mode — which produced the binary that mode names.

The first draft of the import UI cost three deprecated-API usages (`Messages.showChooseDialog` twice,
`DumbService.runReadActionInSmartMode`). Replacing the prompt sequence with a single UI DSL v2 dialog
removed two of them and produced the better design anyway, since the choices interact; the third became
`ReadAction.nonBlocking().inSmartMode()`. The verifier is back to Compatible with no deprecated usage.

## Corpus, third round (2026-07-27)

Widening the corpus from the RTL to the **whole** installed FPC tree — packages included, 7 595 files
and 3.06 M lines — immediately found what 1 636 files had not: `packages/winunits-jedi/src/jwasspi.pas`
stalled the parser for minutes, and the per-file watchdog never fired, because the recursion never
reached a cancellation point. In the IDE that is a frozen editor, not a slow one.

A thread dump named the loop rather than leaving it to be guessed: `declaration → routineDecl →
routineTail → definedRoutine → routineBody → declaration`, fourteen levels deep. The body guard treated
a following `type` as proof of a local section, but in an `interface` section that `type` belongs to the
unit — so every one of the 217 body-less declarations opened a speculative body containing all the
declarations after it. Twenty-four synthetic pairs took minutes; eight took 31 ms.

The guard no longer guesses at one token, and no longer scans a fixed window either — a window wide
enough to be right made the guard itself quadratic, since it runs once per declaration. It now finds
every `begin`/`asm`, `implementation` and routine **header** in one pass over the token stream, caches
them on the builder, and answers by binary search. The rule: a `begin` reached past more than one
intervening header belongs to somebody else. One header is what a routine whose body opens with a nested
routine legitimately has; a run of declarations has many. That is also what separates an include fragment
guarded by `{$ifdef INTERFACE}` — implementations in the same file, no `implementation` keyword anywhere
— from a routine that really does have a body.

Two things worth recording about the investigation:

- A second file, `packages/cocoaint/src/foundation/InlineFunctions.inc`, *appeared* to stall the run.
  It does not: in isolation it parses in 45 ms, with or without the fix. The observation came from a
  progress file left by a run that had already been killed. The refinement it seemed to justify was kept
  only after a **structural** test showed it does something real (declarations and bodies staying
  siblings), and the timing test written for it was deleted.
- Mutation testing then found the refinement's condition was dead code — the counter guarding it already
  guaranteed it — and that one branch (`implementation` stopping the scan) is not load-bearing at all,
  since the grammar rejects a body that is not there. That branch was kept, with a comment saying
  plainly that no test can tell it from its absence and why it earns its place anyway.

MacPascal files are now excluded **by mode** rather than only by directory. §3.1 makes macpas an explicit
non-goal, and `{$ifc}`/`{$endc}`/`{$setc}` is a different language in the parts that matter; the 478
files concerned are Apple's framework bindings under `univint`. Counting them measured the distance to a
goal the project does not have. Note this *lowered* the clean share (42.4% → 41.0%): most of them parsed
cleanly, and their 2 685 errors came with 312 clean files.

One grammar gap closed in the same round: an operator may **name its result** —
`operator + (const A, B: TV) R: TV;` — which fpc 3.2.3 accepts alongside the anonymous form. 480 errors,
most of them in `packages/rtl-extra/src/inc/matrix.pp`, where every conversion operator uses it.

Left in the queue, with numbers, so the next round starts from evidence rather than from a guess:
`SysCall`/`location 'd1'` register bindings for Amiga and MorphOS (~700 errors, platform-specific),
`packages/httpd13/src/ap_config.inc` (563), and the embedded ARM register maps (~470).

## Release 1.0.0 (2026-07-27)

Version `1.0.0`, packaged as `build/distributions/object-pascal-intellij-1.0.0.zip` for installation
from disk. Not published to the Marketplace — that was decided against for this release, and §33 leaves
the decision with the project owner in any case.

The Appendix C checklist, with **how** each line was established rather than a tick:

| Check | Result | Established by |
|---|---|---|
| `buildPlugin` produces a ZIP | ✅ | 4 entries, 755 KB, descriptor reports `1.0.0` / `since-build 262` |
| No Kotlin stdlib bundled (§2.2) | ✅ | no `kotlin-stdlib` entry in the archive |
| No secrets, sandbox files or IDE caches packaged | ✅ | no `.env`, `local.properties`, `sandbox` or `.idea/` entries |
| Plugin loads with no exception | ✅ | `runIde` sandbox, 153 s; the only load problems logged are bundled Ultimate plugins unrelated to this one |
| Plugin Verifier against IU-262.8665.337 | ✅ | `Compatible`, no deprecated and no scheduled-for-removal usage |
| No internal API | ✅ | verifier, plus the standing rule in §0.6 |
| Parser survives real code | ✅ | 7 595 files / 3.06 M lines, zero exceptions, zero files abandoned |
| fpc build, run and diagnostics | ✅ | `fpcIntegrationTest` against the installed fpc 3.2.3: 6 differential tests, all green |
| Lazarus import is read-only | ✅ | the reader never writes; verified over the 485 `.lpi` files of Lazarus 4.8 |
| `lazbuild` runs | ✅ | the generated command line built a real project with a space in its path and a non-default build mode |
| Editing, semantics, refactoring | ✅ | the automated suite; not re-checked by hand |
| **Install from disk into a second IDE** | ⬜ | **left to the project owner**: it requires their IDE, and nothing here can stand in for it |
| **CI workflows actually run** | ⬜ | **left to the project owner**: the repository is private and this session has no authenticated access to it |

One build-configuration defect surfaced while running that checklist, which is the argument for running it
rather than assuming: `fpcIntegrationTest` had been copying `test`'s classpath during configuration, but
the IntelliJ Platform plugin rewrites that classpath while the build runs — so the task started with the
platform jars and none of the project's own classes and died in `initializationError`. It had been passing
earlier only because a full `test` run happened to leave the right state behind. The outputs are now added
explicitly.

## The compiler was waited for on the EDT (1.4.2)

Reported from a real run: pressing Run logged
`Synchronous execution on EDT: /usr/bin/fpc -Mobjfpc …/pascal001.lpr`, from
`OSProcessHandler.waitFor()` down through `PascalCommandLineState.compile`.

The class documented the opposite of the truth — it claimed `startProcess()` was called off the EDT, and
the choice of `ExecUtil.execAndGetOutput` rested on that claim. The stack says otherwise:
`DefaultRunProgramRunner.execute` → `ExecutionManagerImpl.startRunProfile` →
`TransactionGuardImpl.runWithWritingAllowed`, all on the EDT under the write-intent lock. So every run
blocked the whole IDE for the length of the build, and §0-bis item 3 — which had anticipated exactly this
— was being violated by the one place it named.

The compile now happens inside `runWithModalProgressBlocking`, whose body runs on a background
dispatcher regardless of the caller, and the compiler is waited for through a `CapturingProcessHandler`
that is destroyed if the coroutine is cancelled, so Cancel kills fpc rather than orphaning it (§15.9).

**The first attempt at a test passed against the broken code**, which was the useful part of the
exercise: `OSProcessHandler.checkEdtAndReadAction` returns immediately when
`Application.isHeadlessEnvironment()` — so the platform's own guard is silent in tests and can never
fail one. The test therefore asserts the property directly: it first asserts that it is itself running on
the EDT (`BasePlatformTestCase` is, which is what makes it a faithful stand-in for the platform's caller),
and an explicit `check(!isDispatchThread)` next to the wait turns a regression into a failure. Verified by
mutation: restoring the direct call fails both tests of `PascalCommandLineStateTest` with
`IllegalStateException`. The guard is load-bearing — without it the test would pass against the bug, as
the first version did.

Gates: 513 tests green; `verifyPluginProjectConfiguration`, `verifyPluginStructure`, `buildPlugin`, and
Plugin Verifier `com.activemind.pascal against IU-262.8665.337: Compatible` — the last confirming
`runWithModalProgressBlocking` is public API, not internal.

## The run package was never in the repository (1.4.2)

Surfaced by running `git status` after the fix above and finding the changed Kotlin file absent from it.
`.gitignore` line 10 read `run/`, copied from §6.7's list of sandbox directories. Unanchored, that
pattern matches **any** directory named `run` at any depth — including
`src/main/kotlin/com/activemind/intellij/pascal/run/` and its test package. Nine source files, among them
the whole run configuration (`PascalRunConfigurationType`, which `plugin.xml` registers), were ignored and
have never been committed: `git ls-tree -r HEAD | grep pascal/run/` returns nothing.

A clone of this repository therefore does not compile, and no CI run has ever exercised build-and-run.
That is the same hazard §6.7 warns about for `lib/` and `units/`, and the reason the note at the bottom of
`.gitignore` exists — `run/` slipped through the identical hole. The sandbox patterns are now anchored to
the repository root (`/run/`, `/sandbox/`, `/out/`); `git ls-files --others --ignored` under `src/` is
empty.

## The configured build was not the build that ran (1.4.2)

Found while reading the file above, then fixed in the same release. `PascalCommandLineState` built its
`PascalBuildRequest` by hand with the mode and the working directory only, so
`PascalBuildRequest.fromSettings` — which exists precisely to carry unit, include and library paths,
output directories, defines, target and extra arguments — was called from nothing but its own test. The
user's own command line is the evidence: `fpc -Mobjfpc …/pascal001.lpr`, no `-Fu`, no `-FE`.

The first description of this defect was wrong in a way worth recording: those fields are **not** typed
into the settings dialog, which exposes only the compiler path and the mode. They are written by
`PascalProjectScaffold` — the new project wizard, which sets the source directory as a unit path and both
output directories — and by `LazarusImport`, which writes the search paths, the defines and the target
read from an `.lpi`. So the two features that configure a build for the user were the two whose
configuration was discarded: a project the plugin created ignored its own layout, and an import that
§16.9 requires to influence the build influenced nothing but resolution.

Relative output directories are now resolved against the working directory when the request is built. fpc
resolves them against the working directory it is given, while `expectedExecutable` was resolving them
against the JVM's current directory — so honouring `-FE` without this would have turned a successful
build into "Compilation failed" with nothing in the output to explain it.

Tested end to end rather than at the seam: the stub compiler records its own argv and honours `-FE`, so
the assertions are about what the process was really given, not about what the request object holds.
Verified by mutation — restoring the hand-built request fails exactly the two new tests and no others.

Gates after both fixes: 515 tests green; `fpcIntegrationTest` against the installed fpc 3.2.3 green (6
differential tests); `verifyPluginProjectConfiguration`, `verifyPluginStructure`, `verifyPlugin`
(`Compatible`) and `buildPlugin`.

**Still open, deliberately:** `PascalBuildRequest.environment` and `inheritParentEnvironment` are honoured
by the command line builder but nothing writes them — the run settings editor offers main source, program
arguments, working directory and "build before run" only, so §15.2's environment fields do not exist yet.
And `PascalToolchainState.mainSourcePath` is written by the new project wizard and read by nothing; the
run configuration keeps its own. Neither is a defect in the build; both are loose ends in the settings
model, and each deserves its own change rather than being folded into a bug fix.

## The standard library in completion (1.5.0)

Asked for as "completion for the standard library and the units imported by the current file". Half of
that already worked: `PascalScopes.completionCandidates` has included `PascalImportedSymbols` since
Milestone 6, so a project unit named in `uses` was already completed. What did not exist was any way for
the IDE to know the RTL at all — nothing registered an `AdditionalLibraryRootsProvider`, so `SysUtils` was
a unit that, as far as the indices were concerned, did not exist.

**Three decisions, taken with the project owner before any code was written.** Index the real FPC sources
rather than ship a hand-written list of names, per §12.7's preference for toolchain-derived data. Offer
names from units that are not imported yet and write the `uses` clause on acceptance. Index the RTL for
the target plus the `fcl-*` packages, and not the hundred and forty bindings to C libraries that almost
no Pascal program touches.

**A measurement changed the plan.** `fpcsrc/rtl` ships a `sysutils.pp` for twenty platforms; filtering to
`rtl/{inc,objpas,<os>,<family>,<cpu>}` leaves exactly one. And of 560 units with an interface, 481 declare
their routines directly — but `System`, `SysUtils` and `Classes`, the three anyone reaches for first, do
not. `SysUtils` declares four routines and reaches `IntToStr` through `{$i sysutilh.inc}` and then
`{$i sysstrh.inc}`. So §20.5's later phase — composing an include's declarations into the unit that
includes it — became part of the work rather than a follow-up: without it the feature would have shipped
and failed the first thing anyone tried.

Composition is of symbols, never of text, which §20.5 requires: each file keeps its own PSI. A fragment
has no unit header, so which unit exports its declarations is answered by walking include edges backwards
through a new file-based index — two hops for the RTL. Fragments are lexed for their directives rather
than pattern-matched, so a `{$i}` written inside a comment or a string is not mistaken for an edge
(Appendix E).

**One deliberate loosening.** A top-level declaration in a fragment now counts as interface-visible.
It cannot sit in an interface section, because a `.inc` has no sections; requiring one made the whole
public interface of the standard library private. A fragment included only from an implementation section
is now treated as public in return, so a name may be offered that the compiler would reject. Stub and
index versions were bumped accordingly.

**Performance work the feature forced.** `importedDeclarations` cached its enumeration on the *importing*
file, keyed on the project-wide modification count — so every keystroke re-walked the interface of every
used unit. Harmless for a project unit, ruinous for `uses SysUtils, Classes` with includes composed
underneath. Each used unit is now cached on itself and walked once.

**Two defects the tests found, both real.** Index keys are normalised to lower case, so matching a prefix
case-sensitively meant `Shorte` never matched `shorten` and the whole stage silently produced nothing —
Pascal is case-insensitive and so is the matcher now. And changing the source directory in settings did
not reach the platform, so the setting appeared to do nothing until the project was reopened; applying it
now fires an additional-library-roots change.

**Verified against the real RTL.** `PascalRtlIntegrationTest` copies the actual `sysutils.pp` and its
fragments out of the installed FPC sources and asserts that `IntToStr` and `FileExists` reach completion
through two levels of include. Opt-in, silent without `FPC_SOURCE_DIR`, so the suite still runs on a
machine with no FPC source package.

**Not covered by an automated test, and worth saying plainly:** that the synthetic library ends up in the
project's search scope in a running IDE. A light test fixture will not put one there — the roots are
computed correctly and the library is built, as `PascalLibraryRootsProviderTest` asserts, but
`GlobalSearchScope.allScope` in the fixture does not contain its files, so the last link of the chain is
proved only by the parts on either side of it. It needs the sandbox check in Appendix C.3.

**A third defect, caught by the Plugin Verifier rather than by a test.**
`AdditionalLibraryRootsListener.fireAdditionalLibraryChanged` is the call that says precisely "these
library roots changed" and is the obvious way to refresh them — and it is marked `@ApiStatus.Experimental`,
which §0.6 forbids. The verifier reported `Compatible. 2 usages of experimental API`, which is a pass and
would have been easy to read as one. Replaced with a roots change through `ProjectRootManagerEx`; the
verifier now reports `Compatible` with nothing after it.

Gates: 550 tests green (548 plus the two opt-in RTL tests when `FPC_SOURCE_DIR` is set);
`fpcIntegrationTest` against fpc 3.2.3 green; `verifyPlugin`
`com.activemind.pascal:1.5.0 against IU-262.8665.337: Compatible`.

## Signatures, indentation and contextual keywords (1.6.0)

Three reports from using 1.5.0, and each turned out to be a different kind of defect.

**The popup said "routine".** Completion showed the kind of a declaration where it could have shown its
signature, which answers a question nobody asks in place of the one everyone does. Parameters, passing
modes and default values now appear as tail text and a function's result type as the type text, for
declarations in scope, for members reached through a dot, and for names offered for import. The renderer
was extracted from `PascalParameterInfoHandler` rather than written twice: the two answer the same
question at different moments, and two copies would have drifted over something as visible as whether
`const` is shown.

**The formatter indented almost nothing.** Shown a real program — the reporter's own `.lpr` — Reformat
Code left the `uses` list against the left margin and the body of a `try` level with the `try`. The
cause was plain once looked at: `getIndent` knew about compound blocks and declaration sections and
nothing else, so any statement not inside `begin`/`end` kept whatever indentation it arrived with. The
construct list is now explicit on both sides — which parents indent their children, and which keywords
stay at the level of the construct they frame. `finally`, `except`, `until` and `else` are in the second
list for a reason: each is a child of the statement whose body indents, so without them a reformat would
push them in alongside the statements they close.

`CASE_ITEM` is deliberately not an indenting parent: a branch's statement almost always shares the line
with its label, and indenting the item's children put the label itself two levels in.

**A formatter test found a parser bug.** `try … except WriteLn('x'); end` — an except part with no `on`
handler, which is the commonest form there is — did not parse. The handler alternative took
`exceptHandler*`, so it matched by consuming `except` and nothing else, leaving the statements after it
stranded outside the try; everything below was then mis-parsed, which is why the indentation looked
wrong. Now `exceptHandler+`, with the plain statement list as a sibling alternative. Pinned by three
parser tests, and verified by mutation. The corpus is unchanged at 7 595 files, 42.62% clean, 19 011
error elements, 0 exceptions — the RTL writes `except on E: … do`, which always parsed.

**Visibility markers could not be keywords.** `private` and `public` are contextual: Free Pascal accepts
them as ordinary identifiers, so the lexer is right to emit them as such and the syntax highlighter,
which sees tokens and no structure, is right not to colour them. An annotator can decide, because it
sees the tree — a word is coloured only where the parser concluded it opens a visibility section, so a
field genuinely named `Public` stays a name. That negative case is a test, not a hope.

Gates: 569 tests green; corpus unchanged; `verifyPlugin` `Compatible`.

## One line of a real unit (1.7.0)

Three complaints — the formatter still does nothing, the Structure panel puts methods beside their class,
parameter info never appears — and the first two had a single cause, found by parsing the reporter's own
file rather than reasoning about it.

`unit001.pas` contained, at line 53, `default;`: the marker that makes an indexed property the class's
default. It was not in the grammar, and `classBody ::= memberDecl* END` cannot survive a member it cannot
read — the loop stops, `END` fails, and the body, being optional, is dropped whole. So the class lost its
entire contents, its methods reappeared at the level of the `interface` section, the type declarations
after it broke, and both the Structure panel and the formatter faithfully displayed the wreckage. Five
error elements, one root.

Two changes: `default;` is parsed as what it is, and a stray `;` between members is tolerated. The second
is not permission — Pascal has no empty members — but §9.8's requirement that a broken declaration cost
the declaration and not everything around it. Corpus improved on both counts: 43.46% of files now parse
with no errors at all, up from 42.62%, and error elements fell from 19 011 to 18 959.

**The Structure panel needed two more fixes of its own**, which the parse bug had been hiding. The
builder never descended through `memberDecl`, the wrapper the grammar puts around every class member, nor
through the `typeRef` that holds a class inside its type declaration — so even a perfectly parsed class
would have shown as an empty node. And a type was labelled from its first child, which for
`generic TArchivio<T> = …` is the word `generic`, which is where the panel's mysterious "generic" entry
came from. Class and record bodies are now transparent as well: the reader wants `TArchivio` to open onto
its methods, not onto a node called "class" that opens onto them.

**The formatter** gained the conventions the reporter's file made obvious: visibility markers level with
`class` and `end`, continuation lines set in for split declarations, closing brackets back at the level of
the line that opened them, and no space between a name and its generic brackets — `TList < Integer >` does
not compile.

**Parameter info could always answer; nothing asked it.** It appears by itself only when a language
schedules it, so a `TypedHandlerDelegate` now does, on `(`. While testing that, a real gap surfaced: a
qualified call was not recognised at all, because the candidate collector looks names up in scope and a
method is not in scope at its call site. `Archivio.Add(` now resolves through the receiver — most of the
calls in object-oriented Pascal.

Gates: 581 tests green; corpus 7 595 files, 43.46% clean, 18 959 error elements, 0 exceptions.

## The Structure panel, in detail (1.8.0)

Asked for after 1.7.0 made the panel show the right *shape*: say what kind of type it is, show a field's
type, distinguish a procedure from a function from a constructor, show `override`, and group by
visibility.

Grouping was the only decision worth putting to the project owner, because it changes the tree's shape
rather than its labels: sections as nodes, or visibility as a badge on each member as IntelliJ does for
Java. Sections as nodes was chosen — the division is one the author made, and the panel exists to show
the shape of the code.

One rule follows from that and is worth recording: **a type with no visibility sections gets no groups
invented for it.** Members written before any section take the compiler's default visibility, which
depends on the mode and on `{$M+}`; labelling them `public` would be asserting something the source does
not say. They are listed directly under the type instead.

`strict private` is two markers to the parser and one section to a reader, so the two are merged into one
heading. The kind of a type is read from the tree rather than the PSI class, since `classKind` is a single
rule covering `class`, `object` and `interface` — a `PascalClassType` is as likely to be an interface.
Directives are filtered to the ones that change what a method *is*; a calling convention would only bury
the name.

Gates: 586 tests green; `verifyPlugin` `Compatible`.

## Sorting and icons in the Structure panel (1.9.0)

Asked for as two additions; one turned out to be a defect. The alphabetical sorter had been offered
since Milestone 3 and did sort — by the whole label. Every label in this tree begins with its keyword,
so `procedure Add` filed under *p* and an alphabetical tree put every routine in the file under the same
letter. The platform falls back to the label when an element supplies no sort key; supplying one
(`SortableTreeElement.getAlphaSortKey`, the declaration's name) is the fix.

Sorting `interface` and `implementation` separately needed no work at all: they are separate parent
nodes, and the platform sorts within a parent, so no comparison ever crosses between them. The test says
so explicitly rather than leaving it to be inferred.

**The first version of that test passed against the bug**, which is worth recording because it is the
second time in this project a green test proved nothing. The fixture was `procedure Zulu`,
`function Alpha`, `procedure Mike`: sorted by label that is *function Alpha, procedure Mike, procedure
Zulu* — the same order as by name, by coincidence. Replaced with `procedure Alpha` and `function Zulu`,
where the two orders disagree, and verified by mutation in both directions.

Icons come from `AllIcons.Nodes` rather than a set of our own: a reader who knows any JetBrains IDE
already knows them, they follow the user's theme, and an original set would make the panel look like a
different product. A routine inside a type gets the method icon and one at unit level the function icon
— the distinction Java's tree draws, and the useful one, since it separates what belongs to a type from
what the unit exports.

Gates: 590 tests green; `verifyPlugin` `Compatible`.

## Optimize Imports, live templates, and settings that were lying (1.10.0)

The three items `ROADMAP.md` lists as cheap and immediately visible, taken in order.

**Optimize Imports** decides by *name*, not by resolution, and the reasoning is the whole design.
Resolution fails for reasons unrelated to the import — an unindexed dependency, a construct the parser
does not cover — and each of those failures would become a suggestion to delete an import the compiler
needs. Matching names over-approximates use, which errs the only safe way. Three false-positive classes
are excluded outright rather than argued about: a file containing `{$I}` is not judged at all, since the
justifying name may be in the fragment; a unit exporting an operator is never reported, because `A + B`
names nothing; and a unit whose source cannot be read is left alone. What remains — a unit imported for
its `initialization` side effects — is not solvable this way, hence a weak warning and an offered fix.
The inspection and the optimizer share one decision function: two answers to "is this import used?"
would eventually disagree, and the one that deletes code is the wrong one to get wrong.

Nothing is reordered. Alphabetising a `uses` clause is unsafe in Pascal: initialization sections run in
dependency order and a later import can shadow an earlier one.

**Live templates** are data, and data with a typo in its context id is silently inert — the abbreviation
simply never expands and nothing reports why — so the set is asserted by test. The first version of the
context test was wrong in an instructive way: it constructed `PascalTemplateContextType()` directly and
asserted on it, but the context id comes from the extension point, so the object under test was not the
one the IDE consults. Rewritten as behaviour: the abbreviation expands in code and stays a word inside a
comment or a string.

**The Code Style page was lying.** It has offered spacing switches since Milestone 3, and the formatter
ignored every one of them: the spacing was fixed in the builder. A setting that is shown and inert is
worse than one not offered, because it costs the whole page its credibility. All of them are now honoured
except around generic brackets, where a space would stop the code compiling — those stay fixed and the
test says so. Wiring them surfaced a second thing: `SPACE_BEFORE_COLON` defaults to true, because the
platform's default is Java's, where `?:` wants space on both sides. Pascal writes `Name: Integer`, so the
language now sets its own default.

Gates: 608 tests green; `verifyPlugin` `Compatible`.

## A stale stub index, reported as broken member completion (1.10.1)

Reported as "member completion for classes and records only works inside the unit that declares them",
with a reproduction. The reproduction did not reproduce: a fixture shaped like it passed, and so did a
test built from the reporter's own `unit003.pas`, `unit001.pas`, `unit002.pas` and `pascal001.lpr` —
`[Id, OptionValue, RecordName]`, exactly what was said to be missing. So the difference was
environmental, and the machine had the evidence:

```
java.lang.AssertionError: Stub count (77) doesn't match stubbed node length (248)
com.intellij.psi.stubs.UpToDateStubIndexMismatch: PSI and index do not match
  file:///usr/share/fpcsrc/packages/fcl-passrc/src/pparser.pp
  Plugin to blame: Object Pascal version: 1.10.0
```

**The stub version had not moved with the grammar.** A stub tree records which AST nodes carried stubs.
1.6.0 and 1.7.0 changed `exceptPart`, `propertyDecl` and `classBody`, so the same text now parses into a
different shape while `stubVersion` stayed at 6 — the persisted trees were accepted as current and then
failed to line up. Because the failure surfaces inside a completion contributor, the platform aborts the
whole completion session: an empty popup, no message, and a symptom that points at whatever the user
happened to be completing rather than at the index.

Two fixes, and a guard so it cannot recur:

- `stubVersion` is 7, which discards the stale index on first start.
- **`PascalStubVersionTest` fingerprints `Pascal.bnf`** and fails when it changes without the version
  moving. Nothing in the build could have noticed before: the grammar and the stub version have no
  compile-time relationship, and this test is that relationship. `Pascal.bnf` is declared an input of the
  `test` task, because otherwise a grammar-only change reports UP-TO-DATE and the guard never runs —
  verified by mutating the grammar and watching the test fail, then pass again.
- The same stack showed `PascalUnitProvider.declaringUnitName` loading a library file's whole AST to
  read its unit name, once per completion candidate. It now answers from a keyed stub lookup, which both
  removes a quarter-megabyte parse from the typing path and stops forcing the AST that surfaced the
  mismatch. The declared spelling is preserved because the name still comes from the stub, not from the
  file name — asserted by the existing test that expects `TextKit` from `textkit.pas`.

**Not pinned down, and said plainly:** exactly which query in the member-completion path first touched an
affected file. The mechanism is general — any completion that reaches a library file with a stale stub
dies the same way — and both fixes address it at the source, so the precise entry point was not worth
more session time than the fix.

Gates: 613 tests green; `verifyPlugin` `Compatible`.

## The wizard never created a module (1.10.2)

Reported again after 1.10.1 did not fix it, with an instruction to look at the project itself. That was
the right instruction: the answer was in `pascal001/.idea`, not in the completion code.

Everything else was eliminated first, and the eliminations are worth recording because each was a
plausible cause: a fixture shaped like the report passed; a test built from the reporter's four real
files passed; the same test with the real `SysUtils` and its fragments in the graph passed; five caret
positions through the real program all passed; the installed build was current (12:07, minutes before
the report); the log held no exception after that install; and the user's completion settings were at
their defaults.

`pascal001/.idea` contains `misc.xml`, `pascal.xml` and `workspace.xml`. **There is no `modules.xml` and
no `.iml`.** The project has no module, therefore no content root, therefore nothing in it is indexed.
`PascalNewProjectWizard.setupProject` laid out the sources, wrote the toolchain settings, created a run
configuration and refreshed the VFS — and never created a module.

That produces the hardest failure shape to read from the outside. Single-file features keep working,
because they need only the PSI of the file in the editor: highlighting, formatting, and completion
inside the unit that declares a type. Everything index-backed goes quiet: cross-unit resolution, Find
Usages, Go to Symbol, and member completion from any other file. It also explains why the standard
library worked throughout — a synthetic library is attached to the project, not to a module.

The wizard now creates a module rooted at the project directory with the source directory marked as a
source root, using the platform's generic module type (a Java module would demand a JDK and a compiler
output layout that mean nothing here). It is idempotent: a project that already has modules is left
alone, because the user may have arranged them deliberately.

**Not fixed by this, and said plainly:** an existing project created by an earlier wizard still has no
module, and no plugin update can retroactively give it one without editing project files behind the
user's back while the IDE holds them open. The repair is *File | Project Structure | Modules | +*.

A dot scheduling the member popup was investigated as a candidate cause and **is not one**: an
end-to-end auto-popup test passes with and without the call, because the platform already opens the
popup after a dot. The only overload that expresses it is deprecated, so it was removed rather than kept
— a line that changes nothing is not worth `Compatible. 1 usage of deprecated API` on the verdict.
*(Corrected in 1.34.0: the platform core does not open it — `CompletionAutoPopupHandler` fires on identifier
characters only; the test passed through another handler. The plugin now schedules it itself, with the
non-deprecated `scheduleAutoPopup(Editor, CompletionType, Condition)`. See the 1.34.0 section.)*

Gates: 615 tests green; `verifyPlugin` `Compatible`.

## The module was written to disk without existing (1.10.3)

1.10.2 was wrong in a way its own tests could not see. Reported as "the module is not created and neither
is modules.xml"; the filesystem said otherwise — `pascal001.iml` and `.idea/modules.xml` were both there,
a minute old — and the log said why:

```
SEVERE - Cannot find module entity for ModuleId(name=pascal001).
         Bridge: 'Module: 'pascal001''. Store: …workspace.storage…
  at ModifiableRootModelBridgeImpl.<init>
  at ModuleRootComponentBridge.getModifiableModelForMultiCommit
```

`ModuleManager.newModule` during `setupProject` writes the files and hands back a module *bridge*, but
the project is still being assembled and the workspace model holds no entity behind it. Describing the
module's roots then throws, so the module never comes alive: the configuration exists on disk and the
IDE has no module. From the outside that is indistinguishable from nothing having happened — which is
precisely how it was reported.

The fix is the shape this file already used for a related problem: the wizard **records** the request and
a `ProjectActivity` performs it once the project is open, exactly as it already defers opening the
generated file, and for the same underlying reason — `setupProject` runs before the project exists in
the sense that matters. Creating the module and configuring its roots are also now two transactions
rather than one nested inside a write action of ours: `updateModel` takes its own, and the entity must be
committed before its roots can be described.

**Recorded because it will happen again:** the wizard's `setupProject` is not a project. Anything that
needs the project model — modules, roots, indices — belongs in a `ProjectActivity`; only the filesystem
and plain settings can be touched from the wizard itself.

Gates: 616 tests green; `verifyPlugin` `Compatible`.

## What these sessions taught, in one place

Four reports over two days, each of which named the wrong subsystem, and the corrections are worth
stating as rules rather than as history. They are recorded as binding items 9–11 of `CLAUDE.md` §0-bis
and, abstracted away from Pascal, in the `intellij-plugin-development` skill.

**The stub version is coupled to the grammar, not only to the serialized format.** A stub tree records
which AST nodes carried stubs; changing a parser rule invalidates every persisted tree. Nothing in the
build could notice, because the two files have no compile-time relationship — so a test now makes one,
and the grammar is an input of the test task, or the guard reports UP-TO-DATE and never runs.

**The wizard's `setupProject` is not a project.** Anything needing the project model belongs in a
`ProjectActivity`. From the wizard, only the filesystem and plain settings.

**A project without a module indexes nothing**, and the resulting failure shape — single-file features
working, everything index-backed silently empty — reads as a broken feature and never as a broken
project. It is now the first thing to check for any "X does nothing across files" report.

**The evidence for an unreproducible report is on the user's machine, and it is all readable.** The
installed build, a rival plugin claiming the same extensions, whether the file on disk actually changed,
whether the project has a module, and above all `idea.log` — which twice named the cause outright
(`Plugin to blame:` above a stub mismatch, `Cannot find module entity` above a module written to disk
without existing) while the report's words pointed elsewhere.

**When mutation shows a change makes no difference, delete the change.** A dot-triggered member popup was
added on the strength of a plausible theory, shown by mutation to alter nothing, and kept briefly
"because it is the right API" — until the verifier reported `Compatible. 1 usage of deprecated API`. A
line that demonstrably changes nothing is not neutral; it is a claim that cannot be supported.

## Marketplace readiness (1.11.0)

The mechanical half of publishing, done; the half that needs decisions, listed rather than guessed.

Renamed to **Active Mind Object Pascal**, decided by the project owner: "Object Pascal" is generic enough
to be confused with the other Pascal plugins already on the Marketplace, and JetBrains can refuse a name
on that ground. The plugin ID is untouched — it is the permanent identity and was already correct.

Added: `META-INF/pluginIcon.svg` and its dark variant (the icons under `icons/` are the *file type's*
and were never the listing's); a real description, which **is** the listing page and therefore states
what the plugin does not do as plainly as what it does; vendor email and URL, which the Marketplace uses
to reach the author; and release notes generated from `CHANGELOG.md` by a small transform in the build,
rather than maintained a second time in the descriptor where the two would eventually disagree.

`signPlugin` and `publishPlugin` are configured and read their credentials from the environment, so an
ordinary build neither signs nor publishes and neither task needs to be conditionally registered.

**Still outstanding, and all of it needs a person, not a commit:** screenshots, category and tags, and
the first upload — which creates the listing and fixes the ID forever. Plus one decision this file has
carried for a while and should not carry further: `until-build` is unset, so the plugin claims
compatibility with every future IDE while the verifier checks exactly one build. Either bound it or widen
the matrix; leaving both as they are is the one combination that is untrue.

Gates: 616 tests green; `verifyPluginStructure` and `verifyPlugin` `Compatible`; both icons confirmed
present in the built jar under `META-INF/`.

## Next steps

### Reported after 1.9.0

**1. Alphabetical sorting reordered the sections — fixed in 1.9.1.** With *Sort by name* on,
`implementation` appeared above `interface`: the sorter is applied to every parent, the file included,
and "implementation" precedes "interface" alphabetically. The sections are not two names to be ordered;
they are one order, fixed by the language. They are now keyed on their start offset — zero-padded, since
the comparison is on strings — which leaves them where the file puts them while everything inside each
of them still sorts. Verified by mutation: removing the branch fails
`testSortingNeverReordersTheSections` and nothing else.

**2. "The implementation section is still unformatted and Reformat Code does not work" — not
reproducible on 1.9.0.** Investigated before changing anything, and the investigation is the answer:

- **A second Pascal plugin is installed**: *Pascal Flow* 5.0.0 (`dev.meanmail.pascal`), which registers
  the same extensions — `.pas`, `.pp`, `.lpr`, `.dpr`, `.dpk`, `.inc` — and supplies its own formatter.
  Two plugins claiming one extension is a real way for a formatter to appear dead. **It is not the cause
  here**: `disabled_plugins.txt` has held `dev.meanmail.pascal` since 26 July 22:17, before any of the
  formatting reports. Worth knowing it is there, and worth checking first in any similar report.
- The plugin installed under `~/.local/share/JetBrains/IntelliJIdea2026.2/object-pascal-intellij` is
  **1.9.0, installed 28 July 02:51** — minutes *after* the report was written, and the fix for this went
  in with 1.7.0.
- `unit001.pas` on disk is **byte-identical to the version examined yesterday** (mtime 28 July 01:42),
  its `uses` clause still flush left. It has never been successfully reformatted and saved.
- Running the current code over that exact file: **0 error elements, the implementation section is
  present in the PSI, `reformat` changes the text**, and the result is correctly indented.

So the state that produced the report was a build older than 1.7.0, where `default;` made the parser
abandon the class body and recovery swallowed everything after it, `implementation` included — the
section did not exist, so nothing in it could be indented. Nothing further to fix without a fresh
observation on 1.9.1.

### Standing work

Superseded: the bullet that stood here asked for the remaining stages of milestone 4. Declaration and
member stubs and their indices shipped, and milestone 4 is closed (see "Milestone 4 — closed" above).

What actually remains, in order of how much it blocks:

- **`until-build` versus the verifier matrix.** The plugin claims compatibility with every future IDE
  while exactly one build is checked. Bound the one or widen the other; the present combination is the
  only untrue one.
- **The Marketplace steps that need a person**: screenshots, category and tags, and the first upload —
  which creates the listing and fixes the ID forever.
- **Corpus**: 56.5 % of FPC's own sources still produce at least one error element. The error density
  is low (6.2 per 1000 lines), so this is a tail of many small gaps, not a few large ones.
- **The debugger** (milestone 12) is not started. Scope, risks and a realistic first target —
  Linux x86_64 with GDB over DWARF from `fpc -g` — are in `ROADMAP.md`.

---

# Appendice — le definizioni di "fatto", e come sono state soddisfatte

Da `CLAUDE.md` §29.2–§29.5. Erano i cancelli dei tre MVP e della 1.0, **tutti attraversati**: la 1.0
è uscita il 2026-07-27 e il log sopra ne riporta il percorso. Restano qui come riferimento su cosa
fosse stato richiesto, non come lavoro da fare. Il cancello che vale ancora a ogni cambiamento —
§29.1, la Definition of Done per ogni PR — è in `CLAUDE.md`.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`.

---

# 29. Definition of Done — i cancelli di MVP e 1.0 (storici)

## 29.2 MVP editor

Completato quando:

- file type;
- lexer;
- parser;
- PSI;
- highlighting;
- folding;
- Structure View;
- formatter minimo;
- zero crash sul corpus MVP;
- ZIP installabile.

## 29.3 MVP semantic

Completato quando:

- named PSI;
- stubs/indices;
- unit/local/member resolution base;
- navigation;
- completion base;
- find usages;
- rename;
- test multi-file.

## 29.4 MVP toolchain

Completato quando:

- FPC config;
- build;
- diagnostics cliccabili;
- run;
- cancellation;
- path con spazi;
- program + unit;
- installazione locale documentata.

## 29.5 Versione 1.0 proposta

Non prima di:

- supporto stabile `objfpc` e `delphi` per progetti CLI comuni;
- parser robusto su corpus reale;
- navigation/completion/rename affidabili;
- FPC build/run;
- import Lazarus read-only;
- inspections ad alta confidenza;
- performance accettabile;
- Plugin Verifier pulito;
- beta pubblica con issue critiche chiuse.

Il debugger non è necessariamente requisito della 1.0.

---

## The development IDE moved to 2026.2.4, and the matrix had not (2026-10-31)

The development machine is on **IntelliJ IDEA 2026.2.4, build 262.11879.100**. The project pins
`platformVersion=2026.2.0.1`, build `262.8665.337`, and the Plugin Verifier matrix held that one
build.

Nothing was broken, and that is the point worth recording. `since-build 262` with no `until-build`
means the plugin loads anywhere in the branch, and it did: a 1.10.3 build was found installed and
running in 2026.2.4. What was missing was not compatibility but **evidence of it** — the plugin
declared every future IDE while one build had ever been checked, the combination `ROADMAP.md` had
been calling the only untrue one.

Widened the matrix rather than bounding the declaration: a new `platformVerifyVersion` property adds
a second entry to `pluginVerification.ides`, so the compile target stays on the **older** build while
verification covers both ends. Compiling against the newer SDK would have been the easier-looking
move and the wrong one — it can pull in references absent from earlier 262 patches that
`since-build 262` keeps promising.

Result: `com.activemind.pascal:1.11.0 against IU-262.8665.337: Compatible` and
`against IU-262.11879.100: Compatible`.

**A second finding, from looking rather than from asking.** The plugin installed in the development
IDE was **1.10.3**, dated 28 July 21:44 — two releases behind the repository. Any observation of
plugin behaviour made in that IDE was an observation of older code. This repeats the shape of the
1.9.0 formatter report, which dissolved once the installed build turned out to predate the fix. The
check costs one `ls` of the plugin directory and belongs before any investigation that starts from
what the IDE appeared to do.

---

## Generate getters, setters and properties (1.12.0, 2026-10-31)

Asked for as a Structure View feature; designed against two real files, which decided most of it.

**The example files were the specification, and they were also the argument.** In the version of
`UFattura.pas` first examined, **all ten getters had empty bodies** and six of ten setters as well:
sixteen accessors out of twenty did nothing. That did not stay local — `LoadFromStream` assigned
through the properties, so the unit read a stream and discarded it. `UAnagrafica.pas` had seven empty
setters and a `SetEmail` containing `Email := Email;`, which assigns the parameter to itself and never
touches the field. Hand-writing accessors is not merely tedious; in this codebase it had a measured
defect rate.

The naming rule was read off those files rather than invented: `FImporto` → `GetImporto`,
`SetImporto(Importo: Currency)`, `property Importo`, with the parameter named after the property and
not Delphi's `Value`. One field contradicted the rule (`FTipo` with accessors `GetTipoFattura`); the
author renamed it to `FTipoFattura` while the feature was being discussed, which settled the question
better than an answer would have.

**Three constraints came from the plugin's own history, not from the platform docs.**

1. The generated routines are inserted as **document text, not PSI**. `PascalImplementRoutineFix`
   already records that adding a generated `routineDecl` as a PSI child produced a tree that
   disagreed with a re-parse, and the stub-tree consistency check rejected it. Repeating that
   experiment was not necessary.
2. The three insertions are applied **bottom-up** in one `WriteCommandAction`. Every offset is
   computed against the original text, so inserting into the class first shifts the implementation
   offset by exactly what was inserted — and the bodies land inside the previous routine. A mutation
   check (`sortedByDescending` → `sortedBy`) fails five tests, so the invariant is genuinely covered.
3. **Visibility is not a container.** `visibilitySection` is a bare sibling marker, so "the protected
   section" is not an object to add a child to; it is a run in document order. `PascalClassSections`
   mirrors the walk in `PascalVisibility.of` rather than inventing a second one, including the trap
   that `fromMarkerText("strict")` alone returns null — treating that word as a member would let an
   insertion split `strict private`.

A fourth came from the platform, verified in the bytecode of `StructureViewComponent.uiDataSnapshot`
rather than assumed: the multi-selection arrives as `PlatformCoreDataKeys.PSI_ELEMENT_ARRAY`, already
unwrapped to the PSI the plugin's own `getValue()` returns, and `CommonDataKeys.PSI_FILE` is **not**
provided by the Structure View — the file has to come from the elements. Selecting a visibility
heading yields a `PascalVisibilitySection`, so filtering the array is mandatory.

**Where the testing had to bend.** Structure View selection is not reachable from a light test: the
existing structure-view tests build the model with a null editor and never instantiate a component, so
there is no tree and no selection. The logic therefore lives in a planner that works on PSI
(`PascalGenerateAccessors`) with the action as a thin applier — the shape `PascalIntroduceVariable`
already uses, here out of necessity rather than taste. Two attempts at the undo test were wrong before
the third was right: `performEditorAction("$Undo")` does nothing in the fixture, `TextEditorProvider`
is in an `impl` package that §4.5 forbids even in tests, and comparing `file.text` after an undo
reports a stale PSI as a failed undo — the document is the ground truth. A further assertion that the
undo stack was then empty was simply false: the fixture's own file creation sits on it.

**The acceptance criterion was FPC, not the unit tests.** The generator was run over a stripped copy
of the real `UFattura.pas` (ten fields, no accessors) and the result compiled: **506 lines, zero
errors, zero warnings**, with twenty generated routines and **zero empty bodies** — the exact inverse
of the file that prompted the feature. A unit test proves the text; only the compiler proves it is
Pascal.

Left out deliberately: records, objects, interfaces, helpers and `class var`; rewriting accessors that
already exist but are wrong (the sixteen broken ones in the original file are still broken — this
feature generates, it does not repair); and cross-file generation for `.inc` fragments.

---

## 1.13.0 — the project's class hierarchy, and the index that was missing

**The gap was not the view, it was the question.** A type's stub has carried `ancestorNames` since
stubs existed, but `PascalTypeDeclStubFactory.extraKeys` emitted only the helper target, so the
relation was written to disk and unaskable: "which types derive from this one?" had no answer short of
enumerating every type in the project and reading each one's ancestors — the project-wide scan §0.1
forbids. `ROADMAP.md` had recorded the same gap from the other side for three releases ("there is no
interface→implementors index"). `PascalAncestorIndex` is three lines in `extraKeys` and it closes both.

`stubVersion` went 7 → 8 although **the grammar did not change**. An index whose contents change while
its version does not is an index that answers from stale data for every file the user never edits.
`PascalStubVersionTest` stayed green by design: it pins the SHA-256 of `Pascal.bnf` against the version
*the grammar* was last changed at, not against this number — only the comment needed updating.

**The key normalisation has one load-bearing ordering.** A heritage mention is
`SPECIALIZE? qualifiedName typeArguments?`, so the written text may be `TObject`,
`Classes.TStream` or `specialize TList<Integer>`. Type arguments must come off **before** the dotted
qualifier: `TList<SysUtils.TFoo>` reduced the other way round is filed under `tfoo>` — the argument
instead of the generic, with a bracket in the key. The first version of this had the reduction
duplicated, once in `toPascalAncestorKey` (which lowercases, for the index) and once inline in the
graph (for the label), and the second copy forgot `specialize`: a node drawn as `specialize TList`
while filed under `tlist`. The fix was to have one function, `toPascalAncestorName`, with the key
being that name normalised.

### Three platform facts, each paid for with a red test

**`getElements` inside `processAllKeys` throws.** `Nesting processElements call under other stub index
operation can lead to a deadlock` — the enumerator is still iterating under its own read lock when the
nested query asks for one. Eighteen of twenty graph tests failed on it at once. The streaming form is
right for Go to Symbol, where the platform drives both phases; here both phases are ours, so the keys
are materialised with `getAllKeys` first — which is what `PascalLibraryCompletion` had been doing all
along, for this reason.

**`HierarchyNodeDescriptor.update()` does not render anything.** It recomputes the background colour
and delegates to `SmartElementDescriptor`; it never touches `myHighlightedText`, which is the only
field `HierarchyNodeRenderer` reads. Inheriting it gives a tree of empty rows. The descriptor fills it
with `CompositeAppearance.textComment(name, unit)`, which is what the platform's own hierarchies use.

**A cross-unit parent without a `uses` clause cannot be classified, and that is correct.** Two tests
failed claiming `EXTENDS` and getting `UNCLASSIFIED`; the fixture was wrong, not the code — FPC would
reject the same file. The fixture grew a `uses` parameter, and the behaviour was pinned by two new
tests instead of being worked around. The tempting "fix" — matching the ancestor by name anywhere in
the project — would draw an inheritance arrow the compiler does not agree with.

### What the hierarchy costs, measured rather than asserted

`PascalClassGraphStubTest` uses the instrument `PascalScalabilityTest` established: `getStub()` is
non-null only while a file's AST has not been loaded, so it is exact where a timing comparison at these
sizes is not. On a 121-unit corpus, enumerating the project's types, finding a type's subtypes,
computing an FQN and resolving one all parse **nothing**.

Two claims in the first draft were false and the tests caught both:

- `fqnOf` went through `refOf`, which computes the type's *kind*, and the kind is only in the AST — so
  saving a diagram of a hundred nodes parsed a hundred files. `fqnOf` now reads name and unit directly.
- the KDoc claimed classification was bounded by the number of *distinct ancestors*. It is not:
  `supertypesOf` reads the subject's own heritage clause, so it parses the subject too. The honest bound
  is pay-per-node — three classes classified parse four files, not a hundred and twenty-one — and that
  is what the test now asserts.

**A type's kind is not in its stub**, because `classType` is not a stubbed node, so telling
`class(TBase, IStore)` apart requires resolving both ends. Guessing from the `I` prefix was rejected:
it is a convention, not a rule, and `PascalHeritageResolver` already refuses to classify what it cannot
prove. If the kind is ever added to the stub payload,
`PascalClassGraphStubTest.testClassifyingHeritageIsPayPerNodeAndParsesNothingElse` is the first test to
rewrite.

### Why the diagram is an optional module

The user chose the platform's Diagrams plugin over a tree or a hand-drawn canvas, having been shown the
cost. The cost turned out smaller than feared and the API cleaner:

- every class needed — `DiagramProvider`, `DiagramDataModel`, `PsiDiagramNode`, `DiagramEdgeBase`,
  `AbstractDiagramElementManager`, `DiagramVfsResolver`, `DiagramCategory`,
  `AbstractDiagramNodeContentManager`, `AbstractUmlVisibilityManager` and the rest — carries **no**
  class-level `@ApiStatus` annotation, verified with `javap -v` on the class's own
  `RuntimeVisibleAnnotations` rather than on strings anywhere in the file;
- exactly three *members* are off limits and are untouched: `DiagramDataModel.getRemovedElements()` and
  `.getRemovedEdges()` are `@Experimental`, `DiagramNodeBase.getFQN()` is `@Internal`. The public
  `getQualifiedName()` answers the same question;
- the three relationships already exist as constants — `GENERALIZATION`, `INTERFACE_GENERALIZATION`,
  `REALIZATION` — so no arrow is drawn by hand;
- `com.intellij.diagram` depends on `com.intellij.modules.jetbrains`, **not** `modules.ultimate`. Only
  its per-language content modules (`intellij.diagram.java`, `.maven`, `.gradle`, `.vcs`,
  `.properties`) require Ultimate, and none is used.

It still embeds `intellij.platform.commercial.verifier`, so it remains licence-gated. Hence
`<depends optional="true" config-file="pascal-diagram.xml">`: where Diagrams is absent or unlicensed the
plugin loads and behaves exactly as before and only the canvas is missing. A plain `<depends>` would
have made the whole plugin fail to load there. The extension point also *cannot* be declared in the
main descriptor — an unknown extension point is a fatal descriptor error, not a skipped line.

`Ctrl+H` exists for the same reason, and that was my addition rather than the user's request:
`com.intellij.ide.hierarchy` is platform-lang, needs no plugin dependency and no licence, so the
question "what derives from what" stays answerable where the diagram is not available. It shares
`PascalClassGraph` with the diagram, so it cost one file and its tests.

### What is not covered, said plainly

`PascalUmlProvider.createDataModel`, `PascalDiagramDataModel`'s node and edge construction, and the
rendering itself have **no automated test**: they need a `DiagramBuilder` and a `Graph2D`, and a light
test can build neither. That is precisely why every decision lives in `PascalClassGraph` and the
`diagram/` classes are adapters — but the gap is real and the sandbox is the only place it closes.
`PascalDiagramTest` covers what can be decided without a canvas: node acceptance, node contents,
categories, visibility levels, relation-to-arrow mapping, and FQN round-tripping.

Gates at release: **724 tests, 0 failures, 6 skipped** (690 before the diagram, 642 before the
feature); `verifyPlugin` **`Compatible`** against both `IU-262.8665.337` and `IU-262.11879.100`, which
is the check that matters most here — two new extension points and an optional module are exactly what
it exists to catch. The ZIP was confirmed to be the new artefact and not the 1.12.0 release before the
result was believed.

Left out deliberately: records, `object` types, helpers and specialized generics as first-class nodes;
inherited members repeated on subclass nodes; the RTL as expandable nodes (`projectScope` excludes it,
which is the scope that was asked for, so `TObject` is a named leaf); and anything that writes code —
that is 1.14.0.

**Known limitation inherited, not introduced:** `{$IFDEF}` branches are both indexed
(`ROADMAP.md`), so a class that exists only under `{$IFDEF WINDOWS}` appears in the hierarchy on Linux.
The hierarchy does not cause this; it makes it visible for the first time.

---

## 1.13.1 — il diagramma si apriva, il tooltip lo faceva cadere

Segnalazione dall'uso reale, con lo stack trace completo: il diagramma si apriva correttamente e
mostrava le classi, ma passare il mouse su un membro dentro un nodo produceva

```
java.lang.ClassCastException: class PascalRoutineDeclImpl cannot be cast to class PascalTypeDecl
    at PascalDiagramElementManager.getNodeTooltip(PascalDiagramElementManager.kt:32)
    at DiagramNodeQuickDocHintManager.createQuickDocHintFor(DiagramNodeQuickDocHintManager.java:73)
```

**La causa è una scelta sbagliata del parametro di tipo, non una riga sbagliata.** Le interfacce dei
Diagrams sono generiche su `T` e cancellano a `Object`; la piattaforma le chiama con **ciò che sta sotto
il mouse**, che dentro un nodo è un campo o un metodo, non il tipo del nodo. Dichiarando
`AbstractDiagramElementManager<PascalTypeDecl>`, Kotlin genera un metodo bridge
`getNodeTooltip(Object)` che fa `checkcast` a `PascalTypeDecl`: la prima volta che compare un tooltip,
salta. Il bytecode di `DiagramNodeQuickDocHintManager` lo dice senza ambiguità —
`invokeinterface DiagramElementManager.getNodeTooltip:(Ljava/lang/Object;)Ljava/lang/String;`.

L'evidenza decisiva era a disposizione e non l'ho cercata prima: il provider della piattaforma è
`JavaUmlProvider extends DiagramProvider<PsiElement>` e `JavaUmlElementManager extends
AbstractDiagramElementManager<PsiElement>`. Non è un espediente, è l'uso previsto. Avevo letto le
firme dell'API e non avevo guardato come la piattaforma stessa la usa.

**La correzione è allargare `T` a `PsiElement` in tutto `diagram/`**, restringendo con `as?` metodo per
metodo. Il modello resta tipato forte su `PascalTypeDecl`: è solo lo strato adattatore ad allargarsi,
perché è lì che la cancellazione dei tipi morde. `getNodeTooltip` su un membro ora restituisce
l'etichetta del membro, che è anche la cosa più utile da mostrare.

**Il difetto non era in un solo metodo.** Lo stesso buco era in `getElementTitle`, `getNodeItems`,
`canCollapse`, `isContainerFor`, `getItemName`, `getItemType`, `getItemIcon`, `addElement` e
`DiagramVfsResolver.getQualifiedName`: era stato trovato soltanto il primo su cui un utente aveva
passato il mouse. Il test di regressione passa quindi un **membro** a ognuno di essi, non solo a quello
segnalato.

Il test, scritto prima della correzione, **non compilava** contro la firma stretta — che è già la prova
del difetto: il tipo di Kotlin nascondeva dietro un bridge una chiamata che la piattaforma fa
regolarmente. Dopo la correzione, reintrodurre il cast incondizionato riproduce esattamente la
`ClassCastException` segnalata (con `PascalFieldDeclImpl` invece di `PascalRoutineDeclImpl` — stesso
buco, membro diverso) e il test lo intercetta.

**Perché 1.13.1 e non una correzione dentro 1.13.0.** La 1.13.0 non era stata né pushata né taggata,
quindi tecnicamente si poteva riscrivere. Ma lo ZIP 1.13.0 era già **installato** nell'IDE
dell'utente: un numero di versione che sta già nella macchina di qualcuno non va riusato con un
contenuto diverso, o la domanda "che versione hai?" smette di avere una risposta.

Niente di questo era visibile ai test automatici della 1.13.0, e il motivo è scritto là: le classi che
richiedono un `DiagramBuilder` non erano coperte. Il bug stava in un metodo *coperto* da test — ma
chiamato solo con nodi, mai con membri. La lezione non è "servono più test del canvas", è **passare a
ogni metodo generico il tipo più largo che la piattaforma può consegnare**, non quello che il nostro
codice gli passerebbe.

---

## 1.14.0 — comprimere le classi nel diagramma, e una dichiarazione di impossibilità ritirata

Segnalazione dall'uso: *«nel diagramma UML le classi vengono mostrate tutte esplose con campi, metodi,
etc… il grafico totalmente espanso è di difficile consultazione e non aiuta»*. Vera, e prevedibile: la
domanda per cui si apre un diagramma di classi è di solito la **forma** della gerarchia, non il
contenuto di ogni riquadro.

**Metà della richiesta era già soddisfatta e non lo sapevo.** Il plugin Diagrams ha il proprio
`UmlCategorySwitcher` in barra degli strumenti, pilotato da `getContentCategories()`: togliendo la
spunta a Campi, Property e Metodi i nodi restano con il solo nome. Funzionava dalla 1.13.0. Ma è un
filtro per *tipo* di membro su tutte le classi, che è una cosa diversa da «chiudi quella classe lì», e
richiede tre clic per ottenere ciò che l'utente chiedeva.

**L'aggancio per la compressione per-classe era già nella firma che avevo implementato.**
`DiagramNodeContentManager.isInCategory(nodeElement, item, category, builder)` riceve **anche il nodo**,
non solo l'elemento: bastava consultare uno stato per-nodo. Lo stato vive sul data model, raggiunto dal
content manager con `getDataModel()` — e **non** nel content manager, perché
`DiagramProvider.getNodeContentManager()` delega a `createNodeContentManager()` senza alcuna cache: ogni
chiamata restituisce un'istanza nuova, e uno stato tenuto lì sarebbe sparito al primo ridisegno.
L'istanza viva è quella che il data model riceve nel costruttore.

Tre azioni, tutte di sola presentazione: `DiagramNodeIntentionAction` per la singola classe, più
comprimi/espandi tutte via `DiagramExtras.getExtraActions()`. Nessun relayout — solo
`DiagramUpdateService.updateNodePresentations` — così il diagramma non salta quando si chiude una
classe.

`Uml.CollapseNodes` della piattaforma **non** è questo e non viene usata: comprime un nodo
*contenitore* in un unico riquadro, cosa che serve ai provider i cui nodi si annidano. Le classi Pascal
non si annidano, quindi `isExpandCollapseActionsImplemented()` resta `false` — altrimenti comparirebbero
due azioni che non fanno nulla.

Due dettagli che sembrano piccoli e non lo sono, entrambi fissati da un test:

- **l'insieme dei compressi è indicizzato per nome qualificato, non per nodo.** `rebuild()` butta via
  ogni nodo e ne costruisce di nuovi, quindi chiudere una classe e battere un carattere la
  riaprirebbe. La mutazione che aggiunge `collapsed.clear()` in `rebuild()` fa fallire esattamente il
  test che pinna questo;
- **dopo «comprimi tutte», una classe che il refresh successivo *aggiunge* nasce compressa.** Senza
  questo il pulsante sembrerebbe non aver funzionato, perché il rebuild ricrea tutti i nodi.

### Una dichiarazione di impossibilità ritirata

La 1.13.0 aveva scritto, in questo file e in `docs/TESTING.md`, che la costruzione di nodi e archi del
data model non era testabile perché servono un `DiagramBuilder` e un `Graph2D`. **Era falso.**
`DiagramDataModel(project, provider)` non prende né l'uno né l'altro: servono a *disegnare*, non a
decidere cosa disegnare. Uno spike di dieci righe lo ha stabilito in un minuto — il modello ha
costruito due nodi e un arco in un light test — e `PascalDiagramDataModelTest` ora copre nodi, archi,
relazioni, la non-duplicazione al refresh, il seed, e tutta la compressione: 14 test che nella 1.13.0
avevo dichiarato impossibili.

La lezione non è sul diagramma. È che **«non si può testare» va verificato provando a costruire
l'oggetto**, non dedotto dalle sue dipendenze apparenti. L'unica cosa davvero non coperta resta il
disegno, e per quella `runIde` è l'unico giudice.

Gate: **741 test** (727 prima), 0 failures, 6 skipped; `verifyPlugin` `Compatible` su entrambe le build.

---

## 1.15.0 — la seconda metà del two-way tool: il diagramma scrive

Completata la richiesta originale: «devi permettermi di creare visualmente nuovi campi, nuove proprietà
con getter e setter; devi permettermi di creare nuove classi, ereditandole da quelle esistenti». Tre
operazioni, dal nodo del diagramma, dalla Structure View e da `Alt+Insert` — l'utente ha scelto tutte
e tre le superfici, non solo il diagramma.

### Il piano originale era sbagliato su un punto, e il bytecode l'ha detto

Prevedeva `DiagramCreateNewElementAction` e `DiagramCreateNewNodeElementAction`. Entrambe estendono
`DiagramActionWithPreparation`, e `DiagramAction.actionPerformed` esegue `prepare(event)` dentro
`ReadAction.computeBlocking` e poi `execute` dentro
`WriteCommandAction.writeCommandAction(project).withName(getActionName())`. Un dialogo modale sotto una
read action blocca l'EDT tenendo il lock: quelle basi non possono ospitarne uno. Si usano quindi
`DiagramNodeIntentionAction` con **`isUndoable = false`**, dialogo nel `perform` e write command
aperto da noi — la forma che `PascalGenerateAccessorsAction` usa dal 1.12.0.

Lo stesso `isUndoable` ha rivelato un difetto della 1.14.0: `DiagramAction.isUndoable` restituisce
`true` di default, quindi le tre azioni di compressione — che non modificano **nulla** — stavano
prendendo un write lock e una voce di undo per nascondere delle righe. Corretto, con un test che lo
pinna.

### Una property è un piano solo, e questo è il cuore del lavoro

Il piano prevedeva, come ripiego, due comandi consecutivi: inserisci il campo, committa, ripianifica
gli accessori dal PSI nuovo. Due voci di undo per una cosa chiesta una volta. Invece le quattro
inserzioni — campo in `private`, accessori in `protected`, property in `public`, corpi in
`implementation` — si costruiscono come testo in un unico piano e passano per lo stesso `merge()` degli
accessori. Un comando, un `Ctrl+Z`. La mutazione che spezza il piano fa fallire esattamente il test
dell'undo; quella che toglie la concatenazione in ordine di generazione fa fallire il test byte-per-byte
e quello sull'ordine delle sezioni.

Tutti i quattro nomi (`Importo`, `FImporto`, `GetImporto`, `SetImporto`) sono controllati **prima** di
generare, e una sola collisione rifiuta tutto. Generare solo le parti libere lascerebbe una classe con
un campo e nessuna property, o una property che punta ad accessori inesistenti: peggio di un rifiuto,
perché sembra aver funzionato.

### L'indentazione non è stata indovinata, è stata misurata

Due disposizioni parsano e compilano identicamente e solo una va d'accordo col formatter. Uno spike di
dieci righe ha reformattato un candidato e confrontato:

- `type` su una riga a sé spinge la dichiarazione a 4 e quindi i membri a 6, mentre
  `PascalAccessorText.MEMBER_INDENT` è 4 — un campo aggiunto dopo dal diagramma sarebbe stato
  indentato male in un file scritto da noi;
- `type` e la dichiarazione **sulla stessa riga** a indent 2 danno marcatore a 2 e membri a 4, cioè
  esattamente le costanti già cablate.

La seconda, quindi. È la differenza fra due generatori che concordano sulla stessa classe e due che
litigano. `testReformattingTheGeneratedUnitChangesNothing` pinna l'accordo.

### Tre difetti trovati dai test, non dall'uso

1. **Collisione di file case-sensitive.** `PsiDirectory.findFile("UFatturaPro.pas")` segue le regole del
   filesystem, quindi su Linux riportava libero un nome accanto a un `ufatturapro.pas` esistente — e
   Free Pascal risolve le unit **senza** distinguere le maiuscole, quindi sarebbero state la stessa
   unit dichiarata due volte. Il confronto passa da `toPascalKey()`.
2. **`Alt+Insert` col caret sul nome della classe non trovava nulla.** Il nome è figlio del `typeDecl`,
   non del nodo `classType`, e pretendere un antenato `PascalClassType` falliva esattamente dove un
   lettore mette il caret. Si passa l'elemento a `PascalMemberGeneration.classOf`, che risale al
   `typeDecl` e scende al suo `classType`.
3. **Il gruppo "Generate" si nascondeva sulle classi senza campi.** La sua visibilità era decisa dalla
   presenza di un *campo* selezionato — e "New Field" serve soprattutto su una classe che non ne ha
   ancora. Ora il gruppo compare se vale una delle due famiglie, e ogni voce si nasconde da sé.
   L'id resta `Pascal.GenerateAccessors` anche se il gruppo fa più degli accessori: un id di azione è ciò
   a cui si riferisce la keymap personalizzata di un utente, e rinominarlo per leggere meglio nel codice
   gli toglierebbe la scorciatoia in silenzio.

### E una trappola di build che è costata quattro run della suite

Dopo aver aggiunto un parametro con default a `PascalAccessorWriter.apply`, ventuno test **non
toccati** sono diventati rossi con `NoSuchMethodError` sul metodo a 3 argomenti — e **`clean test` non
li ha risolti**. Non era il codice: è la build cache di Gradle, che dopo `clean` ripristina l'output
cachato di `compileTestKotlin` con la classe vecchia dentro, perché un cambio di firma non invalida le
sue chiavi. `./gradlew test --no-build-cache` è verde.

La conseguenza operativa è scritta in `docs/TROUBLESHOOTING.md` §28.14 e vale oltre questo caso:
**dopo un cambio di firma, una suite verde ottenuta con `clean` non è una prova.** La CI non vede il
guasto perché parte da un checkout senza quella cache — il che rende la trappola locale e silenziosa.
Prima di cercare altrove, confrontare il bytecode: cosa chiama la classe di test compilata, e cosa il
metodo offre davvero.

### Cosa si riusa, e cosa non si è usato

`sectionEdit` è stata estratta da `PascalGenerateAccessors` in `PascalClassSections` **invariata** —
risponde a una domanda sulle sezioni, non sugli accessori, e aggiungere un campo ha bisogno della
stessa risposta. I 26 test del 1.12.0 sono stati la rete, e non si sono mossi. `PascalMemberExistence`
raccoglie in un posto i quattro insiemi di "cosa c'è già", che prima erano calcolati solo dentro
`planClass`.

`PascalUsesInsertion.addUnit` **non** è stata usata, deliberatamente: estende una clausola esistente con
una mutazione PSI, che non si mischia con inserzioni a offset senza un commit in mezzo, e in una unit
appena creata non c'è clausola da estendere. Il `uses` fa parte dello scheletro.

Gate: **786 test** (741 prima), 0 failures, 6 skipped — l'ultimo run con `--no-build-cache`, per la
ragione sopra. `verifyPlugin` `Compatible` su `IU-262.8665.337` e `IU-262.11879.100`.

Resta non coperto, come dal 1.13.0: il disegno del canvas, e ora anche i due dialoghi, che non si
possono mostrare in un light test. Di entrambi è testato tutto ciò che decidono — il piano, il rifiuto,
la disponibilità dell'azione — e nulla di ciò che dipingono.

---

## 1.15.1 — una funzionalità dietro una scorciatoia che nessuno trova non è consegnata

Segnalazione dall'uso, in tre righe: nell'editor sette voci, nella Structure View tre, **sul diagramma
niente**.

Le prime due erano corrette. Tre voci nella Structure View significa che il clic era su un **nodo
classe**: le quattro degli accessori si nascondono perché vogliono un campo selezionato, le tre nuove
compaiono perché vogliono una classe. È il comportamento voluto.

La terza era un difetto mio, e non di codice. Le azioni del canvas sono restituite da
`DiagramProvider.getNodeIntentionActions()`, e la piattaforma le espone tramite `Uml.NodeIntentions`,
che è dichiarata `use-shortcut-of="ShowIntentionActions"` — cioè **`Alt+Enter`** su un nodo selezionato.
Funzionavano. Semplicemente non c'era modo di scoprirle: la prima cosa che si fa su un nodo è il clic
destro.

**La correzione mette il sottomenu *Generate* nel menu contestuale del diagramma**, e il meccanismo
merita di essere scritto perché non è ovvio:

- il menu è il gruppo `UML.DefaultGraphPopup`, dichiarato dal plugin Diagrams, quindi
  `<add-to-group>` deve stare in `pascal-diagram.xml` — nel descriptor principale sarebbe un errore
  fatale, non una riga ignorata;
- le azioni del canvas non sono registrate in XML e non si possono referenziare. Ma quelle della
  Structure View sì, e leggono `PSI_ELEMENT_ARRAY`. **Il diagramma non pubblica quella chiave**:
  nessuna classe del plugin uml la menziona. La pubblica ora
  `PascalDiagramExtras.uiDataSnapshot`, che `UmlFileEditorImpl` consuma — così un gruppo solo serve
  tre superfici invece di tre insiemi di azioni che divergono;
- `DataSink.lazy` e non `set`: il valore si calcola solo se qualcuno lo chiede, che è la convenzione
  dei componenti della piattaforma.

Il risultato è che il clic destro su un nodo offre esattamente ciò che offre il clic destro su un nodo
classe nella Structure View, e `Alt+Enter` continua a funzionare — resta l'unico modo di comprimere
**una sola** classe.

**Un test che avevo scritto l'ho buttato via perché violava §4.5.** Per coprire `uiDataSnapshot` avevo
implementato un `DataSink` finto: `DataSink` è `@ApiStatus.NonExtendable`, e implementarlo è
esattamente ciò che §4.5 vieta. Al suo posto è coperto il contratto su cui quell'adattatore poggia —
che una `typeDecl` selezionata (ciò che un nodo contiene, al contrario di un campo) offra le tre voci —
con sola API pubblica. Le quattro righe di adattatore restano non coperte, e questo è scritto nel test
che le nomina.

Gate: 788 test, 0 failures, 6 skipped; `verifyPlugin` `Compatible` su entrambe le build.

La ragione per cui è 1.15.1 e non una correzione dentro la 1.15.0 è la stessa della 1.13.1: la 1.15.0
era già installata nell'IDE dell'utente.

---

## 1.15.2 — "cliccando non accade nulla": lo stato cambiava, il canvas non lo chiedeva

Segnalazione precisa: *Collapse All* e *Expand All* non sono sulla barra degli strumenti ma nel menu
contestuale, e **cliccandole non accade nulla**.

Due cose sbagliate, una di documentazione e una di codice.

**La barra degli strumenti.** `DiagramExtras.getExtraActions()` finisce nel **menu contestuale**, non
sulla toolbar: la toolbar ha un hook suo, `getToolbarActionsProvider()`. Nelle note della 1.14.0 avevo
scritto "due pulsanti in barra". Era falso, e l'utente l'ha visto prima di me.

**Il difetto.** Le azioni cambiavano lo stato giusto e chiedevano al canvas la cosa sbagliata.
`DiagramUpdateService.updateNodePresentations` aggiorna testo e icone di un nodo, **non** quali membri
contiene — e il contenuto, con la dimensione del nodo, si ricalcola solo su richiesta. Quindi lo stato
diceva "compressa" e il disegno restava identico: indistinguibile, da fuori, da un'azione morta.

La risposta autorevole era nel bytecode di `UmlCategorySwitcher`, che fa la stessa operazione quando
l'utente spegne una categoria:

```kotlin
builder.queryUpdate()
    .withPresentationUpdate()
    .withNodeSizeUpdate(node)       // oppure withAllNodeSizeUpdate()
    .withRelayoutIf(relayout)
    .run()
```

`withRelayout` lo chiedono solo *collapse all* / *expand all*: quando ogni nodo si è rimpicciolito la
spaziatura precedente è quasi tutta spazio vuoto, e compattarla è il punto. Una singola classe piegata
resta dov'è — far saltare tutto il diagramma per piegare un riquadro è peggio del buco.

**Lo stesso difetto era nelle azioni di scrittura**, aggiunte nella 1.15.0 un'ora prima: un campo nuovo
cambia il contenuto del nodo, e `requestDataModelRefreshPreservingLayout` da solo non ne ricalcolava la
dimensione. Ora chiedono `withDataReload` **più** l'aggiornamento delle dimensioni.

### Due vicoli ciechi, entrambi istruttivi

Durante la diagnosi ho sospettato che il problema fosse l'istanza del content manager:
`DiagramProvider.getNodeContentManager()` delega a `createNodeContentManager()` **senza cache**, quindi
ogni chiamata restituisce un oggetto nuovo con `dataModel` nullo. Il bytecode dice che il filtro vero
(`DiagramElementManager.getNodeItemsAccordingToCurrentContentSettings`) prende il content manager da
`builder.dataModel.getNodeContentManager()`, cioè l'istanza giusta — quindi non era quello. Il filtro
ora interroga comunque `builder.dataModel` prima di `getDataModel()`: è la stessa risposta per
costruzione invece che per fortuna.

Il secondo: esistono **due** `isInCategory`, e il default a 3 argomenti delega a quello a 4 passando
**l'item anche come nodo** — un campo a cui si chiede se è compresso riguardo a se stesso. Ho
sovrascritto anche quello per difendermi, e il compilatore ha risposto che è **deprecato**: §0 regola 5.
Rimosso. Il filtro del disegno usa il 4 argomenti con l'elemento vero del nodo, verificato
nell'invocazione, quindi la difesa non serviva — e la nota resta nel codice perché la prossima persona
che vede quei due overload si farà la stessa domanda.

### Perché nessun test lo ha preso

`testACollapsedClassReportsNoMembersInAnyCategory` passava, e passa ancora: il filtro *decide*
correttamente. Quello che non accadeva era il **ridisegno**, che richiede un `DiagramBuilder` e un
`Graph2D` — i due oggetti che un light test non costruisce. È esattamente il residuo dichiarato dalla
1.13.0 in poi, e questa volta ha morso. La lezione non è "servono più test": è che per questo residuo
l'unico giudice è l'IDE, e va guardato prima di dire che una funzione è pronta.

Gate: 788 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

---

## 1.15.3 — il suggerimento del nome di unit si congelava al secondo carattere

Segnalazione: scrivendo `TClienteStrano` nella finestra *New Derived Class*, il nome di unit proposto
era `UC`.

**La causa è un classico di Swing e l'avevo preso in pieno.** `JTextField.setText` emette prima un
evento di **rimozione** (testo vuoto) e poi uno di inserimento. Il listener del campo *unit name*
leggeva quel vuoto come "l'utente ha svuotato il campo a mano" e smetteva di seguire il nome della
classe. `TC` → `UC`, e da lì immobile. `suggestUnitName` era corretto; sbagliata era l'interazione fra
i due listener.

La correzione è una guardia che racchiude la scrittura programmatica, e **vive in un oggetto a sé**,
`PascalUnitNameSuggestion`, non nel dialogo: un `DialogWrapper` non si costruisce in un light test —
verificato con uno spike, `contentPane` è nullo finché la finestra non viene creata — quindi logica
lasciata nel dialogo è logica che spedisco non testata. Il dialogo è ora un guscio.

I sette test guidano il modello **come fa il dialogo, evento di rimozione spurio compreso**: un modello
esercitato con soli eventi puliti sarebbe passato mentre il dialogo era rotto, che è esattamente
l'errore da non rifare. Togliendo la guardia ne cadono quattro, incluso quello che riproduce `UC`.

Gate: 795 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

**Confermato dall'uso:** *Collapse All* ed *Expand All* nel diagramma ora funzionano (correzione 1.15.2
verificata nell'IDE, non solo dai test).

---

## 1.16.0 — far passare le property esistenti dai nuovi accessori

Domanda dell'utente, non segnalazione: in `UCliente.pas` ci sono property ma nessun accessore;
generando getter e setter su `FNome`, *idealmente* la property dovrebbe usarli. «Sei d'accordo?»

**Sì sul fine, no sul mezzo**, e la distinzione è il contenuto di questa release.

Sul fine: un accessore generato che nessuno chiama è codice morto, e chiedere accessori per un campo
che ha già una property significa, nell'intenzione, farla passare da lì.

Sul mezzo, tre ragioni per non infilarlo dentro *Getters and Setters* in silenzio — la seconda
specifica di quel progetto, verificata leggendolo:

1. **È una riscrittura.** La regola dal 1.12.0 è che nulla di esistente viene toccato, ed è quella che
   rende innocuo generare due volte.
2. **Cambia il comportamento a runtime, non lo stile.** `TCliente` deriva da
   `TPersistentObject = class(TPersistent, IStreamable)` con `{$M+}`, e le property sono `published`:
   sono quelle che lo streaming RTTI usa. Con `write SetNome` il setter **viene eseguito durante la
   deserializzazione**. Di solito è ciò che si vuole, e resta un cambiamento semantico in una classe il
   cui scopo è lo streaming.
3. **Può rompere la compilazione dove il plugin non guarda.** Una property ad accesso diretto può
   essere passata come argomento `var`/`out`, una con getter funzione **no**. Nel progetto gli unici
   usi sono `Cliente.Nome := …` e una concatenazione, quindi lì è sicuro; in generale non lo si sa
   senza una ricerca degli usi.

L'utente ha deciso: casella di spunta, riscrivere anche il `write`, nessun rifiuto sulle `published`
(«le property per default devono essere tutte published»).

### La deviazione dichiarata

Era chiesta «una casella di spunta nel dialogo di Getters and Setters», e **quel dialogo non esiste**:
le quattro voci del 1.12.0 generano istantaneamente. Rendere modale ogni generazione per portare una
domanda che di solito non ha oggetto sarebbe un peggioramento. Il dialogo compare quindi **solo quando
c'è qualcosa da riscrivere**, con la casella già spuntata e l'elenco delle clausole. È stato detto
all'utente come deviazione, non fatto di nascosto.

### Il modello di modifica ha dovuto crescere

`PascalAccessorEdit` sapeva solo **inserire**. Riscrivere `read FNome` in `read GetNome` è la prima
sostituzione del plugin, quindi l'edit ha ora una `length` (zero = inserimento) e il writer usa
`replaceString` quando serve. La passata resta una sola, dal basso verso l'alto, e resta corretta
perché nessuna coppia di modifiche si sovrappone: una clausola di accessore sta dentro una
`propertyDecl`, gli ancoraggi di sezione stanno fra i membri.

Generazione e riscrittura finiscono nello **stesso piano**: un comando, un `Ctrl+Z`, una decisione.

### Due dettagli di grammatica che decidono l'implementazione

`propertyAccessor ::= IDENTIFIER (qualifiedName | INTEGER_LITERAL)?` è una regola **privata**: non
esiste un nodo da interrogare, le clausole sono appiattite dentro `propertyDecl` come una sequenza di
fratelli, e l'unico modo di sapere a quale parola chiave appartiene un nome è l'**ordine nel
documento**. Si camminano quindi i figli **diretti**, e questo è anche ciò che rende la cosa sicura: il
tipo della property è avvolto in un `typeRef`, quindi i soli `qualifiedName` a quel livello sono i
bersagli degli accessori — il nome del tipo sta un livello sotto e non viene mai confuso con uno.

`stored`, `index` e `default` nominano altro e vengono lasciati stare. La mutazione che accetta
qualsiasi parola chiave fa fallire il test che lo pinna; quella che sbaglia di uno la lunghezza della
sostituzione fa fallire il test byte per byte — che è esattamente il motivo per cui esiste.

### Verifica col compilatore

FPC 3.2.3 ha compilato ed eseguito il risultato riscritto (`read GetNome write SetNome` su una classe
`TPersistent` con `{$M+}`): `Rossi 41`. E la stessa unit riportata ad accesso diretto dà lo stesso
output — cioè la riscrittura è equivalente *in questo caso*, che è proprio il punto per cui le due
conseguenze vanno dette e non dedotte.

Gate: 806 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.17.0 — Override Methods, il primo dei refactoring di §14.4

Prima voce del piano che attacca il punto 5 della roadmap (i refactoring di `docs/SPEC.md` §14.4 e la
postfix completion), scelta perché la più economica: `PascalClassSections`, `PascalAccessorWriter` e il
gruppo `Pascal.GenerateAccessors` esistevano già, e la novità vera è una sola — leggere le direttive
degli antenati.

### Cosa è stato verificato prima di scrivere

- **`MemberChooser` e `MemberChooserObjectBase` sono `@ApiStatus.Internal` a livello di classe**
  (`javap -v` su `intellij.platform.lang.impl.jar` di 2026.2.0.1). Il dialogo è quindi `DialogWrapper`
  + UI DSL v2 + `com.intellij.ui.CheckBoxList`, che non porta annotazioni di stato.
- **`TObject` non è raggiungibile dal PSI.** `PascalImportedSymbols` non importa mai `System`
  implicitamente e `tobject` è un nome nudo in `PascalBuiltins`: `class(TObject)` finisce in
  `heritage.unclassified`, e un dialogo basato solo sul PSI sarebbe vuoto proprio per le classi radice,
  dove `Destroy` si sovrascrive più spesso. I virtual di `TObject` vengono da una tabella dichiarata
  (`PascalWellKnownVirtuals`, FPC 3.2.2 `objpash.inc`), etichettati "built-in" nel dialogo e aggiunti in
  coda a **ogni** catena che termina lì — cioè a ogni classe — perché anche `TChild = class(TBase)`
  sovrascrive `Destroy`.
- **Le direttive non stanno nello stub.** `virtual`, `abstract`, `override`, `static`, `final` sono
  `IDENTIFIER` dentro `routineDirective`; leggerle carica l'AST dell'antenato. Accettabile nell'azione,
  mai in `update()`: l'azione decide la propria visibilità solo con "c'è una classe qui".

### Due decisioni con un test ciascuna

**Vince l'antenato più vicino.** La catena si percorre dal padre verso l'alto e un metodo si registra
per nome e arità la prima volta che compare. Un `reintroduce` senza `virtual` in un antenato vicino
nasconde il virtual dietro di sé, come fa per il compilatore; un `override` intermedio è offerto una
volta sola, dall'antenato che l'ha ridichiarato per ultimo.

**La visibilità si copia, non si alza.** Mettere ogni override in `public` allargherebbe l'API della
classe senza che nessuno l'abbia chiesto; `published`/`automated` diventano `public` e
`strict protected` diventa `protected`, perché un override in un discendente non può restare `strict`.

### Il corpo

Firma copiata **verbatim** dalla heading dell'antenato con `"$owner."` inserito prima del nome, per
l'argomento già usato da `PascalImplementRoutineFix`: una ricostruzione dovrebbe azzeccare `const`,
`var`, default e grafia dei tipi uno per uno. `inherited Foo(A, B);` per le procedure, `Result :=
inherited Calc(X);` per le funzioni, `inherited Create(AOwner);` per i constructor. **Antenato
abstract → corpo vuoto**: `inherited` su un metodo astratto compila e abortisce con run-time error 211,
e generarlo sarebbe generare un crash. `overload; override;` quando la classe dichiara già lo stesso
nome con altra arità.

### Verifica col compilatore

FPC 3.2.3 ha compilato una unit con tutte le forme generate — procedura con `const`/`var`, funzione,
constructor, abstract, `class function`, overload e i sette virtual built-in di `TObject` — in
`{$mode objfpc}` e in `{$mode delphi}`. In Delphi mode la **base** di prova doveva a sua volta
dichiarare `overload` sui propri overload: errore del fixture, non del codice generato.

Gate: 827 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.18.0 — postfix completion sul motore della piattaforma

Seconda voce del piano sul punto 5 della roadmap. Decisione di partenza confermata dai fatti: usare
l'extension point `codeInsight.template.postfixTemplateProvider` e `StringBasedPostfixTemplate`, non un
ramo nel contributor di completamento. Il motore dà chiave, espansione con Tab, voci nel popup e la
pagina delle impostazioni; un ramo custom le avrebbe rifatte dentro una classe condivisa con la
completion dei membri.

### Lo spike ha reso tre fatti che nessuna firma dice

1. **La chiave non si espandeva.** Il controllo manuale (`template.isApplicable` sulla copia) diceva sì,
   il motore (`PostfixLiveTemplate.isApplicableTemplate`) diceva no. Causa: il costruttore a cinque
   argomenti di `StringBasedPostfixTemplate` è `(name, key, example, selector, provider)`, con la chiave
   che porta il punto; letto come `(id, name, example, …)` registra un template con chiave `if` che
   `findApplicableTemplate`, confrontando `getKey()` con `.if`, scarta in silenzio. Scoperto con `javap -c`
   sui costruttori, dopo che tutto il resto era stato escluso.
2. **Le voci postfix non compaiono con Ctrl+Space.** `PostfixTemplatesCompletionProvider.
   isCompletionEnabled` esce quando la completion non è auto-popup e "show as separate group" è spento
   (default). Nel plugin nessun handler apre il popup sul `.`, ma l'auto-popup sulle lettere della
   piattaforma sì: digitando `Done.i` le voci appaiono. I test di "offerto / non offerto" chiamano quindi
   `isApplicableTemplate`, che è esattamente la domanda che il popup fa.
3. **L'indentazione del corpo oscillava.** Con `shouldReformat()` e `toIndent` attivi, la riga vuota dopo
   `then` finiva a 2 colonne se seguiva `end` e a 4 se seguiva uno statement: il motore chiede al
   formatter `adjustLineIndent` riga per riga, e la risposta per una riga vuota dipende dal contesto. Il
   plugin spegne entrambi e calcola l'indentazione dal rigo dello statement (`PascalPostfixIndent`),
   deterministica e pinnata byte per byte, anche a profondità maggiore.

### Il selector, e perché è stretto

L'espressione offerta è **quella intera dello statement** (`assignmentOrCall` con un solo `expr`, figlio
diretto di `statement`), presa dal leaf a `offset - 1` nel file copiato — il `context` a `offset` è di
solito lo spazio bianco dopo l'espressione e non sale da nessuna parte. Questo esclude per costruzione il
lato destro di `:=`, la `uses`, le dichiarazioni; commenti e stringhe sono esclusi dal tipo del leaf.
`preCheck` inserisce `;` nella **copia** quando segue un altro statement, altrimenti `Done Next;` è un
error element che il filtro rifiuta; il file vero non cambia.

### I gate di tipo

`.for` è l'unico template il cui testo dipende dal tipo e l'unico che rifiuta Unknown: Integer-family
→ `0 to N - 1`, array → `Low..High`, stringa o sconosciuto → non offerto. `.nil`/`.notnil` restano su
Unknown (oggi molti risultati di funzione tipizzano Unknown e nasconderli lì li toglierebbe dove servono)
ma non su Integer; `.with` non su interface. `.begin` escluso perché non è una trasformazione, `.var`
perché Introduce Variable esiste, `.try` perché finally/except è ambiguo.

Gate: 843 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.19.0 — Safe Delete sul processor della piattaforma

Terza voce del piano. La piattaforma aveva già tutto il costoso — `ReferencesSearch`, il dialogo dei
conflitti, la usage view, la cancellazione — e il plugin doveva aggiungere solo ciò che la piattaforma
non può sapere del Pascal.

### Quattro cose verificate prima di scrivere

1. **La ricerca usi è già case-insensitive**, ma per caso: `CachesBasedRefSearcher.processQuery` passa
   `element.getLanguage().isCaseSensitive()` a `SearchRequestCollector.searchWord`, e `Language.
   isCaseSensitive()` è `false` per una lingua senza base language. Il commento in `PascalLanguage`
   ("la piattaforma non ha un flag") era falso: è un metodo sovrascrivibile, e ora lo è esplicitamente.
   `PascalUsagesAndRenameTest.testFindUsagesIsCaseInsensitive` passava per questo motivo.
2. **La cancellazione è `PsiElement.delete()`** su ogni elemento, da `SafeDeleteProcessor.
   performRefactoring` → `DeleteHandler.deleteElementImpl`. Non c'è un punto in cui dire "cancella
   anche il wrapper": lo si dice nell'elemento. `PascalStubbedNamedElementImpl.delete()` delega a
   `PascalDeletion.unitOf`: il `declaration` o `memberDecl` padre, oppure la sezione `const`/`type`/`var`
   intera (col suo wrapper) quando la dichiarazione era l'ultima. Il test byte-exact sulla `const` sola
   è passato al primo colpo; la piattaforma reindenta la riga successiva col formatter, il che è
   coerente col resto del plugin e non viene pinnato.
3. **I due `findConflicts` senza `MultiMap` sono deprecati**; `preprocessUsages` chiama quello a quattro
   argomenti.
4. `SafeDeleteHandler.invoke(project, elements, true)` in test esegue il processor in sincrono e trasforma
   un uso rimasto in `ConflictsInTestsException`, con `getMessages()`. `UsefulTestCase.assertThrows`
   non ritorna l'eccezione tipizzata; `org.junit.Assert.assertThrows` sì.

### Cosa il plugin aggiunge

- **Le due metà di una routine** sono un solo elemento da cercare e da cancellare (`PascalRoutinePairs.
  counterpartsOf`), da qualunque metà si parta. Una chiamata ricorsiva dentro la routine non blocca: il
  processor salta i riferimenti interni all'insieme cancellato.
- **Una classe porta via i corpi dei suoi metodi** (`ownerOf` case-insensitive), che altrimenti
  resterebbero come corpi senza owner, e segnalati come usi del tipo dal loro stesso qualificatore.
- **La clausola di accessore di una property non è un `PsiReference`** (`propertyAccessor` è una regola
  privata, i nomi sono `qualifiedName` figli diretti): una ricerca non la vede, e senza il controllo in
  `findConflicts` un campo si poteva cancellare da sotto la property che lo legge.
- **Non offerto** su parametri (è Change Signature) e su `A, B: Integer` (un solo elemento, due nomi: la
  piattaforma non può né cercarne uno né toglierne uno).

Gate: 855 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.20.0 — spostare una dichiarazione fra interface e implementation

Quarta e ultima voce del piano sulle quattro economiche del punto 5. "Move declaration" di §14.4 è stato
letto nel suo significato Pascal: cambiare la visibilità di una dichiarazione di unit spostandola fra le
due sezioni. Lo spostamento in un'altra unit resta progettato e rinviato (piano, appendice).

### La forma: due intention, non un handler

`Alt+Enter` sulla dichiarazione è dove un lettore cerca "rendilo pubblico", e un'intention ha la preview.
Con `startInWriteAction() = false` — la ricerca usi deve girare fuori dal write lock — **la preview di
default è vuota**: la piattaforma non esegue sulla copia un'azione che potrebbe aprire un dialogo. Il
primo test di preview è passato con stringa vuota; `generatePreview` esplicito pianifica sulla copia,
applica al suo `fileDocument` e ritorna `DIFF`, saltando la ricerca usi (cercherebbe nel progetto vero un
elemento della copia).

### Il testo che si muove

La **routine** non si muove: si muove la heading. Verso l'interface viene copiata verbatim con le
direttive (`inline;`, convenzioni di chiamata) dopo l'ultima dichiarazione; verso l'implementation viene
tagliata, e il commento scritto sopra la segue fino al corpo. Tipi, costanti e variabili si muovono col
commento attaccato (esattamente un a-capo fra commento e dichiarazione); l'unità di taglio è
`PascalDeletion.unitOf`, la stessa di Safe Delete, così l'ultima voce di una sezione porta via la keyword.
All'arrivo: nell'interface si accoda a una sezione dello stesso kind se è l'**ultima** dichiarazione —
e si accoda la sola dichiarazione, non la sezione intera, cosa che il test byte-exact ha colto al primo
giro — altrimenti apre una sezione nuova; nell'implementation apre sempre una sezione nuova **subito
dopo la `uses`**, perché tutto ciò che segue può riferirla e due `type` di fila sono Pascal normale.

### Ciò che rifiuta, e perché

Verso l'interface: una heading o una dichiarazione che riferisce un simbolo same-file non
interface-visible (`PascalDeclarationVisibility`), o un simbolo la cui unit è nominata solo nella `uses`
dell'implementation. Verso l'implementation: una dichiarazione usata da un altro file (`ReferencesSearch`
in `projectScope`, eseguita nell'`invoke`, mai in `isAvailable`), una routine senza corpo, una già
dichiarata. I metodi non sono mai offerti: la heading appartiene alla classe.

### Il writer condiviso

`refactoring/PascalTextEdits` generalizza `PascalAccessorWriter` fuori da generate/: edit calcolati sul
testo originale, applicati dal basso verso l'alto in un solo comando, `file.fileDocument` e mai
`PsiDocumentManager.getDocument`. È il pezzo che Change Signature ed Extract Routine riuseranno.

Gate: 871 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.20.1 — Override Methods invisibile nei menu, con il test di visibilità verde

Prova manuale della 1.17.0 sul progetto dell'utente: *Override Methods* dal diagramma genera
`LoadFromStream` e `SaveToStream` di `TCliente`; dalla Structure View la voce **non esiste**, e nemmeno
sotto `Alt+Insert`. Il test di visibilità passava.

### La causa

`plugin.xml` registra `Pascal.OverrideMethods` senza attributo `text`, quindi il testo viene dal bundle con
la chiave `action.Pascal.OverrideMethods.text`. La chiave non c'era: tutte le altre voci del gruppo la
hanno, questa è stata aggiunta senza. **Un'azione registrata senza testo viene lasciata fuori da ogni
menu** dalla piattaforma, senza eccezione né log visibile. L'azione del diagramma è una classe diversa
(`PascalDiagramOverrideMethodsAction`) con una chiave propria, `diagram.action.overrideMethods.text`, ed è
per questo che da lì funzionava: stesso planner, testo presente.

### Perché la suite non l'ha colto

`PascalNewMemberActionsTest` istanzia ogni azione a mano e verifica `isEnabledAndVisible` dopo `update()`.
È la verifica giusta della *decisione* di visibilità, ma non passa dall'`ActionManager`, quindi non vede la
presentation registrata — e il testo vive lì. Il verifier non controlla le chiavi del bundle; l'inspection
DevKit che lo fa gira nell'IDE, non in Gradle. Era il caso che il contratto assegna a `runIde`, ed è lì che
è uscito.

### La correzione e il guard

Due chiavi nel bundle. Il test di regressione legge il gruppo `Pascal.GenerateAccessors` **registrato**,
pretende che contenga `Pascal.OverrideMethods`, e per ogni figlio asserisce che `templatePresentation.text`
non sia vuoto: la prossima azione aggiunta al gruppo senza chiave fa fallire la suite invece di sparire in
sandbox. Rimosse le due chiavi, il test torna rosso sul nome esatto della chiave mancante.

Gate: 872 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.21.0 — i membri della classe nel corpo dei metodi: il resolve aveva un buco grande quanto `Self`

Trovato leggendo, non provando. Pianificando Extract Routine serviva sapere come `FCount := 1` dentro
`procedure TFoo.Bar;` arriva al campo: la risposta era che **non ci arrivava**. `PascalScopes.visibleDeclarations`
sale per i parent lessicali — `routineDecl → declaration → implementationSection → file` — e la classe non è
fra gli antenati di un corpo scritto nell'implementation. Nessun codice iniettava i membri dell'owner:
`with` sì, `Self` implicito no. Dieci test scritti prima della correzione sono risultati rossi, compreso
`PascalSafeDeleteTest.testAFieldUsedInAMethodBodyIsAConflict`: Safe Delete 1.19.0 cancellava un campo usato
solo dai propri metodi senza un conflitto, perché per il resolver quegli usi non esistevano.

### Perché nessuno l'aveva visto

`PascalUnresolvedReferenceInspection` tace su ogni file che contenga una `COMPILER_DIRECTIVE`
(`fileIsTrustworthy`), e ogni file reale ha `{$mode objfpc}` in testa. Il guard esiste per non segnalare
simboli nascosti da `{$IFDEF}`, ma ha reso invisibile un resolve monco su tutto il codice vero. Ctrl+Click
su un campo dentro un metodo non faceva nulla, e questo passa per "non ancora implementato" finché nessuno
lo cerca. La lezione va nel contratto delle prossime funzioni: un refactoring che si fida del resolve deve
avere un test con un **metodo** nella fixture, non solo routine piane.

### La regola implementata

`resolve/PascalMethodOwners`: il qualificatore della heading è già un riferimento (`ownerSegmentOf`, 1.9.x),
quindi l'owner è `routine.reference?.resolve()` → `PascalTypeDecl` → `namedTypeOf`, con cache per
`PsiModificationTracker`. Quando il walk incontra un `routineDecl` con owner, dopo i suoi parametri e locali
inietta `PascalMembers.membersOf(owner)` filtrati con la regola Pascal, non con `accessibleMembersOf`: quella
risponde "da fuori" e avrebbe nascosto i `private` della classe stessa; qui tutto ciò che l'owner dichiara è
visibile, e di un antenato tutto tranne `strict private`, con `private` solo nella stessa unit. Due guardie
contro la ricorsione: nessuna iniezione quando l'origine è la routine o sta nella sua heading (il nome
dell'owner si risolve con lo stesso walk), e `RecursionManager.doPreventingRecursion`.

Gate: 886 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.22.0 — `inherited` diventa un riferimento, con l'unico bump di grammatica del ciclo

`inheritedStatement` e `inheritedExpr` esistevano dal parser della milestone 1 e nessuna riga di Kotlin li
nominava: `inherited LoadFromStream(S)` era testo. Change Signature (1.23.0) deve riscrivere ogni call
site, e quello sarebbe stato l'unico a sfuggirgli, in silenzio, dentro gli override — il posto dove si
chiama più spesso. Per questo la release viene prima, da sola, come esige il contratto per ogni modifica a
`Pascal.bnf`.

### Perché un mixin e non un `PsiReferenceContributor`

Un contributor sarebbe stato la via "senza toccare la grammatica". Verificato sul bytecode della 2026.2:
`PsiElementBase.getReferences()` → `SharedPsiElementImplUtil.getReferences` chiama **solo** `getReference()`;
`ASTWrapperPsiElement` non sovrascrive nulla; i provider registrati vengono consultati soltanto da
`PsiCommentImpl` (e da `PsiReferenceServiceImpl` per gli host che implementano `ContributedReferenceHost`).
È il motivo per cui `PascalIncludeReferenceContributor` funziona — vive su un token che sta in `COMMENTS` —
e un contributor su un nodo Grammar-Kit no. Quindi `mixin("inheritedStatement|inheritedExpr")`, una riga,
`stubVersion` 8 → 9, fingerprint aggiornato con il valore che il test stampa.

### Il più vicino nasconde il più lontano

Primo giro: su una catena `TA ← TB ← TC`, `inherited Go` in `TC.Go` risolveva a **niente**.
`PascalMembers.membersOf(TB)` elenca tutta la catena, `TB.Go` e `TA.Go`, stessa arità; due candidati in un
riferimento poly-variant danno `resolve() == null`. Un `distinctBy(arità)` sull'elenco nearest-first
applica la regola del compilatore: l'override vicino nasconde il virtual lontano, e gli overload con
arità diversa restano distinti. Dopo, l'arità della chiamata sceglie fra gli overload rimasti con lo stesso
`acceptsArgumentCount` delle chiamate ordinarie — con l'argument list presa dal nodo giusto: figlia
dell'`inheritedStatement`, primo `postfixOp` del `postfixExpr` padre per l'`inheritedExpr`.

### Il bare `inherited;`

Nessuna parola da indicizzare, quindi `ReferencesSearch` non può trovarlo e non deve: passa gli stessi
parametri del metodo che lo contiene, e quando Change Signature propagherà agli override resterà corretto da
solo. Il riferimento sta sulla keyword, con il nome del metodo che lo racchiude: Ctrl+Click porta al metodo
sovrascritto, il rename non lo tocca.

Non eseguito: `corpusTest`, perché il corpus non è scaricato su questa macchina (`corpus/` contiene solo il
manifest). La modifica è un mixin su due regole esistenti e non cambia la forma dell'albero: nessuna
variazione di numeri attesa.

Gate: 897 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.23.0 — Change Signature: processor proprio sulla piattaforma, edit differiti con range marker

Il primo dei tre refactoring "non economici" del punto 5. La decisione di design regge dalla pianificazione:
dalla piattaforma si prende la sola interfaccia `ChangeSignatureHandler` (quattro metodi, è ciò che
`getChangeSignatureHandler()` restituisce e ciò che mette Ctrl+F6 nel menu) e `BaseRefactoringProcessor`
(usage view, preview, dialogo conflitti, un comando = un undo). `ChangeInfo`/`ParameterInfo`/
`ChangeSignatureProcessorBase` esistono e sono pulite, ma modellano Java — `isGenerateDelegate`,
`isUseAnySingleVariable`, un EP globale di `ChangeSignatureUsageProcessor` — e implementarle avrebbe
costretto il modello Pascal in una forma non sua. Verificato con `javap`: in `BaseRefactoringProcessor` sono
`@Internal` il solo `isPreviewUsages()` senza argomenti e `getPrepareSuccessfulSwingThreadCallback()`; si
sovrascrive `isPreviewUsages(UsageInfo[])`.

### Gli edit non si calcolano prima: si calcolano quando tocca a loro

Il problema di ogni riscrittura multi-sito è la sovrapposizione: `Foo(Foo(1))` è due call site annidati, e un
parametro rinominato compare dentro gli argomenti di una chiamata che viene a sua volta riscritta. Calcolare
tutti i testi dal documento originale e applicarli dal basso verso l'alto fallisce appena un edit sta dentro
un altro. La soluzione è quella della piattaforma: `RangeMarker` creati **prima** che qualcosa si muova, e
ogni edit che legge il testo dei suoi argomenti dal documento *al momento in cui viene applicato*. Gli edit
si applicano in ordine di offset originale decrescente; quello interno è già passato quando tocca
all'esterno, e il marker dell'esterno ha seguito la modifica. Nessuna regola di precedenza da scrivere.

### Cose scoperte dai test

- `runWithDisabledPreview` **non** disattiva la preview: la trasforma in `RuntimeException("Unexpected
  preview in tests")`. Il processor risponde `false` a `isPreviewUsages` in unit-test mode; il caso
  cross-file si verifica sul testo dell'altro file.
- Il type parameter di `runWithDisabledPreview<T : Throwable>` va scritto a mano in Kotlin: da una lambda
  che non lancia non si inferisce.
- Dopo `UndoManager.undo` si confronta `fileDocument.text`, non `file.text`: il PSI si ricommette in modo
  lazy e `file.text` mostra ancora lo stato precedente.
- Un test aveva una fixture Pascal **non valida**: una variabile locale con lo stesso nome di un parametro,
  che FPC rifiuta (`Duplicate identifier`). Il resolver dava la precedenza al parametro — la heading viene
  prima della sezione `var` nel walk — e il test "non rinominare la locale" era sbagliato in partenza. La
  fixture è stata corretta; la regola del compilatore rende il caso impossibile.
- La ricerca degli usi di un parametro rinominato non passa da `ReferencesSearch`: un `PascalParameter`
  dichiara `A, B` come un solo elemento di nome `A`, e la ricerca per parola non cercherebbe mai `B`. Si
  scandisce il corpo della routine e si tiene ogni identificatore che **risolve** a quel parametro.

### Perimetro

Entrambe le metà; call site cross-unit; override transitivi via `PascalClassGraph.subtypesOf` con il
checkbox; `inherited Foo(x)` riscritto grazie alla 1.22.0; `inherited;` nudo lasciato stare, perché passa i
parametri del metodo che lo contiene e resta corretto da solo. Il target su un override risale al **primo
antenato non override** e cambia quello: deterministico, niente dialogo di scelta. Non in questa release:
tipo risultato e procedure↔function (mostrato read-only), operatori (rifiutati), rinomina della routine
(è Rename).

Gate: 918 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.24.0 — Extract Routine: il data-flow è l'ordine di valutazione, non quello del testo

L'ultimo dei refactoring "pesanti" di §14.4 con un handler proprio: la piattaforma non ha nulla di
language-neutral dietro Ctrl+Alt+M. Verificato sui jar della 2026.2: `ExtractMethodHandler` e
`ExtractMethodProcessor` stanno in `intellij.java.impl.refactorings.jar`; nel platform ci sono solo i
duplicate finder (`ExtractMethodHelper`), un `ExtractMethodSettings` e la base del dialogo. `ExtractMethodAction`
chiama `RefactoringSupportProvider.getExtractMethodHandler()`: il nostro `RefactoringActionHandler` è
l'intera funzione.

### Due passi perché il nome arriva in mezzo

`analyze(file, range)` decide tutto ciò che il codice da solo permette — statement interi di una sola
lista o una espressione (`PascalSelections`, condiviso con Introduce Variable), il contenitore, i rifiuti,
il ruolo di ogni variabile, i tipi — e `plan(analysis, name)` prende il nome dal dialogo, lo controlla
contro ciò che è già in scope e produce gli edit. Il dialogo valida in `doValidate` chiamando lo stesso
`plan`: una sola regola per il nome.

### Cosa hanno insegnato i test rossi

- **L'ordine delle occorrenze è quello di valutazione.** `Total := Total + I` ha la scrittura di `Total`
  per prima nel testo, e la prima versione la classificava WRITE-first → locale della nuova routine,
  perdendo il valore in ingresso. La scrittura di un assegnamento ordina alla **fine** dello statement;
  `X[i] := …` legge `X` prima di scriverlo; un argomento passato a un parametro `var` — o a `Inc`,
  `SetLength`, `Val` — è una lettura seguita da una scrittura, perché il chiamato può fare entrambe.
- **Le globali di un `program` non sono parametri.** La nuova routine va prima del `begin` principale e
  vede le variabili del programma come le vedeva il blocco: il test che si aspettava `Show(N: Integer)`
  era sbagliato, `Show;` è giusto. Il criterio è "dichiarata dentro il contenitore": per una routine i
  suoi parametri e locali, per un programma niente.
- **`string` è un tipo nominabile**, ma `simpleType ::= qualifiedName | STRING | FILE` non ha un
  `qualifiedName` per esso: il controllo "si può scrivere in una lista parametri" guarda i figli del
  `typeRef` — nome qualificato o token `STRING`, `specializedType`, `array of` dinamico — e rifiuta
  record/enum/set inline, array statici e puntatori, che FPC non accetta come tipo di parametro.
- **`A, B: Integer`** è un solo `varDecl` di nome `A`: il controllo "usata dopo la selezione" confrontava
  con il primo nome e dichiarava `Total` inutilizzata. Ogni confronto passa per la chiave del nome che
  compare nella selezione, mai per `name`.

### Il perimetro conservativo

Niente control flow: solo ordine di occorrenza e "usata altrove", con un ciclo che racchiude la
selezione a contare ogni uso esterno come successivo. Un `var` dove bastava un valore non costa nulla; il
contrario perde una scrittura. Rifiutati, con il motivo: statement parziale, `Exit`/`Halt`, `Break`/
`Continue` con il ciclo fuori dalla selezione, `goto`/label, `Result` in una function, `inherited`,
selezione dentro `with`, routine annidata, tipo non nominabile, espressione di tipo sconosciuto.

Gate: 939 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## 1.25.0 — Move to another unit: le `uses` come testo, e l'import va dove sta l'uso

L'ultima voce del punto 5. `MoveHandlerDelegate` è la via della piattaforma per F6: `tryToMove` prende in
carico il percorso dall'editor per intero e ritorna `true`, perché `MoveHandler` altrimenti cercherebbe un
contenitore di destinazione con le sue regole (directory, package), che per una unit Pascal non significano
nulla. Il resto è il `BaseRefactoringProcessor` della 1.23.0, con una sola cosa nuova da decidere: **le
`uses`**.

### Perché le `uses` sono edit di testo

`PascalUsesInsertion.addUnit` esiste dalla 1.6 ed è PSI-based (`replace`/`addAfter` di frammenti parsati).
Usarla qui avrebbe significato, sullo stesso file, un edit del Document (il taglio) seguito da un edit del
PSI (la `uses`): due modelli dello stesso testo nello stesso comando, con il commit in mezzo come unico
punto fermo, e una forma degli spazi che nessun test pinna. `PascalMoveToUnit.usesEdit` produce invece un
`PascalTextEdit` — `, Target;` in coda alla clausola esistente, oppure `\nuses\n  Target;` subito dopo la
keyword di sezione — e finisce nella stessa lista bottom-up dei tagli e degli inserimenti. Un documento,
un comando, un undo.

### L'import va dove sta l'uso

Il primo test con un terzo file si aspettava `uses U, Target;` nell'interface del chiamante e ha ricevuto
`uses Target;` nell'implementation: era il test a sbagliare. Un file che nomina il simbolo spostato solo nei
corpi importa il target nell'implementation; solo chi lo nomina nell'interface importa nell'interface. È
l'unico modo per non creare cicli: il grafo delle `uses` di interface è il solo che FPC rifiuta quando si
chiude, e il target che deve importare la sorgente (perché il testo spostato usa un suo tipo esportato) più
una sorgente che importasse il target nell'interface sarebbe esattamente quel ciclo. Quando il ciclo è
inevitabile — la sorgente nomina il simbolo spostato nella **propria** interface — è un conflitto, non una
scrittura.

### Cose scoperte dai test

- `Undo Move to Unit?`: un comando che ha toccato un file non aperto nell'editor chiede conferma all'undo,
  e nei test la domanda è una `RuntimeException`. `TestDialogManager` sta in `com.intellij.openapi.ui`,
  non in `testFramework` come il nome suggerisce.
- Il nome del punto di estensione: `refactoring.moveHandler`, dichiarato in
  `RefactoringLangExtensionPoints.xml` di `intellij.platform.ide.impl.jar`. Un EP sconosciuto è un errore
  fatale del descriptor (regola 12 di §0-bis), quindi il nome è stato letto dal jar prima di scriverlo.
- `Block`, `insertion` e `interfaceAnchor` di `PascalMoveDeclaration` sono passati a `internal` senza
  cambiare: ciò che lascia una sezione e ciò che entra in un'interface sono le stesse due domande della
  1.20.0, con un file diverso per la seconda.

Gate: 951 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build.

## Dopo la 1.25.0 — il contratto anche per Codex

`AGENTS.md` e `.codex/` sono arrivati il 2026-11-01 come copia meccanica di `CLAUDE.md` e di
`.claude/hooks/`, perché Codex legge il primo nome e non il secondo, e registra gli hook da
`.codex/hooks.json`. La prima copia aveva tre righe con una directory `.Codex/` inesistente: un replace
case-insensitive di "claude" aveva colpito anche `.claude/`. Da qui la regola scritta in `CLAUDE.md` §0:
`AGENTS.md` non si edita, si rigenera con un `sed` sulla prima riga, così i due contratti non possono
divergere nel contenuto. Gli script sotto `.codex/hooks/` sono copie byte per byte di quelli di Claude e
fanno fallback a `.` quando `CLAUDE_PROJECT_DIR` manca; `.codex/hooks.json` li invoca con percorsi
assoluti di questa macchina. Nessuna sessione Codex è stata eseguita contro di essi: quando accadrà, le
due cose da controllare sono quei percorsi e la directory di lavoro da cui Codex lancia gli hook.

**Esito, stesso giorno.** I file erano stati generati da Codex per errore, non per una scelta: il
progetto è gestito solo da Claude Code. `AGENTS.md` e `.codex/` sono stati rimossi dal repository e messi
in `.gitignore`, e `CLAUDE.md` e `README.md` sono tornati al testo della 1.25.0. Se un giorno Codex
entrerà davvero in uso, questa sezione dice cosa serve e cosa va controllato.

## 1.26.0 — Direttive condizionali: tre valori, sul lexer, e tre difetti che nessun test vedeva

Prima release delle tre che saldano il debito di correttezza della roadmap: gli stub indicizzano entrambi i
rami di un `{$IFDEF}`. Prima di toccare gli indici serviva un evaluator di cui fidarsi, e leggendo quello
della fase 2 (1.9.x) sono emersi tre difetti che nessuno dei nove test copriva:

1. `{$IF}`, `{$IFOPT}` ed `{$ELSEIF}` erano `OTHER`: non aprivano un frame, ma il loro `{$ELSE}`/`{$ENDIF}`
   chiudeva il frame **esterno**. Dentro un `{$IFDEF A}` tutto ciò che seguiva un `{$IFOPT H+}…{$ENDIF}` veniva
   giudicato come a livello superiore. Il KDoc diceva "un condizionale non riconosciuto lascia attivo tutto ciò
   che segue": vero solo senza frame aperti.
2. `{$DEFINE}` dentro un ramo inattivo di **primo livello** veniva applicato: il guard controllava `suppressed`
   (c'è un ramo morto *più esterno*) e non `active` (questo ramo è morto).
3. Il messaggio dell'annotator diceva `'X' is not defined` anche sotto un `{$IFNDEF X}` e sotto l'`{$ELSE}` di
   un `{$IFDEF}` vero: il contrario della verità.

### Tre valori, due semantiche

La RTL di FPC (`/usr/share/fpcsrc`, misurata: 5772 `IFDEF`, 1854 `IFNDEF`, 673 `IF`, 100 `ELSEIF`, 4 `IFOPT`, 931
simboli distinti) prova simboli che il compilatore definisce per sé (`SYSTEMINLINE`, `FPUNONE`, `FPC_HAS_CPSTRING`)
e simboli che un altro include ha definito prima (`{$define FPC_SYSTEM_HAS_MOVE}` in `rtl/arm/arm.inc`,
`{$ifndef FPC_SYSTEM_HAS_MOVE}` in `rtl/inc/generic.inc`). Un evaluator binario li leggerebbe tutti come non
definiti e, dalla 1.28.0, toglierebbe dagli indici metà della `System`. Da qui `PascalDefineState` — DEFINED,
UNDEFINED, UNKNOWN — con la logica forte di Kleene: `defined(IGNOTO) or defined(LINUX)` resta provatamente vero,
`defined(IGNOTO) and not defined(LINUX)` provatamente falso, e solo un ramo UNDEFINED viene riportato.

Chi decide se un simbolo non nominato è "non definito" o "ignoto" è `PascalConditionalConfiguration.strict`:
nelle unit del progetto i define dell'utente più i predefiniti sono tutta la verità, come per `fpc`; nei file
di libreria e nei frammenti `.inc` (che non conoscono i define del loro includer) si spegne solo ciò che si può
provare — lo stesso principio di `PascalHeritageResolver` (CLAUDE.md 0-bis 13). Decisione presa con l'utente il
2026-11-01, insieme a quella di esporre define e target nella pagina Settings (release successiva). In questa
release la configurazione è ancora quella di prima (i soli define dell'utente, strict): i predefiniti arrivano
con la 1.27.0.

### Sul lexer, non sulla PSI

Il vecchio `inactiveRangesIn` faceva `findChildrenOfType(file, PsiElement)` — una lista di **ogni** elemento del
file — per trovare una manciata di foglie `COMPILER_DIRECTIVE`, a ogni passata di highlighting. Il nuovo lavora
sul testo con `PascalLexerAdapter`, come già `PascalIncludeIndex.includedNamesIn`: una passata lineare, nessuna
allocazione per nodo, e soprattutto **utilizzabile dallo stub builder**, che nella 1.28.0 riceverà un `PsiFile`
copia dell'indexer e non dovrà caricare alberi per decidere cosa stubbare. L'overload su `PsiFile` resta e un
test pinna che restituisce esattamente ciò che restituisce quello sul testo.

### `{$IF}` secondo la RTL

Le forme reali, misurate: `defined(x)`, `not`, `and`, `or`, parentesi, `declared(x)`, `sizeof(x)=n`, confronti con
macro (`(_call_elf = 2)`), `FPC_FULLVERSION >= 30000`. `PascalConditionalExpression` è un parser ricorsivo con
precedenze `or` < `xor` < `and` < `not` < confronto < primario, i numeri decimali ed esadecimali, le macro
numeriche dalla configurazione. `declared`, `sizeof`, `option`, le stringhe e tutto ciò che non legge → UNKNOWN per
l'intera espressione, mai falso: una condizione letta male non deve diventare un ramo grigio e, domani, un ramo
senza stub. `{$IFOPT}` dipende dagli switch del compilatore e apre un frame UNKNOWN: entrambi i rami restano.

Un `{$DEFINE}` sotto un frame UNKNOWN non si applica né si ignora: il simbolo diventa ignoto (`withUnknown`).
`{$MODE X}` definisce `FPC_X` e toglie gli altri simboli di modo, perché 105 file della RTL lo scrivono.

Gate: 50 test nel package `directives` (23 sui rami, 10 sull'espressione, 5 sulla logica, 8 sulle direttive, 4
sull'include); suite completa 981 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build. Nessuna
modifica alla grammatica: `stubVersion` resta 9.

## 1.27.0 — La configurazione condizionale: i simboli del compilatore, la UI, il tracker

Seconda release delle tre. Nessun effetto sugli indici ancora; l'annotator è il primo consumatore della
configurazione completa e la 1.28.0 la darà allo stub builder.

### `fpc -va` è la fonte

Il compilatore stampa `Macro defined: X` per ogni simbolo predefinito: 85 sull'host (3.2.3, linux/x86_64,
objfpc), di cui 48 `FPC_HAS_*`. La tabella di `PascalPredefinedSymbols` è stata **letta** da quell'output, non
ricordata, e un test in `PascalFpcIntegrationTest` (opt-in, `FPC_EXECUTABLE`) la confronta col compilatore
installato in entrambi i modi, in due direzioni: nessun simbolo che fpc definisce può leggersi come non
definito in una unit del progetto, e nessun simbolo della riga dell'host può essere inventato. L'unica
tolleranza è il simbolo di versione a livello di patch (`VER3_2_3` sull'host, `VER3_2_2` nella baseline),
perché la tabella è la baseline 3.2.2 di CLAUDE.md 0-bis 7 e la versione probata non è persistita: un indice
deve essere funzione deterministica dello stato salvato. Il differenziale passa, 7 test su 7.

Gli altri target non sono installati (`-Twin64` manca): le loro righe seguono la guida FPC e la forma della
lista dell'host, e si limitano al nome dell'OS, della CPU, alla dimensione della parola e all'endianness —
ciò su cui la RTL si biforca davvero. Il KDoc lo dichiara.

### Famiglie chiuse

È la risposta alla domanda "come può `{$IFDEF WINDOWS}` essere provatamente falso in un file di libreria, dove
un simbolo non nominato è ignoto?". I simboli vengono in **famiglie chiuse**: ogni simbolo di OS che il target
scelto non definisce, ogni simbolo di CPU che la CPU scelta non definisce, ogni `VERx_y` diverso da quelli della
baseline (un pattern, perché la famiglia è aperta verso l'alto), ogni simbolo di modo diverso da quello scelto
finisce nell'insieme *undefined* della configurazione. `FPC_HAS_*` è definito **per prefisso**: tutte le feature
sono accese su un target desktop e la RTL ci guarda dentro metà della `System`. `PascalConditionalConfiguration`
ha guadagnato le due regole (prefissi definiti, pattern non definiti) accanto ai due insiemi; l'ordine di
precedenza è: definiti, prefissi, non definiti, pattern, poi `strict` decide.

### Un servizio con un tracker

`PascalDefinesSettings` non è più una funzione che rilegge `state.defines`: costruisce le due configurazioni
(strict e lenient) una volta per valore del suo `SimpleModificationTracker`, e `configurationChanged()` è
l'unico modo di dire che qualcosa è cambiato — incrementa il tracker e riavvia il daemon
(`DaemonCodeAnalyzer.restart(Object)`, perché il `restart()` senza argomenti è deprecato). `PascalInactiveRanges`
mette in cache i range per file con dipendenze `file` e `tracker`: editare il file o applicare la pagina Settings
li ricalcola, nient'altro. Il test lo pinna nei due sensi: un cambio di stato non annunciato **non** si vede.

Chi scrive lo stato lo annuncia: `PascalToolchainConfigurable.apply()` (solo se define, target o modo sono
davvero cambiati) e `LazarusImportAction` dopo `applyTo`, che prima mutava `defines`, `targetOs` e `targetCpu`
senza avvisare nessuno — nemmeno `PascalLibraryRoots`, che del target decide le directory della RTL: ora
chiama anche `refresh()`.

### La lettura strict/lenient è una proprietà del file

`configurationFor(virtualFile, text)`: strict se il testo dichiara `unit`/`program`/`library` (primo token non
trivia, dal lexer: `{$mode objfpc}{$H+}` prima dell'header non fa un frammento) **e** il file non sta sotto
una root di `PascalLibraryRoots` (`VfsUtilCore.isAncestor`). Un `.inc` è lenient perché non conosce i define
dell'includer; `rtl/inc/sysh.inc` lo è per entrambe le ragioni. Il test costruisce un albero `fpcsrc` in una
directory temporanea, lo configura come sorgenti e verifica il selettore su un `VirtualFile` reale.

### La pagina Settings

Tre righe in UI DSL v2: Target OS e Target CPU come combo con la voce vuota resa `Host (linux)`
(`SimpleListCellRenderer`), Defines come campo di testo separato da spazi, virgole o punti e virgola (gli utenti
scrivono tutti e tre). Lo stato `targetOs`/`targetCpu`/`defines` esisteva dalla milestone 3 e nessuna schermata lo
esponeva: si impostava solo con l'import Lazarus o a mano in `pascal.xml`.

### Lezione di test: il progetto light è condiviso

`PascalToolchainSettings` è un servizio di progetto e la fixture light riusa il progetto fra i test **e fra le
classi**: i define impostati da un test restavano a quello dopo, e un test è fallito aspettandosi un ramo grigio
che il test precedente aveva acceso. Ogni classe che tocca lo stato ora lo azzera in `setUp` e `tearDown`
(target, define, extra argument, modo, sorgenti) e chiama `configurationChanged()`; `docs/TESTING.md` lo dice.
Seconda lezione, più piccola: `BoundConfigurable.apply()` crea il pannello se non esiste, e una combo riscrive
nella proprietà il suo item selezionato — un valore che non è nella lista diventa stringa vuota.

Gate: 1004 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build; `fpcIntegrationTest` 7/7 con
`/usr/bin/fpc`. Il verifier ha fermato una cosa al primo giro: `SimpleListCellRenderer.create(String, Function)` è "scheduled
for removal", e al secondo giro lo era anche l'overload a `Customizer`. Niente renderer: la voce "host" è un item
della combo con il suo testo (`Host (linux)`) e il binding la traduce in stringa vuota. È il motivo per cui il
verifier gira prima di ogni release e non dopo.

## 1.28.0 — Gli indici onorano la configurazione: il verdetto sta in `shouldCreateStub`, non nel builder

Terza e ultima release del debito di correttezza. Il piano diceva: `PascalStubBuilder` ridefinisce
`skipChildProcessingWhenBuildingStubs(parent, node)` e salta i nodi dentro un range inattivo. Fatto così, i test
degli indici passavano e **i primi caricamenti di un albero fallivano**: `Stub count (4) doesn't match stubbed
node length (6)`. L'errore di CLAUDE.md 0-bis 2, con una causa nuova.

### La spine non passa dal builder

La piattaforma confronta lo stub tree letto dall'indice con la *spine stubbata* dell'AST — l'elenco dei nodi
il cui tipo ha una factory di stub — e la spine la calcola `FileElement`, non il builder: per ogni nodo di tipo
stubbato chiede alla factory `shouldCreateStub(node)` (verificato nel bytecode: i chiamanti sono
`DefaultStubBuilder$StubBuildingWalkingVisitor`, `FileElement$1`, `StubElementUtil`). Un builder che salta da
solo produce un albero di 4 stub per una spine di 6 nodi. Il verdetto è quindi in
`PascalDeclarationStubFactory.shouldCreateStub` — `!PascalInactiveRanges.isInactive(node.psi)` — lo stesso
predicato per l'indice e per la spine; `skipChildProcessingWhenBuildingStubs` resta come **potatura** di un
sottoalbero morto intero (un `classType` spento non viene nemmeno visitato), consistente perché ogni nodo
stubbato dentro un range morto fallisce anche `shouldCreateStub`. È la regola 14 di 0-bis.

### La copia dell'indexer

Lo stub builder riceve un `PsiFile` usa e getta, costruito da `PsiFileFactory.createFileFromText(…, original)`
su una `LightVirtualFile` il cui `originalFile` è il file vero. `PascalDefinesSettings.configurationFor(PsiFile)`
risale a quello per decidere se il file sta sotto le root della RTL; senza, ogni file di libreria sarebbe stato
letto strict e la `System` avrebbe perso le dichiarazioni dietro i suoi simboli interni. Un test costruisce la
copia esattamente come fa l'indexer e verifica che resti lenient.

### Un cambio di configurazione, nell'ordine giusto

`configurationChanged()` fa, nell'ordine: tracker; `requestReindex` su ogni file Pascal enumerato da
`FileTypeIndex.processFiles` (un indice, non una scansione) in una `ReadAction.computeBlocking` — le
`ReadAction.run/compute` sono deprecate in 2026.2, `runBlocking`/`computeBlocking` no; il verifier ha poi
respinto `FileBasedIndex.ensureUpToDate` come `@Internal`, e non serve: la prima query reindicizza da sola;
`FileContentUtilCore.reparseFiles` sugli stessi file, perché gli alberi in memoria erano
legati ai vecchi stub e il test con il file già caricato restituiva ancora la heading del ramo vecchio finché
non li si riparsifica; `dropPsiCaches`; riavvio del daemon. In dumb mode `requestRebuild(StubUpdatingIndex.
INDEX_ID)`. I `PsiFile` tenuti in mano prima del cambio diventano invalidi ("different providers"): è il
comportamento voluto, e il test li rilegge da `PsiManager.findFile`.

### Nel file corrente

Lo stesso predicato nei quattro punti dove la PSI enumera dichiarazioni: `PascalScopes.declarationsDirectlyIn`,
`PascalMembers.declaredMembersOf` (così il percorso PSI e `membersFromStub` concordano, pinnato da un test che
carica l'AST e riconfronta), `PascalImportedSymbols.publicDeclarationsOf` (con il tracker fra le dipendenze delle
tre cache), `PascalIncludes.includeDirectivesIn` (un `{$I}` spento non si segue; il `PascalIncludeIndex`, senza
progetto, registra ancora l'arco: pinnato).

### Cosa resta, e dove

I define dell'includer non entrano nel frammento (lenient lo rende innocuo); la guard delle inspection
sull'assenza resta com'era, e allentarla è la ricompensa visibile di queste tre release — una voce a sé in
ROADMAP. `stubVersion` 10: nessuna modifica a grammatica o formato, ma cambia *quali* nodi hanno uno stub
(la regola della versione 8), quindi la prima apertura reindicizza.

Gate: 1015 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build. Non eseguiti: `corpusTest`
(nessuna modifica al parser), la prova manuale in `runIde` sul progetto dell'utente con `uses SysUtils, Classes`
— la prova vera della lettura lenient sulla RTL, che una fixture light non può fare.

## 1.28.1 — `Ctrl+B` su `IntToStr`: lo scope della ricerca non arrivava ai frammenti

Segnalazione dell'utente subito dopo la 1.28.0, provando proprio la cosa chiesta — Ctrl+B su `IntToStr` con
`uses SysUtils, Classes`: "Cannot find declaration to go to". Il sospetto naturale era la lettura lenient
della RTL appena introdotta. Non era quello: il test d'integrazione sulla RTL reale passava, ma misurava il
**completamento**, che passa da `PascalImportedSymbols.importedDeclarations` (PSI composta con gli include). Un
riferimento passa da `PascalOverloads.candidates` → `resolveAll` → `StubIndex.getElements` con scope
`filesScope(usedUnitVirtualFiles)`: **i soli file delle unit in `uses`**. Lo stub di `IntToStr` sta in
`sysstrh.inc`, due include sotto `sysutils.pp`, cioè in un file fuori da quello scope. Il percorso è invariato
dalla release che compose gli include: il difetto era lì da allora, e nessun test faceva `resolve()` su un nome
dichiarato in un frammento. Ora due lo fanno: uno light con una unit a forma di RTL, uno opt-in sulla RTL vera.

La correzione: `usedUnitVirtualFiles` include la chiusura degli include che partono dall'**interface** di ogni
unit usata, da `PascalIncludes.interfaceIncludesCached` — calcolata sul testo (dalla 1.28.0 `includeDirectivesIn`
lessica, non carica alberi) e in cache sulla unit con dipendenze unit, frammenti e tracker della configurazione.
"Interface" e non "tutti": il primo tentativo con la chiusura intera restituiva anche `sysstr.inc`, il frammento
dei **corpi** incluso dall'implementation di `sysutils.pp`, perché un frammento è `interfaceVisible` per regola e
non sa da quale sezione è incluso. La distinzione si fa alla unit, seguendo solo le `{$i}` prima della parola
`implementation`. Anche il completamento (`publicDeclarationsCached`) usa ora la stessa chiusura; ne beneficia
`PascalHelpers`, che usa lo stesso scope per gli helper indicizzati.

La chiusura "interface" ha fatto cadere un test che passava per il motivo sbagliato: `FileExists` era offerta
dal completamento, ma dal **corpo** in `filutil.inc`. La heading in `filutilh.inc` non era mai stata vista:
quel frammento non parsa oltre `TSearchRec`, dove un campo porta `deprecated 'use TimeStamp instead'`, una hint
directive che la grammatica accetta sulle routine e non sui campi di record; il recupero d'errore inghiotte il
resto del file, `FileExists` compresa. È un gap del parser, annotato in ROADMAP nella coda lunga, e **non**
corretto qui (richiede `Pascal.bnf`, `stubVersion` e i test del parser: una release a sé). Il test chiede ora
`ExtractFileExt`, in `finah.inc`, sia in completamento sia in risoluzione. Nel progetto dell'utente Ctrl+B su
`IntToStr` ora arriva alle tre heading; su `FileExists` ancora no, finché il parser non legge i campi con hint. Settimo caso per la lista
dei sintomi che indicano il sottosistema sbagliato.

### Un guasto della build, non del codice

`PascalIncludes.directIncludes(file)` ha preso un secondo parametro con default, cioè in bytecode è diventata
`directIncludes(PsiFile, Integer)` più `directIncludes$default`. Un test che la chiama ha continuato a fallire con
`NoSuchMethodError: directIncludes(PsiFile)` dopo aver cancellato le classi di test e perfino dopo `gradlew clean`:
`javap` mostrava il main nuovo (tutte le copie: `build/classes`, `build/instrumented`, i jar della sandbox) e il
test compilato contro la firma vecchia. Né `clean` né `--no-build-cache` hanno cambiato il bytecode del test:
l'ha fatto solo `compileTestKotlin --rerun`, dopo il quale la chiamata è diventata `directIncludes$default`. Il
colpevole è quindi la **compilazione incrementale di Kotlin** (daemon e snapshot del classpath), che non ha
visto come cambiamento d'ABI l'aggiunta di un parametro con default a una funzione di un `object`. Era già scritto,
in `docs/TROUBLESHOOTING.md` §28.14, e la seconda volta è costato comunque quattro giri di gate: se un
`NoSuchMethodError` sopravvive a `clean`, non è il codice; `javap` sulle due classi lo dice in trenta secondi, e
`--rerun` sul task di compilazione dei test è la cura.

Gate: 1019 test, 0 failures (con `--no-build-cache`); `verifyPlugin` `Compatible` su entrambe le build;
`PascalRtlIntegrationTest` 3/3 con `FPC_SOURCE_DIR=/usr/share/fpcsrc`.

## 1.29.0 — Hint directives sulle dichiarazioni: un campo di `TSearchRec` costava tutta l'API file di `SysUtils`

Il seguito diretto della 1.28.1. Con lo scope di risoluzione esteso ai frammenti, `Ctrl+B` su `IntToStr` arrivava
a `sysstrh.inc`; su `FileExists` no, e la causa era già scritta in ROADMAP: `filutilh.inc` non parsava oltre
`TSearchRec`, dove il campo `Time : Int64 deprecated 'use TimeStamp instead';` porta una hint directive. La
grammatica le accettava solo sulle routine (dove `routineDirective` legge qualunque identificatore prima del `;`),
non su `const`, `type`, `var` e campi; il recupero d'errore di `memberDecl` inghiottiva il resto del record e,
per via della sezione `type` abbandonata, il resto del frammento: `FileOpen`, `FileExists`, `FileAge`,
`FindFirst` — nessuna heading dell'API file di `SysUtils` esisteva nella PSI.

### La regola

`hintDirective ::= deprecated STRING_LITERAL? | platform | experimental | unimplemented | LIBRARY`, in coda a
`constDecl`, `typeDecl`, `varDecl` e `fieldDecl` prima del `;`, ripetibile (`platform deprecated;` esiste nella
RTL: `faVolumeId`). Quattro parole su cinque sono contestuali (`Platform: Integer;` è un campo chiamato
Platform, e il test lo pinna); `library` è la parola riservata, inequivoca dopo una dichiarazione. Tutte le
forme del fixture compilano con fpc 3.2.3 (solo warning), com'è regola per i test del parser.

### Il nodo è pubblico per un motivo preciso

Il primo tentativo aveva la regola `private`: parsing pulito, cinque test su sei verdi, e `R.Time` non
risolveva più. Con la regola privata i token della direttiva restano figli **diretti** della dichiarazione, e
`PascalNamedElementSupport.nameIdentifierOf` prende come nome il primo `IDENTIFIER` figlio diretto — regola
giusta per `constDecl`/`typeDecl`, dove il nome è nudo, ma in `Time: Int64 platform;` il primo e unico
`IDENTIFIER` diretto era `platform`: il campo si chiamava `platform`, `PascalDeclaredNames.of` diceva
`[Time]`, e i due non concordavano più. Il nodo `hintDirective` pubblico incapsula la parola e chiude il caso;
in più è il punto dove una futura inspection "simbolo deprecato" troverà il messaggio. Il test
`testTheNameOfAHintedDeclarationIsTheDeclaredOne` legge il nome di campo, tipo, costante e variabile con hint:
è la regressione che il parsing pulito da solo non avrebbe visto.

Un dettaglio di test, costato un giro: `fun testX() = assertParsesCleanly(...)` con un helper che **restituisce**
il file non è un test per JUnit 3, che esegue solo i metodi `void`. Il test mancava dal report e nessuno lo
diceva. Corpo a blocco.

### Stub version 11, impronta nuova

Modifica a `Pascal.bnf` → `stubVersion` 10 → 11 (la regola è la regola, 0-bis 2) e nuova
`GRAMMAR_FINGERPRINT` in `PascalStubVersionTest`. La prima apertura dopo l'aggiornamento reindicizza una volta.

### Il secondo ostacolo: un `;` orfano nei record

Con le hint directive accettate, `filutilh.inc` arrivava due righe più in là e si fermava su
`FindHandle : {$ifdef FINDHANDLE_IS_POINTER}Pointer{$else}THandle{$endif};`: le direttive sono trivia
(`docs/GRAMMAR-DESIGN.md`, decisione 2), quindi il parser legge `FindHandle : Pointer THandle ;` e il campo
è irrecuperabile. Il campo, non il file: ma `recordType` era `memberDecl* END`, senza la tolleranza per il
`;` orfano che `classBody` aveva imparato nella 1.10.x. Il recupero di `memberDecl` si fermava su `THandle`,
che diventava una "sezione di visibilità", poi il `;` chiudeva `memberDecl*`, `END` mancava, il record
falliva, e la `type` section dopo di lui era maciullata fino all'`end;` — compresi `private`, i metodi e le
property del record. Ora `recordType ::= … (memberDecl | ';')* END`, come la classe: `filutilh.inc` passa da
cinque errori a cascata a **due**, uno per ciascun `FindHandle`, e da 4 routine a 90, con `FileExists`,
`FileOpen`, `FindFirst` presenti due volte ciascuna (gli overload `UnicodeString`/`RawByteString`).
`PascalRecordRecoveryTest` pinna la forma: un errore solo, sul campo rotto; i campi, i metodi e la routine
dopo il record sopravvivono.

Il residuo è un cluster a sé e non si chiude con una regola: un condizionale **dentro** un costrutto (un tipo,
un'espressione, una lista di parametri) porta entrambi i rami al parser. L'evaluator della 1.26.0 sa quale
ramo è morto; farglielo usare — un range inattivo emesso come un unico token di trivia, o saltato dal
`PsiBuilder` — è una scelta di prodotto (il ramo morto perderebbe la PSI, e con essa structure view e
refactoring su codice spento), scritta in ROADMAP fra le questioni aperte.

### Verifica sulla RTL vera

`PascalRtlIntegrationTest.testFileExistsResolvesIntoFilutilh` (opt-in, `FPC_SOURCE_DIR`): `FileExists('a.pas')`
è poly-variant — due overload sullo stesso numero di argomenti, `UnicodeString` e `RawByteString` — e ogni
target deve stare in `filutilh.inc`. È il test che la 1.28.1 aveva dovuto sostituire con `ExtractFileExt`;
torna, e fallisce da solo se quel frammento smette di nuovo di parsare.

Gate: 1026 test, 0 failures (con `FPC_SOURCE_DIR`, quindi RTL reale 4/4); `verifyPlugin` `Compatible` su
entrambe le build. Corpus (`PASCAL_CORPUS_DIR=/usr/share/fpcsrc`,
7 595 file, 3 057 297 righe): **3 357 file puliti, 44,2 %** (erano 43,5 % alla 1.10.3, l'ultima misura),
**19 734 error element, 6,45 per 1000 righe** (erano 6,2), zero eccezioni, zero file abbandonati.
Il confronto è stato fatto, non supposto: la grammatica precedente (e815364, in un worktree) sullo stesso
albero dà 3 301 file puliti e 18 959 error element. Più file puliti (+56) **e** più error element (+775), e i
due numeri raccontano la stessa cosa: un record che prima veniva abbandonato al primo membro rotto ora viene
letto fino alla fine, e ogni membro che la grammatica non conosce conta un errore invece di sparire nel
recupero. I tre file che salgono di più lo mostrano, con i gap verificati **anche sulla grammatica vecchia**
tramite fixture minime, quindi preesistenti: `keyboard.pp` da 8 a 917 — un record con `st: string[7]` (il
tipo `string[N]` non è nella grammatica) ora si chiude, e la tabella di 298 righe `(char:0;scan:kbAltA;
st:#27'A')` che gli segue, prima inghiottita dal recupero della `type` section, ora viene parsata e ogni riga
inciampa su `#27'A'`, perché la **giustapposizione di literal** (`'a'#13#10'b'`, perfino `#13#10`) non è
supportata; `typinfo.pp` da 7 a 63 e `varianth.inc` da 11 a 59 per i **record varianti** (`case Integer of
0: (…)`), nemmeno loro nella grammatica. Tre facce nuove per la coda lunga, tutte generiche e tutte
economiche: sono in ROADMAP. Il pavimento del corpus (`CLEAN_SHARE_FLOOR`) sale da 0,41 a 0,43.

Un inciampo di strumento, registrato in `docs/TROUBLESHOOTING.md`: in un checkout fresco `./gradlew corpusTest`
da solo fallisce con `ClassNotFoundException: …PascalFileType`, perché il task copia classpath e proprietà da
`test` ma non ne eredita la dipendenza da `prepareTestSandbox`; `./gradlew prepareTestSandbox corpusTest` (o un
`test` qualunque prima) lo risolve. Nel progetto principale non si vede mai, perché `test` è sempre già girato.

## 1.30.0 — Le forme con cui si aprono gli header della RTL, e il muro dietro di esse

Segnalazione del 2026-11-01, dopo la 1.29.0: `Ctrl+B` funziona su `FileExists`, non su `WriteLn`, non sulle
classi e i metodi della libreria standard, non su classi e metodi delle unit dell'utente. Riprodotto in una
fixture con la RTL vera (`rtl/unix/sysutils.pp`, `rtl/unix/classes.pp` e i loro frammenti) e con le unit del
progetto `pascal002`: le unit dell'utente **risolvono** (`TCliente`, `Cliente.LoadFromStream`, `Cliente.Nome`),
`WriteLn` è un builtin senza dichiarazione (per costruzione: `PascalBuiltins`), e la libreria standard no —
`TStream`, `Exception`, `TStringList`, `TFileStream` **non erano nell'indice**. Non per lo scope, stavolta: per
il parser. `sysutilh.inc` si fermava alla riga 41 su `TFilename = type string;`, `classesh.inc` alla 143 su
`TExceptionClass = class of Exception;` e alla 162 su `IFPObserved = Interface [SGUIDObserved]`; e dopo ciascun
errore il recupero risincronizza solo alla parola chiave di sezione successiva, quindi il resto della `type`
section — centinaia di tipi — spariva. In un frammento, peggio: i tipi orfani (`PWordarray = ^TWordArray;`)
vengono letti come *statement* di assegnazione, senza nemmeno un errore.

### Cinque forme, una release

`distinctType ::= TYPE typeRef` (dopo `typeHelperType`, che pinna solo sul suffisso `helper`),
`classOfType ::= CLASS OF typeRef` (prima di `classType`, il cui pin sulla parola chiave altrimenti se lo
prenderebbe), `interfaceGuid ::= '[' (STRING_LITERAL | qualifiedName) ']'` dopo l'eredità. Poi, appena quei tre
passavano, `sysutilh.inc` si fermava alla 45 su `LongRec = packed record case Integer of …` e `classesh.inc`
alla 234 su `public Type TDirection = (…)` dentro `TFPList`: **record varianti** (`variantPart`/`variantBranch`,
annidabili, `()` ammesso, `;` finale opzionale, il tag `Kind:` è un `fieldDecl` grazie a un terminatore in
look-ahead `&(')' | OF)`) e **sezioni `type`/`const` nel corpo di una classe** (`typeSection` riusata;
`constSection` guarda avanti `&(IDENTIFIER ('=' | ':'))` perché `constDecl` pinna sul primo token e `const X = 1;
public` avrebbe preso `public` per una costante). `PascalMembers` vede attraverso i nuovi wrapper, e una costante
o un tipo annidato è un membro: lo stub lo diceva già (ogni stub sotto il `typeDecl` della classe è un membro), ora
la PSI concorda — `TFPList.DefaultCapacity` risolve. `TFPList.TDirection` come **nome di tipo** qualificato no:
passa dal riferimento ai nomi di tipo, che conosce solo qualificatori di unit; in ROADMAP fra i gap di risoluzione.
Fixture compilate con fpc 3.2.3, `stubVersion` 12, impronta nuova. Tutti i test rossi prima, verdi dopo, incluso
`R.Lo`/`S.Depth` che risolvono su campi varianti.

### Il muro

Con le cinque forme, `sysutilh.inc` arriva alla riga 99 e `classesh.inc` alla 459. Lì ci sono
`TByteArray = Array[0..{$ifdef CPU16}32766{$else}32767{$endif}] of Byte;` e
`function QueryInterface({$IFDEF FPC_HAS_CONSTREF}constref{$ELSE}const{$ENDIF} IID: TGUID; out Obj): HResult;`:
condizionali **dentro** un costrutto, entrambi i rami al parser, `[0..32766 32767]` e `constref const IID`.
Nessuna regola li legge. E il recupero non li assorbe: ho esaminato la strada dei predicati di `recoverWhile`
("mangia fino a `IDENTIFIER =`") e si ferma a un bivio senza uscita — un predicato abbastanza largo da digerire i
detriti di un corpo di classe abbandonato (`private FOwnerInterface: IInterface; function QueryInterface …`)
mangia anche le heading di routine che seguono legittimamente una `type` section nell'interface di una unit;
uno stretto lascia i detriti alla sezione esterna, che li scarta fino alla prossima parola chiave. Dietro quei
due punti stanno `Exception` (riga 112), `TStringList`, `TFileStream` e tutti i loro metodi: **è l'unico motivo
rimasto** per cui `Ctrl+B` su di essi non arriva. L'evaluator sa dalla 1.26.0 che `CPU16` è indefinito e che
`FPC_HAS_CONSTREF` è definito; il parser no. Questa è la questione aperta 14 di ROADMAP, con i casi e una
raccomandazione (range inattivi provati → un token di trivia per il lexer del parser), e non va decisa qui.

### Gate

1033 test, 0 failures (RTL reale 4/4); `verifyPlugin` `Compatible` su entrambe le build. Corpus
(`PASCAL_CORPUS_DIR=/usr/share/fpcsrc`, stesso albero della 1.29.0): **3 613 file puliti, 47,6 %** (erano 3 357,
44,2 %), **17 383 error element, 5,69 per 1000 righe** (erano 19 734 e 6,45), zero eccezioni. Spariscono dalla
coda dei peggiori `typinfo.pp`, `varianth.inc`, `sdo_serialization_binary.pas` (record varianti), `ap_config.inc`
(563 → fuori lista), `editors.pas` 167 → 32 e `weditor.pas` 169 → 37. Il pavimento (`CLEAN_SHARE_FLOOR`) sale a
0,46. Un nuovo
ingresso nella coda: `generics.hashes.pas`, 324 error element, prima sotto i 32 — stesso meccanismo della 1.29.0:
i corpi delle classi (sezioni annidate) ora si chiudono e il resto della unit viene letto, e ciò che la
grammatica non conosce conta un errore per riga. Due gap preesistenti, generici ed economici, entrambi in
ROADMAP: la clausola `absolute` (`var K: TBytes absolute AKey;`) e gli operatori C-style `+=`, `-=`
(`{$COPERATORS ON}`).

## 1.31.0 — I rami morti sono trivia per il parser (ADR-0002), e le classi standard risolvono

Tre sì dell'owner il 2026-11-01, mentre provava la 1.30.0: la documentazione sui builtin, la unit `System`
implicita, e "far emettere al lexer del parser i range inattivi come trivia, comportamento identico a Lazarus e
Delphi". Questa release è il terzo, il più grande, perché sblocca il resto.

### Il lexer del parser conosce il file

La piattaforma costruisce il `PsiBuilder` in `ILazyParseableElementType.doParseContents(chameleon, psi)`, un
metodo `protected` e sovrascrivibile (verificato con `javap` sui jar della 262.8665.337, nessuna annotazione), e
`PsiBuilderFactory.createBuilder(project, chameleon, lexer, language, text)` è pubblica. `PascalFileElementType`
ridefinisce il primo per passare al secondo un `PascalConditionalLexer`: un `LexerBase` che avvolge il
`PascalLexerAdapter`, calcola in `start()` i range inattivi del buffer con `PascalConditionalBranches` — lo
stesso evaluator dell'annotator e degli stub — e, quando il token del delegato cade in un range morto, inghiotte
tutti i token fino alla fine del range e ne emette uno solo, `INACTIVE_CODE`, messo nel gruppo dei commenti.
La configurazione è **del file** (`configurationFor(psi.containingFile)`: strict per una unit del progetto,
lenient per libreria e frammenti), letta dal view provider e mai da `file.text`, che dentro il parse
ricorrerebbe. Il lexer di highlighting non cambia: il codice morto resta colorato, con le parentesi accoppiate,
e l'annotator lo ingrigisce sopra. `stubVersion` 13: stesso testo, albero diverso.

I test della 1.28.0 (`PascalConditionalIndexingTest`, undici) sono passati **senza modifiche**: dicevano già
che una dichiarazione morta non esiste né nell'indice né nella risoluzione; ora non esiste nemmeno nell'albero,
e `PascalDeadBranchParsingTest` lo pinna: una foglia per ramo, il ramo vivo parsa, `[0..{$ifdef CPU16}…]` e
`({$IFDEF FPC_HAS_CONSTREF}constref{$ELSE}const{$ENDIF} IID…)` senza errori, un simbolo ignoto in un frammento
tiene entrambi i rami, un cambio di configurazione riparsa.

### Dietro il muro, altri due mattoni e una dichiarazione forward

Con il parser che salta i rami morti, `sysutilh.inc` si fermava sulla **riga 113**: `constructor CreateFmt(const
msg: string; const args: array of const)` — `array of const` non era un tipo (fpc lo rifiuta come dichiarazione
di tipo, lo accetta solo come parametro). E `classesh.inc` sulla 438 di `sysutilh`/1703 di `classesh`: **`class
property`** in `TOSVersion` e `TThread`. Due regole; fixture compilate. Poi `TStringList` risolveva e
`TStringList.Add` no: `TStringList` ha tre dichiarazioni in `classesh.inc`, la prima è la **forward** `TStringList
= class;`, e ogni ricerca per nome prendeva la prima in ordine di file — un tipo senza corpo, zero membri.
`PascalForwardDeclarations.preferComplete` scarta le dichiarazioni senza corpo ovunque i nomi vengono cercati
(`PascalScopes.resolve`, `PascalImportedSymbols.resolve`, `PascalOverloads.candidates`); dallo stub, perché
`declaresBodyOf` ora richiede l'`end` di una classe, quindi `declaresBody` è falso per una forward e
`PascalClassGraph` non la elenca più come classe a sé.

### Due artefatti di Grammar-Kit, pagati

**`recoverWhile` trasforma un backtrack in un errore.** Una regola con `recoverWhile` che fallisce senza pin
non torna indietro: viene chiusa con errore e il recupero parte. Dentro una sezione `type` annidata in una
classe, `public` veniva così letto come nome di tipo e segnalato — corpo parsato, ma con errori spuri in
`TThread` e `TOSVersion`. La guardia `!visibilityWord` davanti a `typeDecl` e `constDecl` lo esclude. E fpc
conferma che dopo una sezione `type` annidata un identificatore è una dichiarazione (`"=" expected`), quindi
`typeDecl` può pinnare sul **nome**: `TFoo` ancora da completare era una regola fallita che chiudeva la sezione e
perdeva tutto ciò che seguiva; ora è una dichiarazione rotta, e `TBar = Integer;` sotto di lei vive. Il corpo di
`typeDecl` e `constDecl` è una sottoregola a sé, così un `=` mancante chiude la dichiarazione al nome invece di
leggere il nome successivo come tipo o valore.

**L'errore riportato è il più lontano, non la causa.** Quando un corpo di classe fallisce nel suo insieme,
Grammar-Kit riporta l'errore nel punto più avanzato raggiunto da *qualunque* alternativa: le prime sonde su
`classesh.inc` indicavano `private` e `class var` mentre la causa era `class property` trenta righe sotto. Il
metodo che ha funzionato: fixture minime dei costrutti sospetti, compilate con fpc, una alla volta.

### Due gap nuovi, scritti e non chiusi

`rtl/unix/classes.pp` ha `implementation uses …;` e poi `initialization` senza dichiarazioni in mezzo (gli
include sono trivia): due errori spuri a `initialization`, innocui per gli indici. E `D: TFPList.TDirection`, un
tipo annidato usato come nome di tipo qualificato, non risolve. Entrambi in ROADMAP.

### Gate

1044 test, 0 failures (RTL reale 5/5: `Exception`, `TStringList`, `TFileStream`, `TStringList.Add`,
`FileExists`, `IntToStr`); `verifyPlugin` `Compatible` su entrambe le build. Corpus (`PASCAL_CORPUS_DIR=/usr/share/fpcsrc`):
**3 907 file puliti, 51,4 %** (erano 3 613, 47,6 %: +294), ma **30 671 error element, 10,03 per 1000 righe**
(erano 17 383 e 5,69). I due numeri non si contraddicono: `typeDecl` ora pinna sul nome, quindi un file fuori
ambito — i binding Objective-Pascal di `cocoaint` (`NSAlert = objcclass external;`, 813 errori in
`DefinedClassesAppKit.pas`), gli header C tradotti a metà di `httpd13` (`#define`) — prima veniva abbandonato in
un solo error element alla prima dichiarazione sconosciuta e ora viene letto dichiarazione per dichiarazione, due
errori per riga. Verificato sui quattro file che salgono di più: zero foglie morte in `DefinedClassesAppKit.pas`,
quindi non è il lexer condizionale; sono costrutti fuori ambito o gap preesistenti (`#13#10'…'` in `strtxt.inc`,
`TProc = procedure; cdecl;` in `gdbint.pp`, aggiunto alle facce in ROADMAP). La quota di file puliti è la
metrica; la densità misura quanto del resto viene guardato. Pavimento a 0,50.

Un test della 1.26.0 pinnava il contratto opposto ("il ramo inattivo resta PSI raggiungibile"): riscritto, per
decisione, come "una foglia, nessuno statement dentro".

## 1.32.0 — La unit `System` implicita: `TObject` esiste

Secondo sì dell'owner (2026-11-01). Finora nessun file importava `System`, quindi `TObject`, `TClass`, `Halt`,
`ParamStr` non esistevano, e `.Free`, `.Create`, `.ClassName` su qualunque classe erano "Cannot find
declaration" — probabilmente la segnalazione "classi e metodi delle unit che ho scritto" della 1.30.0, visto che
le classi dell'utente risolvevano e i loro metodi ereditati da `TObject` no.

### Le unit implicite

`PascalImplicitUnits.namesFor` → `System` sempre, `ObjPas` in `objfpc`/`delphi` (il mode del progetto);
`PascalImportedSymbols.usedUnitFiles` le appende **dopo** le unit esplicite, com'è l'ordine del compilatore,
scartando il file stesso (in `system.pp` `System` non è implicita). Risolte dall'indice delle unit come una
voce di `uses`: con `/usr/share/fpcsrc` configurato, `System` è `rtl/linux/system.pp` e `TObject` sta due
include sotto, `sysunixh.inc` → `systemh.inc` → `objpash.inc` (`rtl/unix` e `rtl/inc` sono root). Senza sorgenti
FPC non cambia nulla.

### L'antenato implicito, su entrambe le vie

Una classe senza clausola di eredità discende da `TObject`. Sulla via PSI (`inheritedMembers`) basta vedere
`kind == CLASS` e nessuna base. Sulla via degli stub no: lo stub di un `typeDecl` non diceva se è una classe o
un record, e dare `.Free` a un record sarebbe sbagliato. La regola 13 di CLAUDE.md ("il kind non è nello
stub") riguarda la *classificazione degli antenati*, che richiede risoluzione; il kind del tipo stesso si legge
dal suo corpo senza risolvere nulla (§11.5). Lo stub porta quindi un campo `kind` (class/object/interface/record/
unknown): formato cambiato, `stubVersion` 14, un parametro in più nelle sette factory.

Il primo tentativo cercava `TObject` con `PascalScopes.resolve(context, "TObject")` dal punto del riferimento:
`StackOverflowError` in `PascalVisibilityAndWithTest`, perché dentro un `with` lo scope inietta i membri
dell'espressione, che richiede i membri, che richiede `TObject`… `TObject` si prende invece dalla unit `System`
stessa (`PascalImplicitUnits.implicitTObject`: dichiarazioni pubbliche della unit, `preferComplete` sulla
forward `TObject = class;` di `objpash.inc`), e i suoi membri passano da `membersOf`, non dal corpo — che su uno
stub non è caricato. Il secondo tentativo, con `namedTypeOf(...).body`, dava liste vuote esattamente per questo.

### Le forme di `system.pp`

Per leggere l'interface della unit: `string[N]` (la faccia 2 della coda lunga) e `AnsiString(CP_UTF8)` come
suffissi di `simpleType`; `property cmdline: PChar read get_cmdline;` a livello di unit (`propertyDecl` fra le
`declaration`, `PROPERTY` fra i `declarationStart`); le direttive fra parentesi quadre `[public, alias:'…'];`.
Fixture compilata con fpc; `[internproc]` e `alias` nell'interface fpc li rifiuta, la grammatica li tollera.

### Gate

1049 test, 0 failures (RTL reale 6/6, compresi `O.Free`, `TMine.Create`, `M.ClassName` → `objpash.inc`);
`verifyPlugin` `Compatible` su entrambe le build. Corpus (`PASCAL_CORPUS_DIR=/usr/share/fpcsrc`): **4 012 file puliti,
52,8 %** (erano 3 907, 51,4 %), 29 743 error element, 9,73 per 1000 righe (erano 30 671 e 10,03): `string[N]`, le
property globali e le direttive fra quadre sono forme comuni nei package. Pavimento a 0,52.

## 1.33.0 — Quick Documentation sui builtin

Terzo sì dell'owner. `WriteLn`, `Length`, `Inc`, `Exit`, `Integer`, `MaxInt`: nessuna dichiarazione da nessuna
parte, `Ctrl+B` non può andare, e la risposta giusta è `Ctrl+Q`. Il provider PSI esistente riceve l'elemento
risolto e per un builtin non ne ha; `PascalBuiltinDocumentationTargetProvider` implementa invece
`DocumentationTargetProvider`, che riceve file e offset: identificatore sotto il caret, nome in `PascalBuiltins`,
riferimento che **non** risolve → un `DocumentationTarget` con il testo di `PascalBuiltinDocumentation`. La
condizione "non risolve" è quella che conta: con i sorgenti FPC configurati `Abs`, `Pi`, `TObject` sono
dichiarazioni vere (dalla 1.32.0) e vince il loro testo. API verificata con `javap` a livello di classe
(`@OverrideOnly`; `@Internal` solo su `EP_NAME`, che non si usa) e registrata dal descriptor.

Il testo: firma, descrizione e un rigo "dichiarato dal compilatore, senza una unit", per ogni voce di
`PascalBuiltins` (tipi, routine, costanti, `Result`/`Self`), secondo il manuale di riferimento FPC per
`objfpc`; `testEveryBuiltinIsDocumented` tiene allineate le due tabelle. Nessun FPC eseguito, nessuna rete.

### Gate

1052 test, 0 failures; `verifyPlugin` `Compatible` su entrambe le build. Non eseguito: `corpusTest`
(nessuna modifica al parser).

## 1.34.0 — Il popup dei membri sul punto, con la scheda accanto

Segnalazione dell'owner provando la 1.33.0: in `UEntitaArchivio.pas` riga 39, dopo `Stream.`, nessun popup;
voleva tutti i membri accessibili, con i parametri, e la scheda di documentazione accanto alla voce
selezionata, come Ctrl+Q la mostra per `WriteLn`.

Riprodotto con i suoi file e la RTL vera: `completeBasic()` su `Stream.` dava **63 voci** corrette — la
risoluzione non era in discussione. I difetti erano tre, tutti in `completion/`.

### Il punto non apriva niente, e la storia diceva il contrario

Il `PascalTypedHandler` reagiva solo a `(`. Il suo KDoc, e questa stessa HISTORY (1.11.x), sostenevano che "la
piattaforma apre già il popup dopo un punto": `javap -c` su `CompletionAutoPopupHandler` dice che scatta su
`Character.isLetterOrDigit` e `_`, e `TypedHandler` non contiene alcun `autoPopupMemberLookup`. Il test
end-to-end di allora passava — e passa ancora, nel harness, anche senza il nostro handler — attraverso un
altro handler che una impostazione può spegnere; nell'IDE dell'owner il popup non c'era. Ora lo schedula il
plugin: `AutoPopupController.scheduleAutoPopup(editor, CompletionType.BASIC, condition)`, l'overload
pubblico (solo `@RequiresEdt`, verificato con `javap -v -p`), non `autoPopupMemberLookup`, deprecato in
entrambe le forme. La condizione è `PascalMemberDot.isMemberDot`: il leaf prima del caret è `DOT` e quello
prima ancora è `IDENTIFIER`, `)`, `]` o `^`; `3.`, `0..3` (`DOTDOT`), `end.`, commenti e stringhe restano
muti. `PascalDotAutoPopupTest` lo prova con `CompletionAutoPopupTester`, fuori dall'EDT come i test della
piattaforma (`runInDispatchThread = false`, `runTestRunnable` avvolto in `runWithAutoPopupEnabled`).

### Nessuna scheda, perché il lookup non sapeva da dove veniva

`addMembers` e `addScopeDeclarations` costruivano i lookup con `LookupElementBuilder.create(name: String)`:
`psiElement` nullo, e la scheda di documentazione accanto al popup legge proprio quello, attraverso lo stesso
`PsiDocumentationTargetProvider` di Ctrl+Q. Ora un'unica `lookupFor(declaration, name)` fa
`create(declaration, name)`, aggiunge l'icona (`PascalStructureIcons`, le stesse della structure view, con
`Parameter` in più), il testo di coda con i parametri, il **tipo dichiarato** per campi, proprietà, variabili e
parametri (`Int64`, non `field`) e l'insert handler `()` solo quando la routine ha parametri — prima lo avevano
solo gli scope lookup. Per i builtin nel popup servirebbe `LookupElementDocumentationTargetProvider`:
`@Experimental` a livello di classe, non si usa; limite scritto nel CHANGELOG.

### Gate

1062 test, 0 failures (RTL reale 7/7: il popup su un vero `TStream` offre `WriteDWord` con i parametri e
`psiElement` in `classesh.inc`, `Position` di tipo `Int64`, `Free` da `objpash.inc`); `verifyPlugin`
`Compatible` su entrambe le build. Non eseguito: `corpusTest` (nessuna modifica al parser).

## 1.35.0 — Dopo il metodo scelto, i parametri attesi

Provando la 1.34.0: scelto `WriteDWord` dal popup, l'owner si aspettava che "il completamento proseguisse
ricordando il tipo di ogni variabile attesa", come in Java. Sono due cose, e mancavano entrambe a metà.

**Parameter Info non si apriva dopo l'inserimento.** Il typed handler lo chiede quando l'utente *digita* `(`;
l'insert handler di `lookupFor` scriveva `()` e spostava il caret dentro senza chiedere niente — nessun
carattere digitato, nessun handler. Una riga, la stessa che fa Java nel suo insert handler:
`AutoPopupController.autoPopupParameterInfo(editor, declaration)` (pubblica, già usata dal typed handler), solo
nel ramo che scrive le parentesi. Il popup resta soggetto all'impostazione *Show parameter name hints*. Non è
osservabile in un test light: la richiesta passa da un alarm e da una finestra di hint, e l'unico modo di
attenderla (`waitForDelayedActions`) è `@TestOnly` e `@Internal`. Il test pinna ciò che il plugin calcola —
che `PascalParameterInfoHandler` ha una risposta esattamente nel punto in cui l'inserimento lascia il caret,
`T.Describe(|)`, e sulla RTL vera `procedure WriteDWord(d : Cardinal)` — e la richiesta si verifica a mano.

**Il tipo atteso in posizione di argomento.** `PascalExpectedType` conosceva l'assegnamento e l'inizializzatore
e dichiarava di non tentare la posizione di argomento "perché richiede la risoluzione degli overload su una
lista a metà". Non la richiede: si chiede a **ogni** candidato (gli stessi del Parameter Info, chiamate
qualificate comprese — `candidateRoutines` resa `internal`) il tipo del parametro alla posizione del caret
(`ParameterInfoUtils.getCurrentParameterIndex`, virgole a profondità zero; `A, B: Integer` conta due posizioni,
come conta il chiamante) e si risponde solo se tutti concordano. Overload che dissentono → null, ordine
ordinario: classificare per rumore è peggio che non classificare, e il ranking non è mai un filtro (§13.1
livello 5). Cinque test, due dei quali guardie (erano verdi anche prima: l'ordine alfabetico coincideva).

Un inciampo di strumento, annotato perché costa un giro: uno script di patch con più `assert` scrive i file
che precedono l'asserzione fallita e non quelli che la seguono; il test "rosso" che resta rosso dopo
l'implementazione può voler dire che l'implementazione non è mai arrivata sul disco. Prima `grep`, poi ragionare.

### Gate

1068 test, 0 failures (RTL reale 7/7); `verifyPlugin` `Compatible` su entrambe le build. Non eseguito:
`corpusTest` (parser invariato).

## 1.36.0 — La coda lunga del parser: cinque facce dal corpus

Le facce annotate in ROADMAP durante le release 1.29.0–1.32.0, chiuse insieme perché condividono il metodo: un
fixture che le contiene tutte, compilato con fpc 3.2.3 prima di scrivere una regola; test rossi; misura sul corpus.

- **Literal giustapposti** (`'Hello'#13#10'World'`, `#27'['`): `literal ::= … | (STRING_LITERAL |
  CHAR_CODE_LITERAL)+`. Era il costo di `strtxt.inc` e delle 298 righe di `keyboard.pp`.
- **`absolute` e le direttive di variabile** (`cvar; public name '_FPC_X';`): `absoluteClause` e
  `variableDirective`, **pubbliche** — il primo tentativo privato ha ridato il nome `absolute` alla variabile,
  la stessa trappola della 1.29.0 (`nameIdentifierOf` prende il primo IDENTIFIER figlio diretto). La parola di
  direttiva vale solo se il token dopo non è `:` o `,`: `public: Integer;` resta una variabile.
- **`+=` `-=` `*=` `/=`**: quattro token nuovi nel lexer, prima degli operatori a un carattere;
  `assignmentOperator` in `assignmentOrCall`. Tre consumatori leggevano `PascalTypes.ASSIGN` per decidere "è un
  assegnamento" — formatter, `PascalDataFlow`, `PascalExpectedType` — e ora leggono
  `PascalTokenSets.ASSIGNMENT_OPERATORS`: un set, un posto solo.
- **Calling convention dopo un tipo procedurale** (`TCallback = procedure(Buf: PChar); cdecl;`): coda opzionale di
  `typeDeclBody`, accettata solo per una parola della tabella delle convenzioni **seguita da `;`**
  (`callingConventionWord` in `PascalParserUtil`), così `Register = …` resta una dichiarazione di tipo.
- **`implementation uses …; initialization`**: il dump della PSI mostrava l'error element *dentro* la
  `USES_CLAUSE`. Grammar-Kit esegue il `recoverWhile` dopo la regola anche quando è riuscita, e `usesRecover`
  non elencava `INITIALIZATION`/`FINALIZATION`: la sezione veniva mangiata come detrito della clausola `uses`.
  Due parole nel predicato.

### Il primo corpus e la trappola chiusa alla radice

Il primo giro di corpus di questa release: 61,5 % puliti, ma `cupsdyn.pp` entrava nella coda con 424 errori.
Due cose: le **variabili procedurali** con la convenzione dopo il `;` (`cupsLangFlush: procedure; cdecl;`,
centinaia di righe — stessa coda opzionale di `typeDeclBody`, ora un nodo `callingConvention` condiviso) e gli
**enum con valori assegnati tramite `:=`** (`CUPS_MSG_HTTP_BASE := 200`, che fpc accetta accanto a `=`).

E la trappola dei nomi, per la terza volta: `Hook: procedure(X: Integer); cdecl;` si chiamava `cdecl`, perché
`<<callingConventionWord>>` lasciava il token come figlio diretto del `varDecl` e `nameIdentifierOf` prendeva il
primo IDENTIFIER diretto. Oltre al nodo pubblico, questa volta è stata chiusa alla radice: `nameIdentifierOf`
guarda **prima** l'`identifierList`, quando c'è, e solo poi un IDENTIFIER diretto — che è il nome solo per le
dichiarazioni senza lista (`constDecl`, `typeDecl`, `enumMember`). Nessun test di nome, rename o structure
view è cambiato.

`stubVersion` 15, impronta nuova.

### Gate

1074 test, 0 failures (RTL reale 7/7); `verifyPlugin` `Compatible` su entrambe le build. Corpus
(`PASCAL_CORPUS_DIR=/usr/share/fpcsrc`): **4 742 file puliti, 62,4 %** (erano 4 012, 52,8 % alla 1.32.0: +730
file, il salto più grande di una singola release), **18 878 error element, 6,17 per 1000 righe** (erano 29 743 e
9,73). In coda restano file fuori ambito per specifica: `jidctasm.pas` (assembler inline, 1 090), i binding
Objective-Pascal di `cocoaint`, l'RTL Amiga/MorphOS, gli header C di `httpd13`. Pavimento a 0,61.

## 1.37.0 — Il debugger, prima fetta: GDB/MI su Linux (ADR-0003)

### Perché adesso, e perché così

L'owner ha scelto il debugger dalla roadmap con una motivazione precisa: *vedere l'esecuzione passo per passo e
capire dove ci sono errori che non sono bug* — programmi che compilano e girano ma fanno la cosa sbagliata. Non
i crash: breakpoint, step e lettura dei valori, prima di tutto. Tre decisioni prese con lui il 2026-11-02:
fetta minima prima (i criteri di accettazione di §19.6 più la console del programma) e poi fette settimanali;
numerazione 1.37.0, 1.38.0, … con la 2.0.0 quando §19.3 è completo; *step into* solo nel codice del progetto,
come Lazarus di default.

### Prima del codice: tre sessioni scriptate con gdb vero

Il metodo della skill: riprodurre prima di ragionare. Un `demo.pas` compilato con `fpc -g -gw3 -O-` e
tre script MI su GDB 18.1 (scratchpad, non versionati) hanno detto tutto ciò che il piano poi assume:

- GDB legge il DWARF 3 di fpc in modalità Pascal: `*stopped` con `frame={func,file,fullname,line}`, `$main` per
  il programma, i metodi con argomento `this`; `-break-insert -f` su una riga senza codice **sposta** il
  breakpoint e lo dice in `bkpt.line` (30 → 37); `exit-code` è in **ottale** (`Halt(10)` → `"012"`).
- I locali con `--simple-values`: `LONGINT`, `DOUBLE`, `BOOLEAN`, `ANSISTRING` stampata come
  `0x491088 'Rex\000'` (indirizzo, testo, terminatore), `SHORTSTRING` come `'short'`, array dinamici
  `{10, 20, 30}`, record `{X = 3, Y = 4}`, oggetti come puntatori con il tipo (`TANIMAL`); e i nomi inventati
  dal compilatore: `$highVALUES`, `$result`, l'alias maiuscolo con il nome della funzione (`SUM` accanto a
  `RESULT`). Le espressioni sono case-insensitive; proprietà (`List.Count`) e intrinseci (`Length`) non esistono.
- Lo step da codice utente finisce nei helper della RTL (`fpc_pushexceptaddr`, `fpc_setjmp`,
  `fpc_dynarray_high`) con `fullname` `/builddir/...` inesistente su disco; con `skip -rfu ^fpc_` lo step da
  `WriteLn(Dog.Describe, …)` entra in `Describe`.
- **La console.** Con gdb su pipe lo stdout del programma è bufferizzato a blocchi e il suo stdin è il canale
  MI: le righe `tick …` non arrivavano mai. Con una pty creata da noi e `-inferior-tty-set /dev/pts/N` prima di
  `-exec-run`: righe in diretta, e `ReadLn` legge ciò che si scrive sul master (`Name? ` → `Hi Francesco`).
  Nessun orfano dopo `-gdb-exit` con `confirm off`.
- Disciplina MI: un comando alla volta; mentre il programma gira passano solo `-exec-interrupt`, `-break-*`,
  `-gdb-exit`; `--frame` richiede `--thread`.

### L'API, e la trappola dell'attributo

Tutto ciò che serve sta in `intellij.platform.debugger.jar`, parte di `com.intellij.modules.platform`: nessun
nuovo `<depends>`. La verifica con `javap` sui membri usati ha dato pulite le classi e ha elencato i membri
`Internal`/`Experimental` da non toccare (`docs/VERIFICATION.md` §4). Ma il primo passaggio ha dato pulito
`XDebuggerManager.startSession(env, starter)`, che è **deprecato**: `@Deprecated` di Java è un attributo
(`Deprecated: true`), non un'annotazione `ApiStatus`, e il grep cercava solo quelle. L'ha trovato l'agente di
pianificazione rileggendo la classe; il percorso corrente è `newSessionBuilder(starter).environment(env)
.startSession()`. E la lezione si è ripetuta nello stesso giorno: il verifier ha segnalato l'override di
`XBreakpointType.getEditorsProvider()` senza argomenti come *scheduled for removal* — l'overload giusto è
`getEditorsProvider(breakpoint, project)`. Regola 5 di `CLAUDE.md` e Recipe 7 della skill ora dicono di leggere
anche l'attributo.

### Cosa è stato costruito

- `run/PascalProgramBuild`: il passo di build estratto da `PascalCommandLineState` e condiviso con il
  debugger; `PascalBuildRequest.debugInfo` aggiunge `-g -gw3 -O-` **dopo** gli extra arguments (in fpc vince
  l'ultimo flag: un progetto con `-O2` deve comunque mostrare ogni locale).
- `debugger/mi`: `MiValue` (const, tuple, list), `MiRecord`, `MiParser` a discesa ricorsiva, mai un'eccezione.
  Una sottigliezza: dopo l'unescape il testo di una AnsiString contiene ancora `\000` letterale (GDB lo stampa e MI
  lo escapa); lo toglie il cleaner, non il parser.
- `debugger/gdb`: `GdbClient` (un thread "Pascal GDB", coda FIFO, un comando in volo, token, `^error` →
  `GdbException`, `exit()` con `-gdb-exit` e `destroyProcess` di riserva dopo 3 s), `GdbStartup` (la lista
  ordinata di avvio, usata dal launcher e dal test di integrazione), i modelli (`GdbStopEvent` con `exit-code`
  in ottale, `GdbBreakpoint` con `pending` e `locations`), `PascalGdbValues` (pulizia e filtro),
  `PascalStepPolicy` (file assente su disco o fuori dai root → `-exec-finish`, al più 8 volte),
  `PascalInferiorTty` (holder `/bin/sh -c 'tty; exec sleep 2147483647'` sotto `PtyCommandLine`; la piattaforma
  controlla `isStartNotified` prima di `startNotify`, verificato nel bytecode di `ExecutionManagerImpl`),
  `GdbExecutable` (impostazione, poi PATH).
- `debugger/` (layer E): `PascalDebugRunner` (solo Debug su `PascalRunConfiguration`; non esegue lo stato, che
  farebbe partire il programma), `PascalDebugLauncher` (pty, gdb, i 12 comandi di avvio, sotto modal progress su
  IO, con un relay per gli eventi prima che il processo esista), `PascalDebugProcess` (un comando per azione,
  un contesto per stop, finish-out dopo uno step fuori progetto, uscita del programma in console e
  `session.stop()`), `PascalBreakpointHandler` (`-break-insert -f`, retry per basename se `pending`, tooltip
  "Set at line N" se spostato), `PascalExecutionStack`/`PascalStackFrame` (`--thread`/`--frame`, nessuna
  selezione in gdb), `PascalValue` (stringa/numero/testo con tipo), `PascalDebugEvaluator`,
  `PascalDebuggerEditorsProvider`, `PascalLineBreakpointType`. Campo *GDB executable* nella pagina Free Pascal.

### Test

Rossi prima, poi verdi: `PascalCommandLineBuilderTest` e `PascalProgramBuildTest` (i flag dopo `-O2`, nessuna
attesa su EDT), `MiParserTest` (17 forme registrate), `GdbModelsTest`, `PascalGdbValuesTest`,
`PascalStepPolicyTest`, `GdbClientTest` contro `FakeGdb` (un `ProcessHandler` che rigioca trascrizioni:
prompt, ordine, token, errore, `*stopped`, morte di gdb, chunk spezzati), `PascalInferiorTtyTest` (fallisce se
`/dev/ptmx` esiste e la pty no), `PascalLineBreakpointTypeTest` e `PascalDebugRunnerTest` (ottenuti dalla
piattaforma, non costruiti), `PascalDebuggerEditorsProviderTest`, `GdbExecutableTest`. Opt-in,
`PascalGdbIntegrationTest` con gdb e fpc veri: breakpoint colpito alla riga chiesta, step che entra in `Sum`
e non nella RTL, `$highVALUES` presente e filtrato, finish a `$main`, `greeting` → `Hello`, `Halt(10)` → 10,
`-exec-interrupt` → `SIGINT`, nessun processo del programma dopo `exit()`. Due trappole note ripagate nel
giro: `NoSuchMethodError` da compilazione incrementale (`compileTestKotlin --rerun`, §28.14) e un fixture
`program halt;` che scontra con la procedura `Halt`.

Cosa non copre nessun test light, e resta al `runIde` dell'owner: le icone nel gutter e il tooltip della
riga spostata; Debug dalla toolbar che compila con i flag e si ferma; step dai pulsanti; click sui frame;
l'albero Variables (stringa, numero, record, oggetto con tipo); Pause in un loop; toggle dei breakpoint
mentre gira; console con `WriteLn` in diretta e `ReadLn` che riceve (eco una volta sola: altrimenti
`withConsoleMode`); uscita del programma con la riga di exit code e il tab che finisce; Stop mentre gira
senza `demo` in `pgrep`; gdb assente → balloon con il nome dell'impostazione; Run to Cursor → avviso.

### Gate

1146 test, 0 failures (RTL reale 7/7; integrazione gdb 3/3 con `GDB_EXECUTABLE`); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`, senza righe di API deprecate dopo la correzione di
`getEditorsProvider`. Corpus non eseguito: grammatica invariata.

## 1.38.0 — Evaluate che capisce il Pascal: proprietà, getter, chiamate rifiutate

### La segnalazione

Primo giorno di uso del debugger: "Il debugger funziona". Poi: su `IntToStr(Anagrafica.IdAnagrafica)` sia
*Evaluate expression* sia *Add to Watches* rispondono "Type TAnagrafica has no component named IdAnagrafica".
Riprodotto con un fixture in tre minuti (`prop.pas`, scratchpad): il messaggio è di GDB, verbatim, e la
causa è più precisa del limite dichiarato nel CHANGELOG della 1.37.0.

- Le proprietà **lette da un campo** (`property Legs read FLegs`) funzionano: FPC le emette nel DWARF e GDB
  le legge (`Dog.Legs` → 4, `Dog.Name` → `Rex`).
- Le proprietà **lette da un getter** non esistono per GDB: è il caso di tutte le `published` di
  `TAnagrafica`, `read GetIdAnagrafica`. Ma GDB vede il metodo come funzione libera con l'oggetto per primo
  argomento, e sa chiamarla: `GetId(Dog)` → 70, `GetId(Dog) + 1` → 71 (`info functions GETID`:
  `function GetId(TAnimal) : INT64`).
- **Chiamare una funzione che restituisce una stringa fa crashare il programma** dentro GDB: `IntToStr(3)` e
  un getter `: String` muoiono in `fpc_ansistr_setlength` con `S=0x3`, perché GDB passa gli argomenti secondo
  l'ABI C e non sa del parametro nascosto del risultato. E con il default di GDB "remains in the frame where
  the signal was received" la sessione resta dentro la chiamata morta. Con `set unwind-on-signal on` la
  chiamata diventa un `^error` e il programma è ripristinato: verificato che `next` e `continue` proseguono e
  l'output è giusto. Nella 1.37.0 quel flag mancava: una Evaluate sbagliata poteva rompere la sessione.

Tre scelte con l'owner: fetta subito (non aspettare i valori strutturati), rete di sicurezza inclusa, i
valori strutturati slittano alla 1.39.0.

### Cosa fa la 1.38.0

`debugger/PascalDebugExpressions` riscrive l'espressione con la PSI prima di mandarla a GDB. L'espressione
viene parsata dal parser del plugin dentro un programma fittizio (`program dbg; begin X := (<expr>); end.`) —
mai chirurgia di stringhe — e i nomi vengono risolti dalla posizione del frame nel file vero
(`PascalScopes.resolve` dall'elemento alla riga corrente), così locali, `Self` e le unit in `uses` sono
quelle che l'utente vede. Poi, catena per catena (`a.b.c(args)[i]^` è un solo `POSTFIX_EXPR` piatto):

- `Obj.Prop` con `read FCampo`, o con un getter il cui corpo è esattamente `Result := FCampo` (o
  `Self.FCampo`) → `Obj.FCampo`, qualunque sia il tipo, stringhe e record inclusi: nessuna chiamata;
- `Obj.Prop` con un getter con logica e risultato scalare → `GETTER(Obj)`; un metodo con risultato scalare,
  con o senza parentesi → `METODO(Obj, args)`;
- getter o funzione con risultato gestito (stringa, record, array, set, variant, extended) → **rifiuto** con il
  motivo; per una chiamata vengono offerti gli argomenti riscritti, e l'evaluator mostra il valore del primo
  con il motivo accanto (`IntToStr(Anagrafica.IdAnagrafica)` → il valore di `Anagrafica.FIdAnagrafica`);
- `Self` → `this`; ciò che la PSI non risolve passa invariato, GDB è l'autorità su ciò che sa.

L'evaluator gira su un thread di pool con `ReadAction.computeBlocking` (la piattaforma può chiamare
`evaluate` dall'EDT; né la lettura PSI né il giro a GDB vanno lì). All'avvio di GDB si aggiungono
`unwind-on-signal on` e `style enabled off` (i messaggi `^error` arrivavano con i codici colore ANSI del
terminale, letti in un balloon).

### Due difetti trovati sotto, uno per layer

**Layer B.** Il primo giro del riscrittore trovava 5 membri alla prima `membersOf` e **zero** alla seconda,
sullo stesso tipo. `namedTypeOf` risponde dallo stub con `Named(body = null)` finché il file non è caricato;
la prima camminata carica l'AST, dopo di che `membersFromStub` non risponde più (un elemento caricato non ha
stub) e il percorso PSI non aveva un body da leggere. Qualunque feature che tenga un `Named` attraverso quel
momento ne soffriva. Correzione in `PascalMembers.membersOf`: `liveBodyOf(type)` rilegge il body dalla
dichiarazione quando lo stub non risponde, senza parse aggiuntivi (l'AST c'è già, altrimenti lo stub avrebbe
risposto). Test di regressione `PascalMembersAfterLoadTest`.

**Build.** La nuova riga di avvio non arrivava mai a gdb nel test di integrazione, anche dopo
`compileTestKotlin --rerun` e `--rerun-tasks` sui jar. Il jar era nuovo; la classe vecchia stava in
`build/instrumented/instrumentCode`, che il classpath di `test` catturato a configurazione elenca **prima**
di `build/classes` — e `test` lo riceve riscritto dal plugin della piattaforma durante la build, i task
opt-in no. È la causa vera anche del `NoSuchMethodError` della 1.36.0/1.37.0 attribuito alla compilazione
incrementale (§28.14): `--rerun` ricostruiva il jar per caso. Correzione: le classi del progetto per prime
nel classpath di `fpcIntegrationTest` e `corpusTest` (§28.14-bis).

### Test

`PascalDebugExpressionsTest` (13, con la unit dell'utente come fixture: getter banale → campo, anche con
`Self.`, anche per un record; `read FCampo` → campo; getter con logica scalare → chiamata; stringa con logica
→ rifiuto; `IntToStr(...)` → rifiuto con l'argomento riscritto; metodo scalare con e senza parentesi;
metodo stringa → rifiuto; nomi e operatori invariati; non risolto invariato; `Elenco[0].Prop` tipizzato
dall'array; `Self.Size` in un metodo → `this.FSize`; senza contesto tutto invariato), `PascalMembersAfterLoadTest`,
`PascalGdbIntegrationTest` esteso (`LegCount(Dog) + 1` → 5; `IntToStr(3)` → errore con "restored", stack
intatto). Trappole del giro: Grammar-Kit collassa i wrapper (`expr`, `primaryExpr`): la parentesi contiene
direttamente il `POSTFIX_EXPR`, e `getChildren(null)` include gli spazi bianchi — i due motivi per cui il
riscrittore all'inizio non entrava mai in una catena. Un test sonda `Zz*` con `DebugUtil.psiToString`, letto
dall'XML, ha chiuso entrambi in un giro.

Manuale (owner): la riga 177 di `pascal003.pas` — `IntToStr(Anagrafica.IdAnagrafica)` in Evaluate mostra il
valore con la nota; `Anagrafica.IdAnagrafica` e `Anagrafica.RagioneSociale` nei watch; un getter con logica.

### Gate

1160 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 10/10 con fpc e gdb veri); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`, nessuna riga di API deprecate. Corpus non eseguito: grammatica
invariata. Manuale: il `runIde` dell'owner sulla riga 177 di `pascal003.pas`.

## 1.38.1 — La nota dopo il valore, non prima

Owner, stesso giorno: `IntToStr(Anagrafica.IdAnagrafica)` dà il valore giusto, "ma scrive anche, prima di
mostrarlo: {IntToStr returns string, which the debugger cannot call: …}". La nota stava nello slot del tipo
di `XRegularValuePresentation`, che la piattaforma stampa tra graffe **davanti** al valore. Ora è una
`XValuePresentation` propria: valore con il renderer giusto (stringa, numero, testo) e poi
`renderComment` in grigio, con un messaggio accorciato — `= Anagrafica.FIdAnagrafica; IntToStr not called:
its String result cannot come back from a call made by GDB`. Nessun cambiamento di logica; test
`PascalDebugExpressionsTest` invariato (il rifiuto e l'argomento sono gli stessi), verifica manuale
dell'owner sulla stessa riga.


## 1.39.0 — Valori strutturati, globali, nomi del sorgente

### Il buco trovato misurando

Pianificando i figli di record e classi, la prima misura ha mostrato altro: in `$main`
`-stack-list-variables --thread 1 --frame 0 --simple-values` risponde `variables=[]`. Le variabili di un
`program` sono globali, e GDB elenca solo i locali: la vista Variables nel corpo del programma — dove
l'owner debugga `pascal003.pas` — era vuota, e nessuno l'aveva detto perché Evaluate funzionava. Entrato in
questa fetta come gruppo *Globals*, letto dalla PSI (le `varSection` di primo livello del file del frame,
programma o unit, rami morti esclusi), espanso da solo quando non ci sono locali.

### Gli oggetti variabile, misurati (`agg.pas`, `s7.txt`, `s8.txt`)

`-var-create --thread T --frame L - * expr` dà `numchild`, `value`, `type`; i figli come varobj esistono
**solo dopo** aver elencato il padre, con nomi case-sensitive (`var7.TBase`); `-var-delete` cancella anche i
figli. Record `{...}`; classe come puntatore con numchild (e `0x0` con cinque figli vuoti per `nil`);
l'antenato come figlio chiamato come il suo tipo (`exp="TBase"`, `type="TBase"`, `value="{...}"`), i cui
campi si raggiungono dall'oggetto stesso (`Dog.BaseId`); puntatore a record con i campi auto-dereferenziati
(`PP.X` e `PP^.X` valgono entrambi); puntatore generico con un figlio `*expr`; array `[3]` con tipo
`array [0..2] of LONGINT` e figli `exp="0".."2"`, statici con i bounds veri (`[1..3]`); stringa con un figlio
fittizio `*Greeting` (`CHAR`); set `[clRed]` senza figli. E `List.FLIST^` — un `TStringItemList`,
`array[0..MaxInt]` — con `numchild="134217728"`: `-var-list-children` anche con un range ha lasciato gdb
senza più risposte. Da qui le tre scelte: un varobj vive una domanda (create, listing, delete) e ogni nodo
porta la propria espressione (`Dog.Pos`, `Numbers[1]`), così niente stato fra uno stop e l'altro; antenati
appiattiti ricorsivamente; array mai elencati, elementi generati per indice a pagine di cento con
`tooManyChildren(rest) { pagina successiva }`.

### Cosa è stato costruito

- `debugger/gdb/GdbValues` (layer D): `describe`, `fields` (appiattimento, `*expr` → `expr^`), `elements`
  (indici dai bounds del tipo o da numchild, aritmetica sui bounds — il primo `drop/take` su un `IntRange`
  da 134 M ha dato `OutOfMemoryError` nel test, che è esattamente ciò per cui il test esiste), `-var-delete`
  anche dopo un errore. `PascalGdbValues.Shape` (`shapeOf`, `summary`, `expands`).
- `PascalValue` riscritto: nome, espressione, tipo, valore grezzo, `numChildren` noto o no; una foglia
  arrivata con il valore (`--simple-values`, figli scalari) non costa nulla; il resto si descrive quando
  viene mostrato (una `-var-create`), record e array con il riassunto di `-data-evaluate-expression`
  (`{X = 3, Y = 4}`, troncato da gdb con `print elements 200`).
- `PascalFrameContexts` (ancora alla riga del frame, spostata qui dall'evaluator; nomi dei locali dalla
  routine che contiene l'ancora: parametri, `var`, `Result`; globali del file) e `PascalGlobalsGroup`
  (`XValueGroup`, `addBottomGroup`). `PascalStackFrame.computeChildren` su thread di pool con
  `ReadAction.computeBlocking`, come l'evaluator; il risultato di Evaluate porta l'espressione riscritta ed è
  espandibile.

### Test

`GdbValuesTest` (8, con `FakeGdb`: create/delete, campi con espressioni, antenati appiattiti su due livelli,
puntatori, elementi per indice, l'array da 134 M che non deve mai essere elencato — il fake risponde
`^error` a qualunque `-var-list-children` —, delete dopo errore), `PascalGdbValuesTest` (+2: forme e
riassunti di ogni valore misurato), `PascalFrameContextsTest` (4: nomi dei locali, globali di programma e
unit, ramo morto), `PascalGdbIntegrationTest` esteso (record, oggetto con `TObject` appiattito, array per
indice, `$main` senza locali). Manuale (owner): Globals in `pascal003.pas` con `Anagrafica` espandibile fino a
`FRagioneSociale`; un array con "N more"; Evaluate di `Anagrafica` espandibile; nomi dei locali in un metodo.

### Gate

1174 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 10/10 con fpc e gdb veri); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`, nessuna riga di API deprecate. Corpus non eseguito: grammatica
invariata. Manuale: il `runIde` dell'owner.

### Il push rifiutato, e la regola saltata

Il primo push della 1.39.0 è stato respinto da GitHub: `git add -A` aveva messo nel commit
`java_pid474884.hprof`, 3,7 GB, il dump della heap che la JVM dei test scrive su `OutOfMemoryError` — quello
dell'`IntRange` da 134 M materializzato, risolto ore prima e dimenticato sul disco nella radice del progetto.
Il passo 6 del protocollo (`CLAUDE.md` §0.2: ispezionare il diff) era stato saltato per fretta, e il file non
era in `.gitignore`. Corretto con `git rm --cached` e un `--amend`, `*.hprof` ignorato; il blob resta nello
store locale finché `git gc` non lo pota. Due righe nella skill: `git status --short` prima di `git add -A`,
sempre; e un OOM nei test lascia un dump di gigabyte nella radice, da cancellare subito.

## 1.39.1 — La ShortString che la 1.39.0 mostrava come `{...}`

Owner, subito dopo la 1.39.0: "Il risultato è peggiorato. Ora vedo `Anagrafica.CAP = "{...}"`". Riprodotto in
tre minuti: `UAnagrafica.pas` ha `{$mode objfpc}{$M+}` **senza** `{$H+}`, quindi `String` è una ShortString.
Per `-var-create` una ShortString è un aggregato (`numchild="2"`, `value="{...}"`, `type="SHORTSTRING"`) e
`String[3]` è `array [1..2] of CHAR` con `value="[2]"`, mentre `-data-evaluate-expression` stampa `'20100'` e
`'MI'`. La 1.39.0 presentava dal varobj e chiedeva il testo valutato solo a record e array; la 1.38.x passava
sempre dalla valutazione, e per questo funzionava. Correzione in `PascalGdbValues`: forma `STRING` anche per
gli array di `CHAR`; `needsEvaluation` vera per RECORD, ARRAY e per una STRING il cui valore del varobj non è
un letterale; `summary(STRING)` preferisce il testo valutato; `isSettledLeaf` — l'unica regola, usata sia per
la presentazione sia per i figli elencati — non considera "settled" una ShortString arrivata come `{...}`.
Test: `PascalGdbValuesTest.aShortStringIsAStringThatNeedsEvaluating`, fixture di integrazione con una
`ShortString` globale. Lezione per i fixture: un `program` di test con `{$H+}` nasconde ogni differenza fra
`String` e `AnsiString`; il progetto dell'owner non ce l'ha. Il fixture del riscrittore (1.38.0) ha `{$H+}`:
lì non conta, perché si riscrive testo.

### Gate

Nel primo giro della suite completa `GdbValuesTest.fieldsOfARecordCarryTheirOwnExpressions` è fallito una
volta su una corsa: `fields()` completava la risposta e *poi* accodava `-var-delete`, e l'asserzione
sull'ultimo comando lo trovava o no. Ora la risposta si completa dopo che la cancellazione è stata
inviata (`thenCompose` sul future della delete, rilanciando il `CompletionException` dello stadio e non un
involucro di involucro, che `get()` spacchetta di un livello solo). Tre giri verdi del test, poi la suite.

1175 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 10/10 con fpc e gdb veri); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`. Corpus non eseguito: grammatica invariata.

## 1.40.0 — Set Value sugli scalari, e il marker del breakpoint sulla riga vera

Misurato prima (`agg.pas`, `s10.txt`): `-var-assign var1 30` scrive e risponde `value="30"`, su campi
(`Dog.Legs`), elementi (`Numbers[1]`), enum (`clRed`), espressioni (`1+1`); `-gdb-set var P.Y=44` risponde
`^done` e **non fa nulla** (sintassi C in modalità Pascal), mentre `-data-evaluate-expression "P.Y := 45"`
assegna; una stringa (`'bye'`) fallisce sul quoting MI e comunque un'AnsiString ha il reference counting
dietro: le stringhe, i record, gli array e gli oggetti non offrono *Set Value*. Quindi `GdbValues.assign`
(create, `-var-assign`, delete, con il `CompletionException` dello stadio rilanciato come nella 1.39.1) e
`PascalValue.getModifier()` solo per la forma SCALAR, con il valore corrente come testo iniziale; dopo
l'assegnazione il nodo aggiorna il proprio `info` e `valueModified()` fa ridisegnare.

Il marker: la piattaforma non ha un "set line" (`XLineBreakpoint` espone `getLine` soltanto), e
`findBreakpointAtLine` è deprecato; `addLineBreakpoint(type, url, line, properties)`, `removeBreakpoint` e
`getBreakpoints(Class)` sono puliti. Lo spostamento è rimozione più aggiunta sotto `WriteAction.run` in
`invokeLater`, con `isEnabled` e `suspendPolicy` copiati; la piattaforma de-registra il vecchio (`-break-delete`)
e registra il nuovo, che gdb verifica sulla riga chiesta: una mossa sola. Se sulla riga c'è già un breakpoint
del plugin, il vecchio viene solo rimosso. La chiave `debug.breakpoint.moved` non serve più.

Test: `GdbValuesTest` (+2: assegnazione con i tre comandi nell'ordine; rifiuto con delete), integrazione
(`P.X := 30`, `Numbers[1] := 99`, `P` riletto). Lo spostamento del marker è codice di piattaforma su EDT:
manuale (owner), con un breakpoint su una riga di `var` e uno su una riga vuota prima del `begin`.

### Gate

1177 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 10/10 con fpc e gdb veri); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`. Corpus non eseguito: grammatica invariata.

## 1.40.1 — La console del debug non mostrava `WriteLn`

Owner, provando la 1.40.0 su `pascal003.pas`: nella finestra Console del debug non compaiono le righe di
`WriteLn`. Riprodurre prima di ragionare, in tre passi, ciascuno con un test che resta:

1. la pty regge con `startup-with-shell off` (rischio 5 del piano 1.37.0, mai misurato: ora sì, `ptyspike2.py`,
   156 byte in entrambi i casi);
2. ciò che un processo scrive sul device arriva ai listener dell'handler dell'holder
   (`PascalInferiorTtyTest`, scrittura con `sh -c "echo … > /dev/pts/N"`);
3. il launcher intero, UI esclusa — `PascalDebugLauncher.launch` più `-exec-run` — consegna le righe del
   programma al `consoleHandler` (`PascalDebugLauncherTest`, opt-in con fpc e gdb, platform perché l'holder è un
   `KillableProcessHandler`).

Tutti verdi: il difetto era nella UI. Nel bytecode della 2026.2 `XDebugProcess.createConsole()` crea la
`ConsoleView` con `TextConsoleBuilderFactory` e basta; `XDebugSessionImpl.init` aggiunge un listener
all'handler solo per la terminazione; gli unici chiamanti di `attachToProcess` nei cinque jar del debugger
sono il dialogo *Attach to Process*. La console del tab non ascoltava nessun handler: ciò che l'holder
emetteva finiva nel vuoto, e il canale di input era morto allo stesso modo. Correzione:
`PascalDebugProcess.createConsole()` → `PascalDebugConsole.create(project, processHandler, workingDirectory)`,
che attacca e aggiunge `PascalConsoleFilter` (posizioni fpc cliccabili in un errore a runtime).
`PascalDebugConsoleTest` lo pinna con un `FakeGdb` come handler e il testo letto da `ConsoleViewImpl` (il cui
editor esiste solo dopo `component`). Nessun avviso nel log dell'IDE in tutto questo: una console che non
ascolta non logga niente.

### Gate

1179 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 10/10 e i due test opt-in di piattaforma con fpc e gdb
veri); `verifyPlugin` `Compatible` su `262.8665.337` e `262.11879.100`. Corpus non eseguito: grammatica invariata.

## 1.40.2 — L'avviso di gdb come prima riga della console

Owner, su 1.40.1: funziona anche `ReadLn`, ma la Console apre con
`&"warning: GDB: Failed to set controlling terminal: Operazione non permessa\n"`. La forma MI dice da dove
viene: non dal canale MI (il parser l'avrebbe classificata log stream) ma dal **terminale del programma** —
il figlio che gdb biforca per avviare il programma prova `TIOCSCTTY` sulla pty, fallisce con EPERM perché la pty
è già terminale di controllo della sessione dell'holder (pty4j fa `setsid` + `TIOCSCTTY` nel figlio), e scrive
l'avviso sullo stdout già rediretto, cioè sul master che la console legge.

Riprodotto in python con un holder reso controllante a mano (`ctty.py`): avviso presente; con `exec setsid
sleep …` sparisce — ma `setsid` si biforca e `sh` esce, e il process handler dell'holder vedrebbe la fine del
processo, cioè la fine della sessione. La via senza processi in più: `PtyCommandLine.withConsoleMode(true)`,
con cui l'holder non prende la pty come terminale di controllo e gdb la prende. Verificato per mutazione nel
test del launcher: con la modalità spenta l'asserzione sull'avviso è rossa con il testo esatto dell'owner, con
quella accesa è verde, l'output scorre e — aggiunto al test — un `ReadLn` riceve ciò che si scrive
sull'input dell'handler (`Got typed by the console`). Il rischio 4 del piano 1.37.0 ("eco doppia →
`withConsoleMode(false)`") si è rovesciato: la console della piattaforma mostra da sé ciò che si digita.

### Gate

1179 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 10/10 e i due test opt-in di piattaforma con fpc e gdb
veri); `verifyPlugin` `Compatible` su `262.8665.337` e `262.11879.100`. Corpus non eseguito: grammatica invariata.

## 1.41.0 — Condizioni sui breakpoint, log e temporanei, Run to Cursor

### Misurato (`cond.pas`, `s11.txt`–`s13.txt`)

`-break-condition N I = 3`, `(I > 5) and (Dog.Legs = 4)`, `I >= 8 or I = 2`, `not (I < 10)`: gdb valuta la
sintassi Pascal e si ferma ai valori giusti; `nosuch = 1` è rifiutata all'impostazione. Ma **le stringhe no**:
`S = 'ab'` è "Unmatched single quote" (anche dentro la c-string MI: è il lexer Pascal di gdb, non MI),
`A = "xy"` chiede `malloc` nel programma, `S = "ab"` su una ShortString è "Invalid cast", e una condizione che
fallisce a runtime **fa fermare** gdb (stop a I=2 con `Dog.Name = "Rex"`). `A[1] = 'x'` (un char) va.
`-break-insert -t` sparisce dopo lo stop; `-break-after N 2` funziona ma la piattaforma non ha un campo per
il conteggio: fuori. `-exec-until` si ferma anche quando il frame ritorna: Run to Cursor è un temporaneo più
`-exec-continue`.

### Cosa è stato costruito

- `debugger/gdb/PascalDebugConditions` (layer D, puro): `needsPluginSide` (un letterale di ≥ 2 caratteri o
  vuoto); `evaluate(condition, evaluate)` con una grammatica minima — `or`, `and`, `not`, parentesi, un confronto
  `=`/`<>` con un letterale stringa da un lato deciso sul testo che gdb stampa (`cleanString`), tutto il resto
  delegato intero e letto come `true`/`false`; `and`/`or` in corto circuito; un `^error` → `Verdict(false, msg)`.
  Sette test con una "gdb" a mappa.
- `PascalBreakpointHandler` riscritto: `Registration(number, pluginCondition, logExpression)`; la registrazione
  riscrive condizione e log expression con la PSI (`ReadAction.computeBlocking` su pool, ancora alla posizione del
  breakpoint) e inserisce `-break-insert [-t] -f`; la condizione senza stringhe va a gdb con `-break-condition`
  (un `^error` → breakpoint invalido con il motivo, e `-break-delete`); con stringhe resta nel plugin. Le
  registrazioni in volo sono future: `sessionInitialized` aspetta `whenRegistered()` (≤ 10 s) prima di
  `-exec-run`, perché la riscrittura è asincrona e il primo hit non deve mancare. Lo spostamento del marker
  copia anche condizione, log, "temporary".
- `PascalDebugProcess`: sull'hit, `conditionHolds` (plugin) → `resume` se falsa; un errore di valutazione viene
  riportato una volta per breakpoint e poi si ferma comunque; `logValue` per "Evaluate and log" passato a
  `breakpointReached`; `runToPosition` = `-break-insert -t -f` + `-exec-continue` (lo stop senza registrazione
  è `positionReached`, già dalla 1.37.0).

### Test

`PascalDebugConditionsTest` (7), `PascalDebugExpressionsTest` (+1: il letterale passa invariato accanto alla
proprietà riscritta), `PascalGdbIntegrationTest` esteso (condizione numerica su gdb nel ciclo di `Sum` che ferma
a `I = 1`; `Values[0] = 10`, `Greeting = 'Hello'` vera e `(Greeting = 'x') or (Dog.Name <> 'Rex')` falsa decise dal
plugin su gdb vero; temporaneo assente da `-break-list` dopo lo stop). Un errore mio nel giro: il blocco delle
condizioni era stato inserito dopo il `-exec-finish`, quando `Sum` era già tornata — il breakpoint nel ciclo
non poteva più colpire e il programma usciva; rifatto a mano con gdb in un minuto e spostato dentro `Sum`.
Manuale (owner): condizione numerica in un ciclo; con stringa su `Anagrafica.RagioneSociale`; "Evaluate and
log" con suspend none; Run to Cursor su una riga più avanti e in un'altra routine; "Remove once hit".

### Gate

1187 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 10/10 e i due test opt-in di piattaforma con fpc e gdb
veri); `verifyPlugin` `Compatible` su `262.8665.337` e `262.11879.100`. Corpus non eseguito: grammatica invariata.

## 1.41.1 — Le routine delle altre unit: `Stream.Position` in una condizione

Owner, su 1.41.0: `Anagrafica.CAP = '52010'` funziona; `Stream.Position + 2 = Stream.Size` e anche
`Stream.Position = 3` no. Riprodotto con `TMemoryStream`: `Position` è `TStream.GetPosition`, con logica
(`Seek(0, soCurrent)`), e il riscrittore la trasformava in `GetPosition(Stream)`; gdb: "No symbol GetPosition
in current context", mentre `info functions ^GetPosition$` la elenca (`../unix/classes.pp`). Una routine di
un'altra compilation unit non si risolve per nome dal frame corrente in modalità Pascal. Quindi la
1.38.0 funzionava solo per i getter con logica del programma principale (`LegCount(Dog)` nel test di
integrazione): quelli di `UAnagrafica` sono tutti banali, e l'owner non se n'era accorto.

### Misurato (`strm.pas`, `xu.pas`, `s15.txt`–`s18.txt`)

`CLASSES.GETPOSITION`, `classes::…`, `"classes.pp"::…` no; in **modalità C** (`-gdb-set language c`)
`'classes.pp'::GETPOSITION(Stream)` → 1, `'uthing.pas'::GetDoubled(T)` → 42, `'uthing.pas'::Twice(20)` → 40,
`'streams.inc'::GETPOSITION(Stream)` → 1 ma **`'classesh.inc'::`** (l'include che *dichiara*) → "No symbol
classesh.inc": vale il file della unit che dichiara, `PascalIncludes.declaringUnit`. Il case del simbolo conta
in C (`GETDOUBLED` no, `GetDoubled` sì) e `set case-sensitive off` lo rende indifferente; `T.FCount` con il
punto su un puntatore a oggetto funziona anche in C; `language auto` riporta il Pascal (`T.FCount + 1 = 22`
→ `true`). Il nome mangled `'CLASSES$_$TSTREAM_$__$$_GETPOSITION$$INT64'(Stream)` funziona anch'esso in C, ma il
file scope è più leggibile e non dipende dallo schema di mangling.

### Disegno: due fasi

La modalità C non può valutare il testo Pascal (`=` è `==`), quindi ogni chiamata esterna viene valutata da
sola: il riscrittore (`PascalDebugExpressions`) la sostituisce con un segnaposto `__extN` e registra
`'unit.pp'::Name(args)` (`Result.Gdb.externalCalls`); `GdbEvaluation.substitute` manda **un batch atomico**
(`-gdb-set language c`, le chiamate, `-gdb-set language auto`: `GdbClient.sendBatch`, una voce di coda con più
comandi, nessun altro comando in mezzo, gli errori non interrompono il batch così `language auto` arriva
sempre), sostituisce i valori (esadecimali in decimale: il Pascal di gdb non legge `0x…`) e il testo Pascal
va a `-data-evaluate-expression` come prima. Una condizione con chiamate esterne è del plugin a ogni hit
(`needsPluginSide` oppure `externalCalls` non vuota); la routine dello stesso file resta `Name(args)`.
`case-sensitive off` all'avvio.

### Test

`GdbEvaluationTest` (4: bracket atomico e sostituzione, nessun esterno → una sola valutazione, errore con
ripristino della lingua, esadecimali), `GdbClientTest` (+2: un batch non è interfogliato — il comando inviato
nel mezzo aspetta la parentesi —, un errore non ferma il batch), `PascalDebugExpressionsTest` (getter di
un'altra unit → segnaposto con `'UAnagrafica.pas'::GetDoubled(Anagrafica)`; routine dello stesso file →
`Twice(N)` piano; metodi scalari idem), `PascalGdbIntegrationTest` (+1: unit `uthing` più programma; il nome
piano fallisce, il bracket valuta `(__ext0 = 42) and (__ext1 + 1 = __ext2)` con `GetDoubled`, `GetPosition`,
`GetSize` → `true`; il Pascal è intatto dopo). Manuale (owner): la riga 153 di `pascal003.pas` con
`Stream.Position = 3` e `Stream.Position + 2 = Stream.Size`; Evaluate di `Stream.Position`.

### Gate

1195 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 11/11 e i due test opt-in di piattaforma con fpc e gdb
veri); `verifyPlugin` `Compatible` su `262.8665.337` e `262.11879.100`. Corpus non eseguito: grammatica invariata.

## 1.41.2 — Le routine della RTL non si chiamano

Owner, su 1.41.1: `Stream.Position = 3` e `Stream.Position + 2 = Stream.Size` "non funzionano". Il
riscrittore produceva il testo giusto anche con la RTL vera (`'classes.pp'::GetPosition(Stream)`, verificato in
un test con `classesh.inc` e `classes.pp` montati). La misura su un **`TFileStream`** (`fstrm.pas`, `s19.txt`,
`s20.txt`) ha chiuso la questione in un'altra direzione: `GetPosition` risponde 1409057 e `GetSize` 4788248
(attesi 0 e 10); `FileSeek(Stream.FHandle, 0, 1)` chiamata direttamente dà lo stesso 1409057; `info
functions` mostra `FILESEEK(LONGINT, LONGINT, LONGINT)` — il DWARF della RTL installata descrive come LONGINT i
parametri `Int64` — e gdb passa alla `lseek` argomenti sbagliati. Dopo la chiamata il ciclo `while
Stream.Position < Stream.Size` termina al primo `continue`: la posizione del file è stata spostata. Sul
`TMemoryStream` funzionava perché `Seek` è aritmetica pura.

Una chiamata dal debugger che corrompe il programma è il peggiore degli esiti. Politica: una routine di un
**file di libreria** (`ProjectFileIndex.isInLibrary`) non viene mai chiamata — rifiuto con il motivo e il nome
della unit —; le routine delle unit del progetto, compilate con `-gw3` del plugin e con un DWARF corretto
(`'uthing.pas'::GetDoubled(T)` → 42, `Twice(20)` → 40 misurati), restano chiamabili come nella 1.41.1. Il
getter banale (`Result := FCampo`) resta sostituito dal campo anche nella RTL. Test:
`PascalDebugExpressionsTest.testAGetterWithLogicInALibraryUnitIsRefused` con una libreria aggiunta al modulo
(`PsiTestUtil.addLibrary`) e una unit che imita `TStream`. Limite dichiarato: `Position` e `Size` di uno stream
su file non si leggono nel debugger.

### Gate

1196 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 11/11 e i due test opt-in di piattaforma con fpc e gdb
veri); `verifyPlugin` `Compatible` su `262.8665.337` e `262.11879.100`. Corpus non eseguito: grammatica invariata.


## 1.41.3 — Le condizioni numeriche erano assegnamenti

Owner, su 1.41.2: `Pos := Stream.Position` dentro il ciclo, breakpoint sulla riga successiva con condizione
`Pos = 3`: "Resta Pos = 3 settato per ogni record del ciclo e il breakpoint viene attivato per ogni elemento del
ciclo". Il sintomo indicava la parentesi in modalità C della 1.41.1 — in C `=` assegna — e la prima
riproduzione (`posdemo.pas`, `s21`) sembrava confermarlo: dopo la parentesi ogni stop leggeva `Pos` = 3. Era il
sottosistema sbagliato, per l'undicesima volta: la parentesi era presente in ogni run "rotta" finché una
matrice a un fattore per volta (`s22`–`s26`) non l'ha tolta. Misure, GDB 18.1, condizioni registrate **prima
di `-exec-run`** come fa il plugin:

| linguaggio di gdb | `Pos = 3` | `N = 5` | `Pos <> 3` | `(N > 1) and (Pos = 4)` |
|---|---|---|---|---|
| `auto` (default, 1.41.0–1.41.2) | ferma a ogni giro, `Pos` forzato a 3 | idem, `N` forzato a 5 | non ferma mai | non ferma mai |
| `pascal` (manuale) | uno stop, N = 3 | uno stop, Pos = 5 | — | uno stop, N = 4 |

`-break-condition` accetta tutte e quattro in entrambi i modi. La chiave è `s27`: prima del run `show language`
risponde `auto; currently c` — il linguaggio iniziale di gdb in modalità auto è quello del simbolo `main`, che
in un eseguibile fpc è il codice di avvio della RTL, senza debug info Pascal — e diventa `currently pascal` solo
al primo stop. Il meccanismo interno non è stato letto nei sorgenti di gdb; l'ipotesi coerente con tutte le
misure è che le condizioni vengano ri-analizzate all'avvio dell'inferior (nuovo objfile → `breakpoint_re_set`)
nel linguaggio corrente, che in auto è C: `=` diventa assegnamento, `<>` e `and` errori di sintassi che
disabilitano la location. Due fatti certi: una condizione registrata **da fermi** in un frame Pascal era
corretta anche sotto auto (il test d'integrazione, vedi sotto), e un `-gdb-set language pascal` dato **dopo** la
registrazione non ripara nulla (`s25`).

Conseguenza: ogni condizione lato GDB con `=` consegnata dalla 1.41.0 era un assegnamento. `I = 1` era `I :=
1`, vera al primo giro — e al primo giro `I` legge 1, per cui il test d'integrazione della 1.41.0 (condizione
impostata da fermi dentro `Sum`, con il linguaggio già pascal, e asserzione sul solo `I`) era verde due volte
per coincidenza: non replicava l'ordine dei comandi del plugin e asseriva un testimone che la semantica
sbagliata produce ugualmente. Le condizioni con stringa e quelle con un getter di un'altra unit erano decise
dal plugin, e giuste.

Fix: `-gdb-set language pascal` (modo manuale, `required`) in `GdbStartup`, prima del caricamento del programma e
quindi di ogni `-break-condition`; `GdbEvaluation` chiude la parentesi C su `pascal`, non su `auto`. Il
"Warning: the current language does not match this frame" che gdb stampa in modo manuale quando si seleziona
un frame C va nel flusso console `~`, loggato a debug e mai mostrato.

### Test

`GdbStartupTest` (la riga c'è, è required, precede `-file-exec-and-symbols`); `GdbEvaluationTest` aggiornato sui
due punti in cui attendeva `auto`; `PascalGdbIntegrationTest` registra la condizione `I = 1` **prima del run**,
come il plugin, e asserisce `Result = 10` allo stop — il testimone che un assegnamento al primo giro non può
produrre. Mutation check con `--rerun` (`fpcIntegrationTest` senza `--rerun` riusa il risultato e dice BUILD
SUCCESSFUL in 2 s): senza la riga `expected 10, was 0`, con la riga verde. Lezione per il metodo: un test
d'integrazione replica l'**ordine dei comandi** del plugin, non quello comodo, e asserisce un testimone che la
semantica sbagliata non può produrre.

### Gate

1197 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 11/11 con fpc e gdb veri, `--rerun`); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`; `buildPlugin`. Corpus non eseguito: grammatica invariata. La
prova nell'IDE sul progetto dell'owner è dell'owner.

## 1.42.0 — Stop sulle eccezioni

Terza fetta del debugger dopo le condizioni (ROADMAP, voce 3). GDB non ha un `catch` per il Pascal; fpc solleva
ogni eccezione attraverso una sola routine della RTL, `fpc_raiseexception(Obj: TObject; AnAddr, AFrame: Pointer)`,
quindi un breakpoint lì è "fermati su qualunque eccezione" — l'aggancio che usa anche Lazarus. Misure su GDB 18.1 e
fpc 3.2.3 (`exc.pas`, `exc2.pas`, `e1`–`e4`):

- `-break-insert -f FPC_RAISEEXCEPTION` trova la routine (`../inc/except.inc:158`); allo stop il frame 0 è della
  RTL e il frame 1 è il `raise` nel file dell'utente; `-stack-list-arguments --simple-values 0 1` dà `OBJ`, `ANADDR`,
  `AFRAME` nel frame 0, con tipi (`TOBJECT`), perché la RTL installata ha debug info; `$rdi` vale quanto `OBJ`.
- Il messaggio: `EXCEPTION(OBJ).FMESSAGE` è "Invalid cast" in ogni frame e in entrambi i modi di linguaggio;
  `^EXCEPTION(OBJ)^.FMESSAGE` nel frame 0 stampa `0x… 'troppo grande: 2\000'` — `EXCEPTION` è risolto dalla ricerca
  globale di gdb anche dal frame della RTL — e per un oggetto che non discende da `Exception` (`raise TPlain.Create`)
  stampa `0x7 <error: Cannot access memory at address 0x7>`, che `cleanString` rifiuta. L'indirizzo si scrive in
  decimale: il modo Pascal di gdb non legge `0x…`.
- Il nome della classe sta nella VMT, puntatore a `PShortString` a +24 su 64 bit (dopo `vInstanceSize`,
  `vInstanceSize2`, `vParent`): `^POINTER(^POINTER(OBJ)^+24)^` → `0x4671d8`; `^^SHORTSTRING(…)^^` lo legge male
  (`'EMi\000\000'`), `-data-read-memory-bytes 0x4671d8 32` dà `05 45 4d 69 6e 65 …` = lunghezza 5, "EMine". In modo C
  `*(char**)(…+24)` stampa `"\005EMine"`, utile a vedere ma dipendente da uno zero che segua.
- `EConvertError` sollevata da `StrToInt` dentro `sysutils`: stop con messaggio `"abc" is an invalid integer`, il primo
  frame dell'utente è sotto due frame della RTL. `raise P` di un `TPlain`: classe `TPlain`, nessun messaggio; il
  programma termina poi con exit code 217 (`0331` ottale).

Forma consegnata: `PascalExceptionBreakpointType` (un `XBreakpointType` senza riga, titolo *Pascal Exceptions*, un
breakpoint predefinito **abilitato** — la piattaforma lo crea disabilitato, `createDefaultBreakpoint` lo accende) e
`PascalExceptionBreakpointHandler` (`-break-insert -f FPC_RAISEEXCEPTION`, registrato prima del run come i breakpoint
di riga; la piattaforma non ha stato verificato/invalido per un breakpoint senza riga, quindi una routine assente è
un avviso). `GdbExceptions` (layer D) descrive l'eccezione — `OBJ`, poi `$rdi` se la RTL non ha debug info; nome dalla
VMT via memoria; messaggio via `^EXCEPTION(addr)^.FMESSAGE` — senza mai fallire. Allo stop `PascalDebugProcess` chiede lo
stack, sceglie il primo frame che la `PascalStepPolicy` considera dell'utente (altrimenti il frame 1), lo mostra come
top frame **nascondendo** i frame della RTL sopra (`PascalExecutionStack.hiddenTopFrames`: non hanno sorgente qui e il
`raise` è ciò che si vuole vedere), scrive "Exception EMine: … raised at file:line" in console e in un balloon, e
mette l'oggetto in testa alla Variables view di quel frame (`PascalStackFrame.raised`, espressione `^EXCEPTION(addr)^`
o `^TOBJECT(addr)^`, che `-var-create` espande con i campi). Suspend policy *none* → log e `resume`, come per le righe.

API (javap su `262.8665.337`): `XBreakpointType(String, String)`, `createDefaultBreakpoint(XBreakpointCreator)`,
`getDisplayText`, `getEnabledIcon`/`getDisabledIcon`, `XBreakpointHandler(Class)`, `XBreakpointManager.
getDefaultBreakpoints`, `XDebugSession.reportMessage(String, MessageType)`, `AllIcons.Debugger.Db_exception_breakpoint`,
`Db_disabled_exception_breakpoint`, `AllIcons.Nodes.ExceptionClass`: pulite. L'unico membro deprecato della classe
resta `getEditorsProvider()` senza argomenti.

### Test

`GdbExceptionsTest` (FakeGdb: discendente di `Exception`, oggetto che non lo è, `$rdi` quando `OBJ` manca, nulla
leggibile, parsing dello ShortString); `PascalExceptionBreakpointTypeTest` (registrato via EP, breakpoint predefinito
presente e abilitato — rosso prima dell'`isEnabled = true`); `PascalGdbIntegrationTest.aRaiseStopsWithTheExceptionsClassMessageAndSite`
con gdb vero (classe, messaggio, frame del `raise`, campi dell'oggetto con `FMESSAGE`, l'`EConvertError` della RTL con il
primo frame utente sotto due della RTL, il `TPlain` senza messaggio, exit 217). La scelta del frame e il balloon vivono
nel processo e si vedono in `runIde`: la prova nell'IDE è dell'owner.

Fuori da questa fetta: filtro per classe e "solo non gestite" (servirebbe sapere se un handler esiste: fpc non lo
espone), `fpc_reraise`, i run-time error (`fpc_handleerror`), i thread.

### Gate

1205 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 12/12 con fpc e gdb veri, `--rerun`); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`; `buildPlugin`. Corpus non eseguito: grammatica invariata.

## 1.43.0 — Il campo delle espressioni come frammento di codice

Fetta 4 del debugger (scelta dall'owner il 2026-11-03 fra le tre proposte). Il campo di Evaluate, dei watch e
delle condizioni era un `Document` nudo (`EditorFactory.createDocument`): colorato, senza PSI, quindi senza
completamento né risoluzione. Le segnalazioni delle ultime settimane nascevano quasi tutte lì.

### Forma

- **Nessuna sottoclasse, nessun `PsiCodeFragment`, nessuna modifica alla grammatica.** Il frammento è un normale
  `PascalFile` creato con `PsiFileFactory.createFileFromText("fragment.pas", PascalLanguage, text, eventSystemEnabled
  = true, markAsCopy = false)` (`PascalExpressionFragments`), marcato con due *copyable user data*: `DEBUGGER_FRAGMENT`
  (sempre) e `FRAGMENT_CONTEXT`, uno `SmartPsiElementPointer` alla foglia del file reale alla riga del frame. Copyable
  perché il completamento lavora su una copia del file (`PsiFileImpl.clone` copia i copyable data). `eventSystemEnabled
  = true` è obbligatorio: con `false` il file non ha virtual file, `PsiDocumentManager.getDocument` è null e
  `XDebuggerEditorsProviderBase.createDocument` fa `AssertionError`; con `true` il file light è registrato nel
  `LightFileViewProviderCache` del `FileManager`, il document rimanda alla stessa istanza e un commit lo ri-analizza in
  place — `PascalDebuggerEditorsProviderTest` lo pinna (inserisce testo, committa, `assertSame`). `PsiCodeFragmentImpl`
  non esiste nei jar della piattaforma e `SingleRootFileViewProvider` è `@Internal`: non c'era altra via pubblica, e
  non serviva.
- **La radice del parse.** L'esplorazione aveva dato per scontato che un'espressione nuda si analizzasse come
  `statement` dentro `fragmentFile`; il primo probe ha mostrato `N + 1` come token sciolti sotto `<statement> expected`
  (`assignmentOrCall` vuole un'assegnazione o una chiamata). `PascalFileElementType.doParseContents` prende quindi,
  per un frammento, la regola pubblica `PascalParser.expr` come radice, replicando i passi di `parseLight`
  (`adapt_builder_` con `EXTENDS_SETS_`, sezione radice `_COLLAPSE_`), e chiude il resto in un solo error element
  ("Unexpected text after the expression"). Niente `extraRoot`, niente bump di `stubVersion`: il file light non è un
  `VirtualFileWithId` e non viene mai indicizzato.
- **Il salto all'host.** Nessun codice del plugin consulta `getContext()`: resolve e completamento salgono con `parent`
  e si fermano al `PsiFile`, e leggono `containingFile` per `uses`, helper e cache. Il frammento salta quindi
  esplicitamente al suo contesto in cinque punti, con due estensioni identità per i file normali
  (`PascalFragmentHosts.hostElement/hostFile`): `PascalScopes.visibleDeclarations` (arrivato al `PsiFile` di un
  frammento continua dal contesto, una volta sola, e da lì in poi i controlli di visibilità — `membersVisibleIn`,
  `membersInjectedBy` — ricevono il contesto come access site), `PascalImportedSymbols.resolveAll` e
  `importedDeclarations` (la `uses` e la cache restano sull'host), `PascalHelpers` (due punti),
  `PascalMembers.accessibleMembersOf`, `PascalMethodOwners.enclosingMethodOf`. Non toccati, per ragione:
  `resolveTypeByName` (il suo contesto è il riferimento all'antenato), gli usi di `containingFile` lato dichiarazione,
  `PascalIncludes` (parent null del file light già gestito). Mutation check: senza il salto 4 test su 5 di
  `PascalExpressionFragmentResolveTest` sono rossi.
- **Una sola regola per l'ancora**: `PascalFrameContexts.anchorAt(psiFile, document, line)`, l'ultima foglia non
  bianca della riga, usata da `anchorFor` (valutatore e handler dei breakpoint) e da
  `PascalDebuggerEditorsProvider.getContextElement` (il default della base class passa per
  `XDebuggerUtil.findContextElement`, deprecato).
- **Cosa non si offre nel frammento:** il completamento di libreria (il suo insert handler scrive `uses X;` nel file
  completato — il campo Evaluate — e saltare all'host modificherebbe il sorgente dell'utente da un dialogo del
  debugger), il quick fix "add unit to uses" per lo stesso motivo, i postfix template (`.if` su un'espressione), le
  parole chiave di dichiarazione e di istruzione: solo `and or not xor div mod shl shr in is as nil true false
  inherited`. `PascalDebugEvaluator.isCodeFragmentEvaluationSupported() = false` nasconde il modo *Code fragment*:
  GDB non esegue istruzioni.

### Due cose viste strada facendo

- La regola di visibilità dell'editor: dopo `Other.` dentro un metodo di `TAnagrafica` l'editor offre solo i membri
  pubblici — `accessibleMembersOf` apre i privati solo *dentro il corpo della classe*, dove non c'è codice. Il primo
  test del frammento pretendeva `FCount`: era un'aspettativa mia, non la regola del plugin; il frammento segue l'editor
  (test riscritto). fpc permette l'accesso ai privati in tutta la unit: una faccia per la roadmap, non di questa fetta.
- Nel blocco principale di un programma il completamento offre come nomi semplici i **membri** delle classi delle unit
  in `uses` (`FCount`, `Describe`): preesistente (`importedDeclarations` enumera anche i membri), misurato in un file
  normale. Annotato in ROADMAP.

### Test

`PascalDebuggerEditorsProviderTest` (3: file type; document senza posizione = frammento senza contesto; con posizione:
contesto = foglia della riga, `LightVirtualFile`, `isPhysical`, stessa istanza dopo edit+commit);
`PascalExpressionFragmentResolveTest` (5: locali e globali del programma; `uses` dell'host e membri del ricevitore;
dentro un metodo `Self` implicito e la regola dell'editor dopo `Other.`; senza contesto nessun nome; end-to-end con
`configureFromExistingVirtualFile` sul file light — funziona — `completeBasic()` su `Anagrafica.` e sul frammento
vuoto, parole chiave di dichiarazione assenti, `Extra1` di una unit non importata non offerto nel frammento ma
offerto nel file reale). Non testabile qui: il dialogo Evaluate e il campo Condition nell'IDE (`runIde`, l'owner).

### Gate

1211 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 12/12 con fpc e gdb veri, `--rerun`); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`, nessuna riga "usages of"; `buildPlugin`. Corpus non eseguito:
grammatica invariata.

## 1.44.0 — I contenitori della RTL come contenuto

Seconda delle tre proposte del 2026-11-03, scelta dall'owner dopo la 1.43.0. Una `TStringList` si vedeva come
`FLIST`, `FCOUNT`, `FCAPACITY` e gli eventi; una `TDateTime` come `46329.4376`, una `Currency` come `123456`.

### Misure (GDB 18.1 / fpc 3.2.3, `cont.pas`, `cont2.pas`, `c1`–`c3`)

- `TSTRINGLIST`: `FCOUNT` e `FLIST: PSTRINGITEMLIST`; `SL^.FLIST^[0]` stampa il record
  `{FSTRING = 0x496018 'alpha\000', FOBJECT = 0x0}`, ma `SL^.FLIST^[0].FSTRING` e `(SL^.FLIST^[0]).FSTRING` sono
  "Type TSTRINGITEMLIST is not a structure or union type" (il `.` dopo l'indice non si lega nel parser Pascal di
  gdb): il testo si estrae dal record stampato, e un `-var-create` sull'elemento espande `FSTRING`/`FOBJECT`.
- `TLIST` e `TOBJECTLIST` incapsulano un `TFPLIST` in `FLIST` (`L^.FCOUNT` è "no component"): conteggio
  `FLIST^.FCOUNT`, elementi `FLIST^.FLIST^[i]`; `TFPLIST` li ha diretti; `TFPOBJECTLIST` incapsula pure.
- Un elemento di una object list è un `POINTER`; la classe dinamica è nella VMT (lettore della 1.42.0, ora
  `GdbObjects`), e `^TTHING(ptr)` è poi un oggetto come gli altri: `-var-create` dà `type="^TThing"`, due figli,
  `TOBJECT` antenato appiattito e `Name`. `^POINTER(^POINTER(ptr)^+24)^` → `0x4ad140` → `06 54 54 68 69 6e 67`.
- Una variabile dichiarata `TStrings` ha tipo statico `TSTRINGS` (nessun `FLIST`): la classe dalla VMT e i campi
  via `^TSTRINGLIST(S)^.FCOUNT`. Una lista `nil` è `0x0` con `numchild=17`: già `NIL_OBJECT`.
- `TDATETIME`, `TDATE`, `TTIME` e `CURRENCY` conservano il nome nel DWARF (`-var-create … type="TDATETIME"`):
  `46329.437673611108` = 2026-11-03 10:30:15 dall'epoca 1899-12-30; `123456` = 12.3456.
- `-stack-list-variables` nel programma principale resta `[]`: i globali li porta il gruppo della 1.39.0.

### Forma

`PascalRtlContainers` (layer D, puro): le cinque classi con i percorsi di conteggio ed elemento, la base
(`SL^` oppure `^TSTRINGLIST(S)^`), l'estrazione del testo di un `TSTRINGITEM`. `GdbContainers` (layer D):
`find` (classe statica, o dinamica dalla VMT per `TStrings`, poi il conteggio: null se illeggibile) ed
`elements` a pagine, ogni elemento con l'espressione che lo raggiunge da solo — per gli oggetti
`^Classe(ptr)` descritto una volta, per un `nil` resta `nil`, per una classe illeggibile il puntatore.
`PascalValue`: un oggetto chiede a `find` dopo la descrizione; se è un contenitore il sommario è
"TSTRINGLIST (3 items)", i figli sono gli elementi (pagine di cento, `tooManyChildren`) e i campi grezzi stanno
in un gruppo *Fields* (`PascalFieldsGroup`) sotto la prima pagina. `PascalGdbValues`: un record il cui testo è
già arrivato è `RECORD` senza ri-valutazione (`needsEvaluation` solo per `{...}` o valore assente), un
`TSTRINGITEM` si riassume nel suo testo, `TDATETIME`/`TDATE`/`TTIME` e `CURRENCY` si formattano in `classify`.
`GdbValues.listFlattened` nasconde `_vptr$…`. Il nodo mostra un oggetto o un record già stampato senza un
secondo `-var-create` (`computePresentation`: si descrive solo ciò che `needsEvaluation`).

### Test

`PascalRtlContainersTest` (3), `GdbContainersTest` (5, FakeGdb con le risposte vere), `PascalGdbValuesTest` (+3:
date, valute, item), `GdbValuesTest` (+1: `_vptr` nascosto; indici dell'antenato spostati);
`PascalGdbIntegrationTest.rtlContainersAreReadAsTheirItems` con gdb vero (TStringList, TStrings dinamica,
TObjectList con la classe dell'elemento e i suoi campi senza VMT, TFPList, lista vuota, TDateTime, Currency).
Il gruppo *Fields* e la paginazione vivono in `PascalValue`: `runIde`, l'owner.

### Gate

1224 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 13/13 con fpc e gdb veri, `--rerun`); `verifyPlugin`
`Compatible` su `262.8665.337` e `262.11879.100`, nessuna riga "usages of"; `buildPlugin`. Corpus non eseguito:
grammatica invariata.

## 1.44.1 — Il diagramma delle classi sulla 2026.3

Primo avvio del plugin su IntelliJ IDEA 2026.3 (`IU-263.7307.200`, 2026-11-06). Segnalazione dell'owner: avvisi al
caricamento, e aprendo il diagramma UML errori e classi non visualizzate.

### Cosa diceva il log

- L'avviso al caricamento era «Cannot upload plugin. Unable to identify where Active Mind Object Pascal was installed
  from. Choose where it came from to receive updates»: `PluginUpdateSourceInitializer … not found in custom
  repositories and is not in the safe list`. La 2026.3 chiede una sorgente di aggiornamento a ogni plugin fuori
  Marketplace. Non è un difetto: si risponde *installed from disk*; la cura (custom plugin repository o Marketplace)
  è in ROADMAP. L'altro avviso elencava otto plugin JetBrains della 2026.2 incompatibili con la 263.
- Il diagramma: oltre cento `SEVERE` «Plugin to blame: Active Mind Object Pascal», `Last Action: ShowUmlDiagram`, in
  tre famiglie. (1) «Attempt to take read lock was reported — The Read/Write lock is disallowed during paint»
  (`LockAccessDisallowed`, logger di `EditorTabbedContainer`) da `PascalDiagramNode.getIcon` →
  `PsiDiagramNode.getElement` → `ReadAction.computeBlocking`. (2) «This thread requested read access, but it does not
  have permission to use locks» da `PascalDiagramDataModel.isCollapsed` → `PascalClassGraph.fqnOf` → `getName()`
  (green stub) e `PascalUnitProvider.declaringUnitName` → `StubIndex.getElements`, e da
  `PascalDiagramElementManager.getItemIcon` → `PascalStructureIcons.forRoutine` → `getParentOfType` (green stub),
  tutti sotto `DiagramNodeContainer.<init>` dentro `UmlGraphZoomableViewport.paint`. (3) Nella seconda sessione
  (00:33) l'hover: `getNodeTooltip` → `fqnOf` → indice **senza read action** → «Read access is allowed from inside
  read-action only» e due «Unhandled exception in ExecutionInitiator(USER)» lanciate dal `mouseMoved`/`mousePressed`
  di yFiles.

### La causa, letta nel bytecode

`uml-support.jar` è identico in 262 e 263: non è cambiata l'API Diagrams, è cambiata la piattaforma. La 2026.3 avvolge
il paint in `withLocksSoftlyProhibited`: `NestedLocksThreadingSupport.handleLockAccess` costruisce l'eccezione, la
passa al logger della prohibition e **ritorna**, così la read action gira senza lock; dentro, ogni
`PsiFileImpl.assertReadAccessAllowed` diventa `trySoftAssertReadAccessWhenLocksAreForbidden` → `LOG.error`. Il
Diagrams plugin costruisce i componenti dei nodi dentro il paint (`DefaultUmlRenderer.tuneNode →
DiagramExtras.createNodeComponent → DiagramNodeContainer.<init>`), e da lì chiama il provider: `getIcon`,
`getPresentableTitle`, `getNodeItems(element, builder)`, `isInCategory`, il livello di visibilità,
`getItemIcon/Name(…, builder)`. In 2026.2 le stesse chiamate prendevano il lock e tacevano. L'hover è un caso diverso:
`EditModePeerImpl.getNodeTip` chiama `getNodeTooltip` nel `mouseMoved` senza read action né divieto, quindi
`ensureUpToDate → getUncommittedDocuments → assertReadAccess` lancia davvero.

Come fa JetBrains (`intellij.diagram.java.jar`): `JavaUmlNode` tiene l'icona in un `NullableLazyValue`;
`JavaUmlDataModel` precalcola in `refreshDataModel` una `JavaUmlNodeItems` per nodo (nome, tipo e icona di ogni
membro, `forcePresentationEvaluation`), e `JavaUmlElementManager.getNodeItems/getItemIcon/getItemName(element,
builder)` leggono `builder.getDataModel()`; `JavaUmlCategoryManager.isInCategory` è solo `instanceof`.
`DiagramNodeBase.precachePresentation()` scalda icona, FQN, titolo e visibilità, ma il primo paint non la aspetta.

### Forma

`PascalDiagramPresentation` (layer E): un `Node` per classe (fqn, nome, icona, visibilità, membri) e un `Item` per
membro (label, icona, categoria, visibilità), in due `IdentityHashMap` sulla PSI; `record(declaration, fqn)` calcola
con le funzioni esistenti (`PascalStructureIcons`, `PascalStructureText`, `PascalVisibility`,
`PascalDiagramElementManager.liveNodeItems`) sotto la read action che il modello ha in `rebuild()`;
`nodeOf`/`itemOf` sono lookup. `PascalDiagramNode` nasce con il suo `Node` e risponde da lì (`getIcon`,
`getTooltip`, `getQualifiedName`): `getIdentifyingElement()` nel paint sarebbe già una read action.
`PascalDiagramDataModel.rebuild()` svuota e riempie la cache; `isCollapsed`/`setCollapsed`/`getNodeName` leggono il
fqn dalla cache; il modello consegna la cache al suo `PascalDiagramVisibilityManager` (creato per modello dal
provider). `PascalDiagramElementManager` sovrascrive le forme con `DiagramBuilder` — `getNodeItems`,
`getElementTitle`, `getItemIcon`, `getItemName` — leggendo `builder.dataModel`; le forme senza builder restano il
calcolo live, da cui la cache è riempita e che i test controllano. Un miss è risposto live solo dove
`isReadAccessAllowed` (`whenReadable`), altrimenti null, come `JavaUmlDataModel.getItemIcon`. `getNodeTooltip`
prende la sua read action (`ReadAction.computeBlocking`, pulita in 262 e 263; `ReadAction.compute` è deprecata).
La matrice del verifier diventa `platformVerifyVersions=2026.2.4,2026.3` (deciso dall'owner).

### Test

`PascalDiagramPaintPathTest` (8): il percorso del paint eseguito su un pooled thread **senza** read action, dove ogni
lettura PSI è un `LOG.error` e quindi un fallimento — `ApplicationEx.withLocksProhibited` è `@Internal` e non si usa
nemmeno nei test. Rossi prima della fix con il messaggio esatto della produzione («Read access is allowed from
inside read-action only»): icona/tooltip/FQN/nome del nodo, `isCollapsed`+`isInCategory`, livelli di visibilità,
tooltip; verde già prima l'icona dell'interfaccia (AST caricato nel test: il rosso delle icone dipende dallo stato
dell'albero, quello dei nomi no perché `getName()` passa dal green stub che asserisce sempre). Parità cache/live su
ogni membro; cache rifatta dopo `refreshDataModel`; una dichiarazione mai registrata non è letta fuori lock.
Mutation check: `fqnOf` riportato al calcolo live → `testCollapseStateIsReadOffTheLock` rosso (il primo giro aveva
detto verde leggendo un XML stantio di un build fallito in compilazione: i file dei risultati si cancellano prima).
I 42 test preesistenti del diagramma restano verdi (manager costruiti a mano con read access → fallback live). Il
`NoSuchMethodError` sul costruttore del nodo dopo il cambio di firma era la compilazione incrementale (§28.14).

Residuo per l'IDE (l'owner, 2026.3): classi e membri disegnati, nessun «Plugin to blame» nuovo nel log, hover su
nodo e membro, collapse/expand, menu Generate, riapertura di un `.uml`. Il log registra le letture fuori lock, non il
motivo per cui il canvas era vuoto: se resta vuoto con la 1.44.1, il paint ora tace e la causa residua è leggibile.

### Gate

Il primo giro del verifier sulla 263 ha detto «Compatible. 2 usages of deprecated API»: `DynamicBundle(String)`
(costruttore di `PascalBundle`) e `FileEditorManager.openFile(VirtualFile, boolean)` (`PascalGeneratedFileOpener`),
entrambi puliti nella 262 e deprecati nella 263 — la riga è un fallimento (Recipe 6). Sostituiti, in un commit a
parte, con `DynamicBundle(Class, String)` e `OpenFileDescriptor(project, file).navigate(true)`: le sole alternative
presenti nella 262 e non deprecate nella 263 (il rimpiazzo nativo di `openFile` è una `suspend fun` con
`FileEditorOpenRequest` che la 262 non ha; `openTextEditor` è deprecato anch'esso nella 263). Letto con `javap -v`
sulle due build, annotazioni del membro e blocco di classe dopo il corpo.

1232 test, 0 failures (RTL reale 7/7; `fpcIntegrationTest` 13/13 con fpc e gdb veri, `--rerun`); `verifyPlugin`
`Compatible` su `262.8665.337`, `262.11879.100` e `263.7307.200`, nessuna riga "usages of"; `buildPlugin`. Corpus
non eseguito: grammatica invariata. Prova nell'IDE 2026.3 fatta dall'owner il 2026-11-07 con lo ZIP installato:
«funziona perfettamente» — classi e membri disegnati, nessun nuovo «Plugin to blame». Il canvas vuoto era quindi
figlio delle stesse letture fuori lock: chiuso con la 1.44.1.

## 2026-11-07 — Il contratto in 290 righe, le rules per percorso, `docs/ROADMAP.md`

Richiesta dell'owner dopo la 1.44.1: valutare lo spostamento di `ROADMAP.md` e `CHANGELOG.md` in `docs/`, riscrivere
`CLAUDE.md` in modo più sintetico, introdurre le *rules*, spostare la struttura del repository in un file dedicato.

### Cosa è stato deciso, e perché

- **`CHANGELOG.md` resta alla radice**: è la convenzione Keep a Changelog che dichiara, è un input del build
  (`latestChangeNotes()` in `build.gradle.kts` lo legge per le note del Marketplace) e GitHub lo mostra dove un
  utente lo cerca. **`ROADMAP.md` va in `docs/`** (deciso dall'owner): 20 riferimenti vivi aggiornati; i 7 in
  `docs/HISTORY.md` e l'1 in `docs/SPEC.md` restano com'erano, perché sono archivio.
- **`CLAUDE.md` da 614 righe (36,7 k caratteri) a 291 (20,9 k).** La documentazione di Claude Code (pagina
  *memory*, letta il 2026-11-07) indica sotto 200 righe per file: oltre, il contesto cresce e l'aderenza cala. La
  numerazione delle sezioni non cambia (circa 170 commenti del codice la citano); ogni regola 0-bis resta con il
  suo numero in **una riga**, perché il codice cita 2, 3, 5, 6, 7, 8, 13, 14 per numero; il «perché» narrativo era
  già in questo file e non si duplica più. Appendice E perde i criteri che ripetevano §4.4, §4.5 e §27.1. Il blocco
  «Command output» (rtk) era una nota su uno strumento di questa macchina ed è andato in `.claude.local.md`.
- **Rules per percorso** in `.claude/rules/`: `debugger.md` (0-bis 15–17), `diagram-hierarchy.md` (12, 13, 18),
  `stubs-and-indices.md` (2, 9, 11, 14 e le regole di resolve/indici che prima stavano solo nella skill),
  `tests.md` (le otto trappole del ciclo test). Un file con frontmatter `paths:` si carica solo quando Claude legge
  o modifica un file che corrisponde al glob; senza `paths` si carica sempre come CLAUDE.md. Gli `@import` non
  servono allo scopo: il file importato entra in contesto insieme a chi lo importa. `src/main/grammar/CLAUDE.md` è lo
  stesso meccanismo per directory e resta.
- **`docs/REPOSITORY.md`** riceve l'albero di §5 e §5.1; in `CLAUDE.md` restano tre righe di gotcha. Nessun commento
  del codice cita §5; la mappa delle sezioni storiche indica il nuovo percorso.
- **`AGENTS.md`** (specchio Codex, fermo alla 1.34.0, 538 righe) era alla radice ma ignorato da git: cancellato; la
  riga in `.gitignore` resta, perché uno strumento che lo rigeneri non deve finire in un commit.
- Il README indicizza `docs/REPOSITORY.md` e marca `docs/20260727_fable5.md` come archivio; la skill
  `activemind-pascal-workflow` dice dove sono albero e rules.

### Cosa non è stato verificato

`/doctor prompt-audit` e `/context all` (strumenti di Claude Code dalla 2.1.283) non si eseguono da uno script:
li esegue l'owner alla prossima sessione per vedere cosa viene caricato e se qualche istruzione contraddice
un'altra. I tre commenti Kotlin che citavano `ROADMAP.md` sono stati ricompilati; nessun test tocca i documenti.

### Prompt audit (stessa data)

`/doctor prompt-audit` sui file di istruzioni: testo per il modello pulito (nessuna pressione in maiuscole, nessuno
scaffold, nessun fossile); tre fatti stantii corretti. Il più pesante: `.claude.local.md` non è un nome che Claude Code
carica (`CLAUDE.local.md` lo è, e `/context all` lo confermava elencando solo `CLAUDE.md` e `MEMORY.md`), quindi i
percorsi di `javap`, SDK e IDE promessi dal contratto non erano mai in contesto. Rinominato, `.gitignore` e i due
riferimenti aggiornati. Nella skill: `PascalGdbIntegrationTest` 5 → 6, e la descrizione senza i conteggi di release e
segnalazioni, che erano già falsi. Lasciati come `flag`: le citazioni di versione accanto alle regole (sono il
puntatore alla ragione), la skill utente `intellij-plugin-development` (57 k caratteri: oltre il limite per file dei
caricamenti a richiesta su una finestra da 200K), i duplicati concordi fra il `CLAUDE.md` della grammatica e
`stubs-and-indices.md`.
Esecuzione dei finding (richiesta dell'owner): 1–3 applicati (commit `f5ba1a5`); 4 lasciato com'è per scelta (le citazioni
restano); 5 eseguito fuori dal repository: la skill utente `intellij-plugin-development` è ora un indice di 15 k caratteri
(`SKILL.md`: le due regole, setup e gate, threading, test, Gradle, più l'elenco dei riferimenti) e sei file in
`references/` (parser e grammatica, stub e indici, funzioni dell'editor, gerarchia e diagrammi, refactoring, debugger),
ciascuno sotto i 40 k; 6 nessuna azione (i duplicati concordano).

### Secondo prompt audit (stessa data, dopo la ristrutturazione)

`/doctor prompt-audit` sui file che Claude Code carica davvero: contratto, note locali, `CLAUDE.md` della
grammatica, le quattro rules, la skill di progetto, la skill utente con i suoi sei riferimenti. Testo per il modello
pulito anche stavolta; versioni, conteggi dei test, 33 percorsi, 60 simboli, 26 package e le sezioni citate
coincidono con il repository. Quattro fatti in deriva, tutti corretti su richiesta dell'owner: la skill di progetto
cercava il plugin installato in `<IDE>/plugins/` mentre su Linux sta direttamente sotto `<IDE>/` (lo dicevano
già `CLAUDE.local.md`, la skill utente e questo file); la Recipe 6 della skill descriveva un gate senza il
verifier su ogni build della matrice e senza l'installazione da ZIP nell'IDE in uso, aggiunti al contratto con
`6bfe954`; «circa 170 commenti» che citano sezioni per numero erano 204; il messaggio di rifiuto dell'hook
`block-generated-sources.sh` citava ancora `CLAUDE.md 5.1`, che vive in `docs/REPOSITORY.md`. Fuori dal
repository: la skill utente `intellij-plugin-development` presentava `StartupManager.runAfterOpened()` come
l'unica via per aprire un file all'avvio mentre il suo stesso riferimento sul modello di progetto, e
`PascalGeneratedFileOpener`, usano una `ProjectActivity`; l'esempio ora dice di cercare prima la via pubblica.
Tolte tre date e un riferimento di release dove la regola è generale. Tenuti per scelta: i numeri di release
accanto alle regole, gli elenchi di divieti con la loro ragione, i duplicati che concordano. Segnalate senza
modifica, perché di plugin: la pressione in maiuscole di `superpowers:using-superpowers`, iniettata in ogni
sessione dall'hook di avvio, e di `writing-skills`.

## 2026-11-08 — La home page del repository rivista come se fosse pubblica

Revisione di `README.md` dal punto di vista di un visitatore esterno, su richiesta dell'owner. Il contenuto
era esatto (sei inspection, sedici live template, matrice del verifier, percorsi RTL: tutto verificato nel
codice), i difetti erano di accesso e di orientamento: non esisteva una GitHub Release, quindi il «downloaded
from a CI run's artifacts» rimandava a file che chiedono il login e scadono dopo quattordici giorni; i
requisiti erano sparsi e «Linux x86_64» accanto alla toolchain faceva leggere tutto il plugin come solo Linux;
«What it does» era prosa densa senza una lista da scorrere; la tabella dei documenti metteva `CLAUDE.md` in
testa e `CHANGELOG.md` in coda; nessuna sezione Contributing né rimando alle Issues; descrizione e topic del
repository vuoti.

Fatto: blocco **Requirements** in testa con IntelliJ IDEA 2026.3 come IDE di riferimento per installazione e
aggiornamenti (2026.2 resta il target di compilazione, decisione dell'owner), badge di Build, Release e licenza;
dieci bullet «At a glance» prima della prosa, che resta identica; **Installing** riscritto sulla Release GitHub
come fonte stabile, con l'aggiornamento spiegato (nuovo ZIP installato allo stesso modo, finché non c'è un
repository di plugin); **Documentation** riordinata con `CHANGELOG.md` primo e gli archivi ultimi; sezioni
**Contributing** (cosa allega una segnalazione utile — la Recipe 1 della skill — e il contratto per le
modifiche, con la dichiarazione che il progetto è sviluppato con Claude Code) e **License** con il titolare.
Fuori dal README: template di issue `.github/ISSUE_TEMPLATE/bug_report.yml` con i campi della Recipe 1
(versione del plugin, build dell'IDE, `fpc -iV`, sorgente minimo, estratto di `idea.log`); Release GitHub
`v1.44.1` con lo ZIP del gate del 7 novembre e le note dal changelog; descrizione e topic del repository via
`gh repo edit`.

Non fatto, perché non alla portata della sessione: gli screenshot (il repository non ne ha uno; servono
l'IDE in uso e tre scatti — completamento con scheda di documentazione, diagramma delle classi, Variables del
debugger — anche per il Marketplace, `docs/ROADMAP.md`) e il passaggio del repository a pubblico. I badge di
Build e Release rendono solo da repository pubblico. Nessun test eseguito: il cambiamento non tocca il codice.

## 2026-11-29 — Home page breve prima della pubblicazione, la precedente in `docs/GUIDE.md`

Su richiesta dell'owner, prima di rendere pubblico il repository: la home page del 2026-11-08 era esatta ma
lunga 267 righe, e un visitatore doveva attraversare la prosa di ogni funzionalità per arrivare a «come si
installa». `README.md` è stato spostato con `git mv` in `docs/GUIDE.md` (la storia del file segue), con
un'intestazione che rimanda alla home page e i due link a `LICENSE` resi relativi a `docs/`; il testo è
invariato, indice della documentazione e sezione Contributing compresi. Il nuovo `README.md` è di una
sessantina di righe: una frase su cosa è, otto bullet di funzionalità, requisiti, installazione in tre passi,
build da sorgente, e una tabella «More» verso guida, changelog, roadmap e issue.

Aggiornati i rimandi: `CLAUDE.md` §0 (i documenti da tenere allineati sono ora due), `docs/REPOSITORY.md`
(l'indice della documentazione è in `docs/GUIDE.md`). Restano da fare gli screenshot e il passaggio a pubblico.
Nessun test eseguito: il cambiamento non tocca il codice.

## 2026-11-29 — «Community or Ultimate» tolto dalla home page e dalla guida

Domanda dell'owner dopo la pubblicazione: il plugin funziona davvero senza Ultimate, visto che il diagramma
usa classi a pagamento? La dicitura «Community or Ultimate» era doppiamente inesatta: dalla 2026 IntelliJ IDEA
è una distribuzione unica (0-bis 10), e il diagramma delle classi dipende da `com.intellij.diagram`, soggetto
a licenza (`docs/VERIFICATION.md` §8.2). `README.md` e `docs/GUIDE.md` dicono ora che solo il diagramma
richiede un abbonamento Ultimate. Ricontrollato nel codice: la dipendenza è `optional` con
`pascal-diagram.xml`, le undici classi che importano `com.intellij.diagram` stanno tutte in `diagram/` e
nessun altro package le nomina.

**Non verificato:** il plugin non è mai stato avviato su un IDE senza abbonamento attivo; che tutto il resto
si carichi lì è dedotto dal descriptor, non osservato. La prova (ZIP installato senza licenza, `grep -c
"Plugin to blame" idea.log` invariato) resta da fare ed è dell'owner.

## 2026-12-07 — PasBuild e Blaise: la decisione (ADR-0004) e le misure prima del codice

Richiesta dell'owner: supportare il build system PasBuild e il compilatore Blaise, alternativo a FPC. Prima di
proporre un disegno sono state lette le due code base del plugin che toccano la toolchain e il modello di
progetto, e i due strumenti sono stati **misurati** con i binari di release (PasBuild 1.11.1, Blaise 0.16.2,
fpc 3.2.3) su tre progetti di prova: un'applicazione, un reattore a due moduli, un programma Blaise.

Cosa è stato trovato nel plugin, e che ha deciso il disegno:

- non esiste alcuna astrazione di compilatore o di build: `PascalCommandLineBuilder`, `PascalProgramBuild` e
  `LazbuildCommandLineBuilder` sono oggetti concreti paralleli; `PascalToolchainDetector.candidates()` non è
  chiamato da nessuno;
- **la risoluzione non legge i unit path**: cerca in `allScope`, cioè content root e librerie. L'import Lazarus
  che aggiunge un percorso fuori dal contenuto cambia la riga di comando del compilatore e nient'altro
  (`docs/SPEC.md` §16.9 non è soddisfatto: annotato qui, non corretto in questo ciclo);
- `PascalProjectModule.ensureExists` crea un solo modulo e non tocca un progetto che ne ha già uno.

Cosa hanno detto le misure, dove correggono ciò che la documentazione dei due strumenti lasciava intendere:

- `pasbuild resolve` dà più di quanto documenta: `directories.source`/`testSource`, `output.executable`, e per
  un aggregatore un array `modules` con `buildOrder`; i percorsi sono **relativi** a `projectDir`, le
  dipendenze di modulo portano `sourceDir`. Una sola chiamata alla radice descrive tutto il reattore;
- un errore di compilazione esce come `[ERROR] Helper.pas(8,17) Error: …`: prefisso di PasBuild e **nome del
  file senza directory** (è fpc a non stamparla). Con `-v` le righe sono quelle di fpc, sempre senza
  directory. Il filtro della console non può risolvere il percorso contro la directory di lavoro: serve la
  ricerca per nome fra le root sorgenti del modulo;
- una libreria lascia `target/bootstrap_program.pas`, che nomina ogni unità: `target/` va escluso;
- PasBuild non ha un'opzione per aggiungere un flag al compilatore: il debug dipende da un profilo del progetto;
- Blaise: `--help` apre con `Blaise Compiler v0.16.2`; `blaise.cfg` accanto al binario ha due chiavi,
  `rtl-src=` e `unit-path=`; `--print-unit-paths` elenca stdlib, directory del sorgente e RTL; un errore
  semantico nomina l'unità **o il programma** (`in Hello`, non `Hello.pas`), uno di parsing il file;
  `--diagnostics=json` dà un oggetto per riga; senza `--unit-cache` lascia gli `.o` nella directory corrente.

Decisioni dell'owner (ADR-0004): prima PasBuild con FPC, poi Blaise come toolchain, poi il dialetto; il debug
dei programmi Blaise resta fuori (OPDF e `pdr`, non GDB). Aggiornati `CLAUDE.md` (§0.1, §2.1, §27.4),
`docs/SCOPE.md`, `docs/ROADMAP.md`.

I due binari sono in `~/.cache/activemind-pascal-toolchains/` (fuori dal repository), scaricati dalle pagine di
release dei due progetti. **Non misurato:** una dipendenza esterna installata in `~/.pasbuild/repository`
(nessuna è stata installata), le dipendenze remote dal registry, PasBuild che compila con Blaise, Windows e
macOS. Nessun test eseguito: il cambiamento non tocca il codice.

## 2026-12-07 — PasBuild, prima parte: dal `project.xml` alle root del modulo (non rilasciata)

Punti 1-6 della fase A di ADR-0004, un commit ciascuno sul branch `feature/pasbuild-blaise`:
`util/PascalSafeXml` (il parse irrobustito tolto a `LazarusProjectReader`, con il tetto di 16 MiB che §27.2
chiedeva e che mancava), `PasBuildProjectReader`/`PasBuildModel`, `PasBuildReactorReader`, `PasBuildImport.plan`,
`PascalProjectModule.applyRoots`, `PasBuildSettings`/`PasBuildProjectService`/`PasBuildImporter`, e l'azione
`Pascal.ImportPasBuildProject` con dialogo e riepilogo.

Trovato lungo la strada, e perché il codice è com'è:

- `<testSourceDirectory>` vale sotto `<test>`; sotto `<build>` `pasbuild resolve` 1.11.1 lo ignora. Il lettore
  era stato scritto leggendo entrambi i posti: la misura lo ha corretto prima del commit;
- `project.xml` è un nome comune (Maven 1): un file la cui radice non è `<project>` o che non ha nessuno degli
  elementi di PasBuild non viene reclamato, altrimenti l'import verrebbe offerto su file altrui;
- `seen += file` con `file: Path` non compila come ci si aspetta: un `Path` è un `Iterable<Path>` dei propri
  segmenti e Kotlin sceglie `plus(Iterable)`. `seen.add(file)`;
- una condizione di `<path condition="…">` può nominare un define del progetto stesso: il bersaglio non lo
  conosce, quindi il piano guarda prima i simboli predefiniti del target e poi i define raccolti;
- l'import registra **ciò che ha aggiunto davvero**: un define che l'utente aveva già non diventa «dell'import»
  e un reload non lo toglie. `configurationChanged()` parte solo se l'insieme dei define è cambiato.

Verifiche: suite completa 1285 test verdi (13 opt-in saltati), senza `FPC_SOURCE_DIR`; mutation check sul tetto
di dimensione, sul rifiuto dei file non PasBuild e sull'esclusione di `target/`. **Non eseguito:** l'import in
un IDE vero (il dialogo è un `DialogWrapper`, la creazione del modulo non si prova in una fixture light):
resta il passaggio manuale dell'owner su `~/.cache/activemind-pascal-toolchains/work/{single,multi}`;
`fpcIntegrationTest`; la suite con la RTL. Restano i punti 7-11 (resolve, run configuration, build prima di
Run/Debug, impostazioni, wizard) e la notifica su `project.xml`.

## 2026-12-07 — PasBuild, seconda parte: goal, Run e Debug (non rilasciata)

Punti 8, 9 e 10 della fase A: `PasBuildRunConfigurationType` con editor e producer, `PasBuildConsoleFilter`
sopra `PasBuildDiagnostics`, `PasBuildProgramPlanner`/`PasBuildProgramBuilder` dietro l'interruttore «Build with
PasBuild» della configurazione Free Pascal, il campo dell'eseguibile in Settings.

- **Il filtro della console non poteva essere quello di fpc.** La misura lo aveva detto e il test d'integrazione
  lo fissa: PasBuild antepone `[ERROR] ` e fpc stampa il solo nome del file. Il file si cerca per nome
  nell'indice dei nomi (una lookup, nessuna scansione); un candidato sotto le root importate batte uno altrove,
  due candidati ugualmente buoni non danno link.
- **Il build per Run/Debug non ha preso la forma di un'interfaccia `PascalProgramBuilder`** come scriveva il
  piano: `PascalProgramBuild.build` smista a `PasBuildProgramBuilder` quando la configurazione lo chiede, e la
  decisione sta in `PasBuildProgramPlanner`, senza piattaforma. Un'interfaccia con due implementazioni e un solo
  punto di chiamata non aggiungeva nulla; la cucitura del *compilatore* (fase B) resta da fare.
- **Il reattore si costruisce dalla radice**, senza `-m`: che `-m app` costruisca anche le dipendenze di modulo
  non è stato misurato, e dalla radice l'ordine è quello di PasBuild.
- **`-gh` non è informazione di debug**: un profilo `debug` che passa solo l'heap trace viene rifiutato come
  uno che non esiste, con le righe da aggiungere.
- `UsefulTestCase.assertThrows` restituisce `void`: in un `BasePlatformTestCase` per leggere l'eccezione serve
  `org.junit.Assert.assertThrows` con un `ThrowingRunnable` esplicito.
- **Ambiente:** `/tmp` di questa macchina è un tmpfs a quota esaurita (cartelle di un altro progetto). I test
  che linkano falliscono lì con «final link failed: Spazio esaurito», *anche quelli di gdb che non c'entrano*:
  `JAVA_TOOL_OPTIONS=-Djava.io.tmpdir=…` sposta le directory temporanee dei test. Non è un difetto del codice.

Verifiche: suite completa 1317 verde (18 opt-in saltati) prima del campo in Settings; `fpcIntegrationTest
--rerun` 17/17 e poi `PasBuildIntegrationTest` 5/5 con pasbuild 1.11.1, fpc 3.2.3, gdb 18.1 — il build chiesto
dal planner si ferma in gdb a `Helper.pas:8` e legge il parametro; `verifyPlugin` `Compatible` su 262.8665.337,
262.11879.100 e 263.7307.200 fino al commit della run configuration. **Non eseguito:** verifier e suite completa
sugli ultimi due commit; nulla in un IDE vero (import, dialoghi, Run, Debug: passaggio dell'owner); la suite
con la RTL. **Non fatto della fase A:** `pasbuild resolve` e le dipendenze come libreria, la notifica su
`project.xml`, il layout PasBuild nel wizard, la sonda di versione.

## 2026-12-07 — PasBuild, terza parte: `pasbuild resolve` e le dipendenze come libreria (non rilasciata)

Punto 7 della fase A: `PasBuildResolveReader` (JSON, con il Gson della piattaforma), `PasBuildResolve`
(richiesta, interpretazione dell'esito, processo), il parametro `resolved` di `PasBuildImport.plan`,
`contributedLibraryRoots` e una seconda `SyntheticLibrary` («PasBuild Dependencies»).

Cosa hanno detto le misure (PasBuild 1.11.1), dove correggono il piano:

- **Una dipendenza esterna non ha sorgenti.** `pasbuild install` mette in
  `~/.pasbuild/repository/<nome>/<ver>/fpc-<cpu>-<os>-<fpc>/units` solo `.ppu` e `.o` più un `metadata.xml`
  (l'ordine dei segmenti è questo, non quello scritto nel piano); in `resolve` compare come
  `{"name","version","type":"external"}` senza `sourceDir`, e il suo percorso sta solo in `unitPaths`. Il piano
  diceva «i percorsi fuori dal progetto che contengono sorgenti diventano libreria»: per le dipendenze installate
  non ce ne sono. Diventano libreria i `sourceDir` delle dipendenze `local` e i unit path fuori dal reattore con
  sorgenti Pascal direttamente dentro; una dipendenza solo compilata è un avviso che dice cosa significa.
  Misurato con `HOME` deviato, per non scrivere nel repository dell'utente.
- **Senza `--offline` `resolve` può scaricare.** Con `--offline` una dipendenza mancante è exit 1 e un `[ERROR]`
  che dice cosa eseguire: la richiesta porta sempre `--offline`, e il fallimento è un avviso con le parole dello
  strumento, mentre l'import prosegue con la stima.
- **Un `<path>` che esce dalla directory dei sorgenti.** `resolve` lo riporta com'è scritto (`../vendor`) e fpc
  lo riceve relativo alla directory del progetto, non a quella dei sorgenti come gli altri `<path>`. Il lettore
  risolve ogni percorso contro `projectDir`, cioè come lo vede il compilatore; il test d'integrazione lo fissa
  con il compilatore come testimone (`pasbuild compile` trova `Vendor` nella directory che il piano chiama
  libreria).
- `resolve` lanciato dalla directory di un modulo risale all'aggregatore e risponde per tutto il reattore.

**Un difetto preesistente, trovato dal test della libreria.** `PascalLibraryRoots.refresh()` iniziava con
`previous = roots()`; ogni chiamante scrive le impostazioni *prima* di chiamarlo, e `roots()` ricalcola quando
la chiave cambia: `previous` era già la risposta nuova, uguale a `current`, e il cambio di root non partiva mai.
Impostare la directory dei sorgenti FPC aveva effetto alla riapertura del progetto — ciò che il commento del
metodo dice di evitare. Nessun test lo vedeva perché tutti interrogavano la lista del plugin e non
`ProjectFileIndex`. Il sintomo indicava la libreria nuova; la causa era nel refresh di quella vecchia. Corretto
in un commit suo (`fix(project)`), con un test nell'ordine dei chiamanti che torna rosso rimettendo le due righe.
Conseguenza per i test: ora che il refresh arriva alla piattaforma, chi imposta `fpcSourceDirectory` nel
progetto light condiviso deve azzerarlo e rinfrescare in `tearDown`.

**Una scelta da rivedere con l'owner.** Il dialogo mostra il piano stimato; la risposta di PasBuild arriva dopo
«Import», perché dipende dai profili scelti nel dialogo. Quindi ciò che si applica può differire da ciò che si è
visto: il dialogo lo dice accanto alla casella (spuntata quando `pasbuild` c'è), e la notifica finale elenca ciò
che la risposta ha aggiunto (librerie, avvisi nuovi). L'alternativa — un pulsante «Chiedi a PasBuild» dentro il
dialogo che aggiorna il riepilogo — tiene «mostrato = applicato» ma è un passo che si dimentica.

Limiti: `CapturingProcessHandler` è fermato oltre 4 MiB di output (`runUnderProgress(outputLimit)`), il JSON
oltre quella soglia non si legge; al più 64 root di libreria. `ProcessListener.onTextAvailable` verificato con
`javap` su 262.8665.337 e 263.7307.200: nessuna annotazione, non deprecato.

Verifiche: `PasBuildResolveReaderTest` 5, `PasBuildResolveTest` 5, `PasBuildImportTest` 18,
`PasBuildDependencyLibraryTest` 2 (con il controllo negativo), `PasBuildIntegrationTest` 7/7 con `--rerun`
contro pasbuild 1.11.1; suite completa 1330 verde dopo il solo fix del refresh. **Non eseguito:** nulla in un
IDE vero (il dialogo con la casella, la libreria sotto External Libraries, l'indicizzazione della RTL subito
dopo Apply); il verifier su questi commit; la suite con la RTL.

## 2026-12-07 — PasBuild, quarta parte: banner, wizard, sonda di versione (non rilasciata)

Chiude i punti 6 (seconda metà), 10 (seconda metà) e 11 della fase A.

- **Banner su `project.xml`** (`PasBuildEditorNotificationProvider`): «non importato → Importa», «cambiato →
  Ricarica» per i file del reattore importato. Confronta il *modello* letto (l'impronta registrata dall'import),
  quindi un commento o una riformattazione non sono un cambiamento. Un `project.xml` PasBuild fuori dal
  reattore importato non riceve nulla. Il primo test di quest'ultimo caso era verde per la ragione sbagliata
  (anche il reattore importato era invariato): riscritto, e rosso togliendo la guardia.
- **Layout PasBuild nel wizard**. `setupProject` scrive solo file (0-bis 3); l'import è quello ordinario del
  file appena scritto, eseguito da `PascalGeneratedFileOpener` dopo la creazione del modulo
  (`PasBuildImporter.importFromDisk`). Il `project.xml` nasce con un profilo `debug` (`-g -gw3 -O-`), perché
  PasBuild non accetta flag dall'esterno e senza profilo il primo Debug rifiuterebbe.
  **Trovato dal test d'integrazione, non leggendo:** PasBuild rifiuta un nome di progetto con spazi
  («Invalid project name: wizard demo (only alphanumeric, hyphens, underscores allowed)»); il nome della
  directory viene reso accettabile (`PasBuildScaffold.nameFor`). `pasbuild init` è interattivo e non si esegue;
  ciò che genera (misurato: `Main.pas`, `TestRunner.pas` con fpcunit, `LICENSE`, `<compilers>`) non è stato
  copiato: il file del wizard è scritto da noi e più corto.
- **Sonda di versione** (`PasBuildProbe`): «Test toolchain» esegue anche `pasbuild --version`. Riporta e non
  rifiuta: dove siano comparsi i goal su cui il plugin conta (`resolve` soprattutto) non è stato misurato sulle
  release precedenti, quindi sotto 1.11.1 dice «testato con 1.11.1 e successive». **La minima supportata di
  §2.1 resta da fissare dall'owner.**

Verifiche: suite completa 1359 verde (21 opt-in saltati) dopo il wizard; `fpcIntegrationTest --rerun` 22/22
(`PasBuildIntegrationTest` 9/9: resolve con una directory fuori dal progetto, dipendenza mancante offline, il
progetto del wizard costruito con `-p debug`, la sonda). API in `docs/VERIFICATION.md` §8.5. **Non coperto da
test automatici:** la pagina del wizard e l'import all'apertura (creazione di un progetto vero), l'aspetto e il
rinfresco del banner, il dialogo di import con la casella: passaggio dell'owner nell'IDE.

## 2026-12-07 — Blaise come toolchain (fase B di ADR-0004, non rilasciata)

Sei commit su `feature/pasbuild-blaise`, uno per punto del piano, più una correzione chiesta dall'owner a metà.

- **Cucitura** (`PascalCompilerDriver`, `FpcCompilerDriver`): invocazione, eseguibile atteso, lettura di una
  riga, simboli predefiniti, unità implicite, sorgenti di libreria, define negli extra argument, «GDB lo
  legge?». Refactor puro: suite identica prima e dopo. `PascalToolchainState` ha `compilerKind` e
  `blaiseExecutablePath`; i campi `fpc*` non sono rinominati.
- **Driver Blaise**, misurato su 0.16.2. La prima versione **scartava** gli extra argument non scritti con `--`
  e la richiesta di debug, perché Blaise termina la build su un argomento che non conosce e un progetto nato
  per fpc porta `-O2`. **L'owner l'ha fermata: «vengono scartate alcune informazioni e non passate al
  compilatore».** È lo stesso difetto di §15.2 (un'impostazione salvata, mostrata e non passata), visto dal lato
  opposto. Ora tutto ciò per cui Blaise ha una parola arriva a Blaise: gli extra argument interi e in ordine,
  le grafie unite di fpc con equivalente esatto rispellate (`-dX`, `-Fu`, `-Fl`, `-FU`), il resto com'è scritto
  — e Blaise lo rifiuta per nome, dove l'utente lo legge; il debug chiede `--debug-opdf`. Due cose non hanno
  parola, **misurate e non supposte**: il modo, e gli include path — Blaise non ha file di include, `{$I x.inc}`
  è compilato come un commento (programma di prova: l'eseguibile non stampa ciò che l'include conteneva). La
  run configuration lo dice con un `RuntimeConfigurationWarning`.
- **Diagnostica**: JSON su stdout, un oggetto per riga. Un errore di parsing nomina il file; tutto ciò che
  viene dopo nomina l'unità **o il programma** per nome dichiarato (`"unit":"Hello"` per `program Hello` in
  `Bad.pas`). `PascalProgramBuild` chiede all'indice delle unità, poi alla testata del sorgente principale; il
  messaggio è riscritto nella forma `file(riga,col) Severità: testo`.
- **Sorgenti di libreria** da `blaise.cfg` accanto al binario, senza processi; il test differenziale li
  confronta con `--print-unit-paths`. Un progetto Blaise non indicizza l'albero FPC anche se configurato.
  **Non aggiunto `blaiseSourceDirectory`** previsto dal piano: il compilatore stesso ha bisogno che `blaise.cfg`
  sia giusto, un secondo posto dove dirlo divergerebbe.
- **Simboli**: la tabella è quella del compilatore (`rtl-src/Blaise.pas`), con i suoi due `else` (un OS che non
  nomina è Linux, una CPU che non è arm64 è x86-64: `linux-i386` definisce `CPUX86_64`). Le famiglie di FPC sono
  *note non definite*. Nessuna unità implicita: la distribuzione non ha `System` né `ObjPas`.
  **`stubVersion` non incrementato**: per un progetto FPC gli stub sono la stessa funzione degli stessi input;
  il cambio di compilatore passa da `configurationChanged()` (pagina delle impostazioni, import PasBuild).
- **PasBuild + Blaise**, misurato (non lo era): PasBuild usa il primo `<compiler>` dichiarato; con `blaise`
  dichiarato e senza `--compiler` cerca `blaise` nel PATH e fallisce; con un compilatore non dichiarato rifiuta
  per nome. Da qui: l'import propone il compilatore e ogni esecuzione di PasBuild dall'IDE passa `--compiler`
  quando un eseguibile è configurato. Attraverso PasBuild l'errore di Blaise arriva in prosa
  (`Semantic error: … at line 4 col 34 in Main`): letto da `BlaiseDiagnostics.parseText`.

**Trappola pagata tre volte in un pomeriggio:** `java.nio.file.Path` è un `Iterable<Path>` dei propri segmenti.
`lista + path`, `lista - path` e `mutableList += path` scelgono l'overload per `Iterable` e aggiungono o tolgono
i *segmenti*: la radice RTL spariva dall'elenco senza alcun errore. Si scrive `+ listOf(path)`, `.add(path)`,
`.filter { it != path }`.

Verifiche: suite 1434 verde (31 opt-in saltati); `fpcIntegrationTest --rerun` 31/31 con fpc, gdb, PasBuild e
Blaise veri (`BlaiseIntegrationTest` 8: build con unità e define, errore semantico in un'unità usata, errore di
parsing, argomento sconosciuto rifiutato per nome, target Windows, radici = `--print-unit-paths`, simboli
predefiniti differenziali, sonda). **Non verificato:** host Windows e macOS; target diversi da linux-x86_64 per
esecuzione; un avviso nel JSON (`--warn-narrowing` non ne ha prodotti); un reattore PasBuild con moduli fpc e
Blaise insieme; la pagina delle impostazioni e Run nell'IDE vero (passaggio dell'owner).

## 2026-12-07 — Il dialetto Blaise (fase C di ADR-0004, ADR-0005, non rilasciata)

Otto commit su `feature/pasbuild-blaise` (`b4b6670` … `ee2c72c`). L'autorità è stata `blaise --check` 0.16.2,
forma per forma; il controllo, due corpus misurati a ogni passo: fpcsrc letto come Free Pascal e i sorgenti di
Blaise letti come Blaise (`PASCAL_CORPUS_COMPILER=blaise`).

**La correzione dell'owner.** Le prime regole del lexer (stringhe `'''`, separatori di cifre) erano scritte
per ogni file. L'owner ha fermato il lavoro: «stai per aggiungere la sintassi in maniera indistinta». Aveva
ragione: un progetto Free Pascal avrebbe accettato ciò che fpc rifiuta. Annullato e rifatto dietro una guardia
(ADR-0005): il dialetto è del file, ed è quello del compilatore del progetto. Lo stesso errore visto dall'altro
lato è emerso più tardi — il dialetto *aggiungeva* soltanto, e un progetto Blaise leggeva `with`, `goto`, gli
helper — ed è stato chiuso con la guardia speculare (`<<freePascalDialect>>`) e con le parole che Blaise non
riserva lette come identificatori. Invariante verificata a ogni commit di dialetto: numeri di fpcsrc
**identici**, lista dei 50 peggiori identica.

**Numeri.**

| passo | fpcsrc puliti | elementi d'errore | Blaise puliti | elementi |
|---|---:|---:|---:|---:|
| 1.44.1 | 4742 / 7595 (62,44%) | 18 878 | 125 / 162 | — |
| corpo `asm` (`b4b6670`) | 5112 (67,31%) | 17 368 | 144 | 255 |
| lexer, dichiarazioni, espressioni | 5112 | 17 368 | 160 | 6 |
| `E = class(TObject);` (`050a970`) | 5126 (67,49%) | 17 330 | 161 | 4 |
| ciò che Blaise non ha (`476e065`) | 5126 | 17 330 | 162 | 0 |
| `file of T` (`1738b7a`) | 5129 (67,53%) | 17 325 | 162 | 0 |

I numeri di Blaise in tabella sono sui 162 file sotto il limite di 20 000 righe del corpus: i tre più grandi
del compilatore (`blaise.codegen.native.arm64.pas`, `…x86_64.pas`, `uSemantic.pas`, 80 000 righe in tutto)
erano saltati, e «162 su 162» era stato scritto come prova che nulla di ciò che Blaise usa fosse stato tolto
— una prova con un buco, fatto notare a lavoro in corso. Il limite ora si alza da ambiente
(`PASCAL_CORPUS_MAX_LINES`): **165 su 165 puliti, 202 377 righe, nessuno abbandonato**. Tutto il guadagno su fpcsrc viene da
tre correzioni che sono sintassi di Free Pascal, non dialetto, trovate leggendo i sorgenti di Blaise.

**Sintomi che indicavano altro.**

- *`asm` come corpo di routine.* Aggiunta l'alternativa a `routineBody`, il test restava rosso:
  `declarationRecover` mangiava il blocco prima che la regola lo vedesse. Poi il corpus ha mostrato
  `const X = 1024; asm` (237 errori in `fastmove.inc`): mancava anche in `memberRecover`. Il recupero gira
  anche dopo una regola riuscita.
- *`blaise.entitlements.pas`*, due errori sopravvissuti a ogni regola di dialetto: non era dialetto.
  `E = class(TObject);` come ultimo tipo della sezione, seguito da intestazioni di funzione: il corpo
  opzionale della classe tollera un `;` vagante e *cominciava* da quello della dichiarazione, prendendo come
  metodi tutte le routine fino all'`end.` dell'unità. Bisecato con quattro copie troncate, poi quattro unità
  di sei righe. È il modo in cui si dichiarano le classi d'eccezione in Free Pascal.
- *`static function T.Make`* dopo una sezione `type`: veniva fissato come `typeDecl` di nome `static`.
  Guardia `!staticModifier` in `typeSection`/`constSection`.
- *`function TList<T>.Map<R>`*: il nome era `TList` e il proprietario nessuno — preesistente, anche in modo
  Delphi. `routineNameSegments` legge i segmenti dopo i parametri di tipo.
- *`file of T`* non era mai stato letto: lo ha trovato la tabella a due vie delle omissioni, la cui metà
  Free Pascal si aspettava che passasse.
- *Il `var` fra le istruzioni* si leggeva ma non si risolveva: la risalita degli scope non guardava dentro
  `STATEMENT`. Solo quei due involucri sono trasparenti; un blocco annidato no.

**Nomi del compilatore.** La tabella dei builtin era una, ed era di Free Pascal: in un progetto Blaise
`Int32` era sottolineato e `Integer` no. Ora la chiede il driver (`builtins`). La lista di Blaise è misurata:
candidati da `rtl-src/uSymbolTable.pas` e dalla lista di fpc, ciascuno a `blaise --check` senza `uses`;
`BlaiseIntegrationTest` ripete la misura nei due sensi. `Min`, `Max`, `Random` restano fuori: Blaise stesso
dice «it is in unit Math».

**Limiti trovati e lasciati, dichiarati.** Un file che finisce dentro una dichiarazione si appiattisce
(«unmatched input», preesistente); `interfaceGuid` accetta un nome fra parentesi quadre subito dopo `class`;
una parola sola nel corpo di un tipo è una parola di visibilità (per questo `static` lì non è mai stato un
errore in Free Pascal); sotto Blaise si leggono ancora un `operator` globale e una chiamata senza `()`; la
tipizzazione delle espressioni conosce solo i tipi primitivi di Free Pascal; il parametro non tipizzato di una
lambda non ha tipo; niente schede di documentazione per gli intrinseci di Blaise.

**Non eseguito:** il passaggio manuale nell'IDE (dell'owner, alla fine, per le tre fasi). Nessun bump di
versione, tag o push.

### Seguito, stesso giorno — i limiti dichiarati al primo gate

Tre dei limiti scritti sopra sono stati chiusi dopo il gate:

- **Tipi primitivi per compilatore** (`PascalCompilerDriver.primitives`). Sotto Blaise un letterale intero
  era `Integer` e Introduce Variable scriveva `var N: Integer;` in un file il cui compilatore dice «Unknown
  type». I tipi dei letterali sono letti dai messaggi «Type mismatch … got '<tipo>'» di Blaise: intero
  `Int64`, reale `Float64`, `'a'` e `#65` `string` (non esiste un tipo carattere).
- **Chiamata senza `()`**: `Run;`, `Obj.Free;`, `WriteLn;`, `inherited M;` sono errori di parsing in Blaise.
  `<<callParensCheck>>` è a larghezza zero e riesce sempre: lascia l'errore solo su un'istruzione arrivata
  alla sua fine; `Exit`, `Break`, `Continue` restano nudi.
- **`operator` globale**: sotto Blaise la parola apre una routine solo dopo `class`.

Controllo: tutti i 165 file di Blaise (limite alzato) ancora puliti — i sorgenti del compilatore non chiamano
mai senza parentesi; fpcsrc identico (5129, 17 325). Suite 1490 verde. Restano dichiarati: il tipo del
parametro non tipizzato di una lambda e le schede di documentazione degli intrinseci di Blaise.

## 2026-12-07 — 1.47.0: PasBuild, Blaise e il dialetto Blaise, in un solo rilascio

Il piano (ADR-0004) prevedeva tre rilasci, 1.45.0, 1.46.0 e 1.47.0, uno per fase. Le tre fasi sono però 45+
commit consecutivi di un solo branch e soltanto lo stato finale è passato dal gate: all'owner sono state messe
davanti tre strade (una release 1.45.0, una release 1.47.0, tre release con lo stesso codice) e ha scelto
**una sola, 1.47.0**. 1.45.0 e 1.46.0 restano nomi di lavoro mai pubblicati; il changelog li unisce in una voce.

Gate sul commit di rilascio: suite con la RTL vera, `fpcIntegrationTest --rerun` con fpc, gdb, PasBuild 1.11.1
e Blaise 0.16.2, `verifyPlugin` sulle tre build della matrice, `buildPlugin`, corpus di fpcsrc (pavimento
alzato a 67,5%) e i 165 file di Blaise letti come Blaise. I numeri sono in `docs/ROADMAP.md` «Where 1.47.0
stands».

**Non eseguito, dichiarato:** l'installazione dello ZIP nell'IDE in uso e il passaggio manuale delle tre fasi
(import di un progetto PasBuild multi-modulo, banner, wizard, Run e Debug via PasBuild; scelta di Blaise, Test
toolchain, Run, build fallita; un file Blaise aperto nell'editor). L'owner ha chiesto il rilascio «intanto»,
con il suo test a seguire: un difetto che solo l'IDE installato mostra si corregge in avanti con una patch.
Resta aperta anche la minima di PasBuild in `CLAUDE.md` §2.1.

## 2026-12-07 — La minima di PasBuild, misurata: 1.10.0 (dopo la 1.47.0, non rilasciata)

Era l'ultima voce aperta della fase A («minima da fissare alla prima consegna»). Scaricati i binari di release
1.9.0, 1.10.0, 1.10.1 e 1.11.0 accanto alla 1.11.1 e fatti girare contro ciascuno i dieci
`PasBuildIntegrationTest`, con `PASBUILD_EXECUTABLE`: verdi dalla 1.10.0 in su; la 1.9.0 ne fallisce due,
perché non ha `--offline`, che l'import passa sempre a `resolve` (§27.4). `PasBuildProbe.MINIMUM_VERSION` =
1.10.0; *Test toolchain* dice «più vecchia della minima» invece di «non testata» sotto la 1.11.1. Non rifiuta
di eseguire: riferisce.

## 2026-12-07 — Le pagine Pascal Server Pages (`.psp`) nell'editor (dopo la 1.47.0, non rilasciato)

Chiesto dall'owner, che sviluppa il server in un progetto a parte (`~/IdeaProjects/pascalscript`). Il formato
non è stato inventato: è quello del traduttore del server, `src/psptranslate.pas`, letto prima di scrivere una
riga — `<% istruzioni %>`, `<%= espressione %>` (= `Write(espressione);`), `<%! dichiarazioni %>` (portate prima
del `begin`), tutto il resto `Write('…')`, e l'intera pagina **un solo** script. Il blocco finisce al primo `%>`
del *testo*, anche dentro una stringa: il lexer fa lo stesso.

**Com'è fatto** (package `psp/`, registrazioni in `pascal-psp.xml`):
- `PspLanguage` è un **dialetto** di `PascalLanguage` (`Language(base, id)`): l'albero è fatto degli stessi
  elementi, quindi resolve, completamento, folding, rename valgono senza sapere che una pagina esiste. Il file è
  un `PspFile`, sottoclasse di `PascalFile` (resa `open`).
- Due alberi sullo stesso documento (`MultiplePsiFilesPerDocumentFileViewProvider`): il Pascal dei blocchi e
  l'HTML, quest'ultimo con `TemplateDataElementType`. `HTMLLanguage` sta in `intellij.xml.parser.jar`: la
  dipendenza `com.intellij.modules.xml` è **opzionale** con il suo file, come Diagrams.
- **Nessuna modifica a `Pascal.bnf`**, quindi `stubVersion` e corpus non si muovono. La radice di una pagina
  (`PspFileElementType`) entra nelle regole pubbliche `declaration` e `statementList` come il frammento del
  debugger entra in `expr`. Tre scelte lo rendono possibile, tutte nel lexer «per il parser»: i delimitatori e
  l'HTML sono spazio bianco (un'istruzione attraversa i blocchi: `<% for … do begin %> … <% end; %>`); il `%>`
  di `<%= %>` è un `;` (la grammatica accetta già un'espressione come istruzione, mancava solo il separatore);
  il `%>` di `<%! %>` è il token di `implementation`.

**La trappola trovata.** Prima versione: `declaration` chiamata direttamente, e la prima istruzione dopo un
blocco di dichiarazioni spariva («'Aggiungi' unexpected»). `declarationRecover` e `memberRecover` saltano token
finché non ne trovano uno di un insieme fisso, e l'inizio di un'istruzione non c'è — in un programma dopo le
dichiarazioni viene sempre `begin`. Serviva un token di quell'insieme alla fine del blocco: `implementation` è
in tutti, e una pagina non ha uso per la parola.

**Decisioni dell'owner** (chieste): i nomi che il server registra a run time (`Request`, `Session`, `Write`…)
non stanno in nessun sorgente, quindi in una pagina «Cannot resolve» tace sempre; prima consegna = editor di
base, niente formatter, refactoring dedicati, Run o Debug.

**Limiti dichiarati.** Un'istruzione dentro `<%! %>` è accettata qui e rifiutata dal server; un `<%! %>` in
mezzo a un'istruzione che attraversa i blocchi è accettato dal server ed è un errore qui. Il completamento
offre anche i nomi forniti da Free Pascal, che Pascal Script non ha tutti. Le direttive condizionali in una
pagina non sono valutate. *Reformat* non tocca la pagina: un dialetto erediterebbe il formatter di Pascal,
che tratterebbe l'HTML come spazio — `PspFormattingModelBuilder` è un blocco unico apposta.

**Test:** `PspLexerTest` (JVM pura) e `PspPageTest`, con fixture tagliate dalle pagine vere del server; per
mutazione, tolti il silenzio dell'ispezione e la registrazione del formatter, i due test relativi tornano rossi.
**Non eseguito:** la prova nell'IDE installato (colori dei due linguaggi, completamento HTML, comportamento del
tasto Invio e dei commenti dentro una pagina), che è dell'owner.

## 2026-12-07 — Il compilatore di una pagina è Pascal Script: misurato, e l'editor lo segue

Una nota a margine ha fatto notare che la consegna appena committata leggeva le pagine con tutta la grammatica
di Free Pascal, mentre le compila **Pascal Script**: lo stesso errore fermato due volte con Blaise (ADR-0005).
Applicato senza attendere, come per la simmetria del dialetto.

**Misura.** Non esiste un `--check`: il server dell'owner (`pspd --root=… --port=18765 --dev`, Pascal Script
20c4c18) avviato su una cartella di prova con **85 pagine**, una forma ciascuna, lette con `curl`; generatore
e pagine in `~/.cache/activemind-pascal-toolchains/work/psp-probe/`. Compilano: record, enumerazioni, insiemi,
`in`, array statici e dinamici, `with`, `goto`, `try…except`/`finally`, `case`, i cicli, `Result`, `forward`,
`out`/`var`/`const`/array aperti, costanti non tipizzate, tipi procedurali, `@Proc`, `Variant`, `Int64`.
Rifiutate: classi/interfacce/object, `class of`, puntatori, subrange, `type T = type X`, generics, record
varianti e con metodi, `packed`, `file`, `string[N]`, `absolute`, array a più indici, `raise`, `on E: T do`,
`for…in`, `+=`, `inherited`, `asm`, routine annidate, parametri di default, costanti tipizzate, ogni direttiva
diversa da `forward`, `of object`, operatori, `uses`, `resourcestring`, `threadvar`, `property`, `<%= %>` vuoto.

**Come.** `PspScriptSubsetAnnotator`, non guardie in grammatica: sono costrutti interi per cui la grammatica
costruisce già un nodo, quindi si nominano («Pascal Script does not accept pointer types») invece di fallire
come errore di sintassi al loro interno, e `Pascal.bnf` resta fermo. È una deviazione dichiarata dal meccanismo
dell'ADR-0005 (guardia + lexer): là il dialetto *aggiunge* forme che devono poter essere lette; qui toglie soltanto.

**Due cose scoperte.** (1) La piattaforma sceglie gli annotator dalla lingua dell'**elemento**, non del file:
registrato per «Pascal Server Pages» non veniva mai chiamato, perché gli elementi di una pagina sono di «Object
Pascal». È registrato lì e guarda solo i `PspFile`; un test verifica che una unit non sia giudicata. (2) Il
builder trasforma ogni token saltato in `PsiWhiteSpace` e ne perde il tipo: `<%=` si riconosce dal testo.

**Test:** `PspScriptSubsetTest`, le due metà della misura (22 pagine pulite, 30 con errore). **Non coperto,
misurato come rifiutato:** `Exit(valore)`, l'assegnazione al nome della funzione, `&nome`, un'etichetta mai
posta, una dichiarazione in `<% %>` — in `docs/ROADMAP.md`. I nomi (`Pointer`, `TObject`, `Text`) restano
silenziosi per decisione dell'owner.

## 2026-12-07 — 1.48.0: le pagine Pascal Server Pages

Rilascio chiesto dall'owner subito dopo il push dei due commit delle pagine. Contiene anche la minima di
PasBuild (1.10.0), che era sotto «Unreleased». Gate sul commit di rilascio: suite con la RTL vera,
`fpcIntegrationTest --rerun` con i quattro strumenti, `verifyPlugin` sulle tre build, `buildPlugin`; risultati
in `~/.cache/activemind-pascal-toolchains/work/gate-1.48.0/`. **Corpus non rieseguito**: né `Pascal.bnf` né
`Pascal.flex` sono cambiati dalla 1.47.0, i numeri restano quelli. **Non eseguito, dichiarato:** l'installazione
dello ZIP nell'IDE in uso e la prova a mano di una pagina (colori dei due linguaggi, completamento HTML, Invio
e commenti dentro un blocco): è dell'owner, come per la 1.47.0; un difetto si corregge in avanti.

## 2026-12-07 — Documentazione allineata alla 1.48.0

Le pagine erano descritte solo dove un utente le cerca (changelog, guida, README, roadmap). Aggiunte dove le
cerca chi lavora al codice: regola 0-bis 20 nel contratto e `.claude/rules/psp.md` (formato, misura su Pascal
Script, le trappole pagate), `ARCHITECTURE` (layer A), `SCOPE` §3.2, `TESTING` (come si prova una pagina),
`VERIFICATION` §8.7 (API dei linguaggi template, cosa è deprecato o sperimentale lì), `TROUBLESHOOTING` §28.31,
`GRAMMAR-COVERAGE`, `PLUGIN-XML`, le note della grammatica e la skill. Solo testo: nessun test rieseguito.

## 2026-12-10 — Il completamento degli oggetti del server nelle pagine (verso la 1.49.0)

**Chiesto dall'owner**: «il completamento automatico nell'editor per le pagine PSP per gli oggetti disponibili
(Application, Request, …)». Rovescia la decisione del 2026-12-07 («non inventare un elenco»): l'owner ha scelto
un elenco **incluso nel plugin** e che i nomi sconosciuti restino in silenzio.

**Da dove viene l'elenco.** Non a memoria: `ScriptOnUses` in `src/pspengine.pas` del server (commit c089623) è
l'unico punto che registra ciò che una pagina può nominare — 21 funzioni, sette classi (`TPspRequest`,
`TPspResponse`, `TPspServer`, `TPspSession`, `TPspApplication`, `TPspQuery`, `TPspDB`), sei variabili.
Trascritto in `resources/psp/PspServerApi.pas`, una unit di sole dichiarazioni mai compilata. Le forme d'uso
sono state servite da `pspd --dev` (`Request['a']`, `Session['k'] := 1`, `DB.Query(…).FieldName(0)`,
`Response.Cookies['a'] := 'b'`): compilano; `Session.SessionID := …` risponde «Read-only property»,
`I := Response.Expires` «Write-only property».

**Come arriva alla pagina.** Dichiarazioni vere, non nomi: il completamento dei membri, Parameter Info e la
scheda leggono una dichiarazione. `PspServerApi` (servizio di progetto) legge la risorsa una volta in un albero
Pascal non indicizzato; `PascalFile.ownCompiler` — il compilatore di UN file quando non è quello del progetto
— lo porta nella camminata di scope (`PascalScopes.visibleDeclarations`), dopo le dichiarazioni della pagina.
Nessuna scorciatoia nel completamento: passa da resolve, quindi Ctrl+B e i tipi in catena funzionano con il
codice che c'era.

**Il difetto della 1.48.0 trovato strada facendo** (segnalato anche da una nota a lato, letta dal codice; qui
riprodotto con un test rosso): in una pagina il completamento offriva i nomi delle altre unit del progetto e
quelli di Free Pascal. Accettarne uno poteva scrivere `uses X;` nella pagina, che Pascal Script rifiuta. Con
i sorgenti FPC configurati la pagina vedeva anche `System`, e le classi del server avrebbero ereditato `Free` da
`TObject` (misurato: «Unknown identifier 'FREE'»). Ora lo stadio cross-unit, le unit implicite e il `TObject`
implicito si fermano davanti a un file con un compilatore suo.

**I builtin, misurati.** 192 pagine-sonda, una per nome: tutto ciò che `uPSCompiler.pas` registra più l'elenco
di Free Pascal. Compilano 36 tipi e un centinaio fra routine e costanti (`IntToStr`, `StrToIntDef`, `PadL`,
`Trim`, `VarIsNull`, `RaiseException`, `Ord`, `Chr`…). **Rifiutati**: `WriteLn`, `Format`, `TObject`, `Pointer`,
`Real`, `TDateTime`, `Exception`, `Odd`, `Random`, `Sqr`, `MaxInt`, `StringReplace`, `IntToHex`, `AnsiChar`,
`VarIsClear`, `varUString`… Sorprese: `StrGet2` compila e poi «Cannot Import»; `Assigned(array)` è «Type
mismatch» (lasciati fuori entrambi). Pagine e risposte in `work/psp-probe/names/` e `names-result.json`.

**Scoperto per via: dopo una chiamata il popup era vuoto in ogni file Pascal.** `DB.Query('c','s').` non
offriva nulla, e nemmeno `Data.Query('a').` in una unit: la foglia prima del punto era `)`, il suo genitore
la lista degli argomenti, che non nomina nulla. Corretto in generale (commit a parte): il ricevitore è il nome
chiamato. `(Expr).` resta vuoto come prima — limite preesistente, non toccato.

**Parole chiave.** In una pagina non c'è un `BLOCK`, quindi il popup offriva solo le parole di dichiarazione:
`while` mancava. Una lista sola per le pagine, senza le parole delle forme rifiutate.

**Test:** `PspServerApiTest` (11), rossi prima in 8; `testTheDeclarationsAreTheOnesTheServerRegisters` è
opt-in (`PSP_SERVER_SOURCE`) e una mutazione (tolto `Flush` dalla risorsa) lo ha reso rosso.
`PascalCompletionTest.testMembersAreOfferedAfterACall`. Suite con la RTL: 1526 verdi.

**Non fatto, dichiarato:** i bean del sito, `before.psp`, gli include; la segnalazione dei nomi sconosciuti;
la prova nell'IDE (popup su `Request.`, navigazione al file dell'API, che è un file leggero non su disco: che
si apra in una scheda è atteso, non visto). Sotto un progetto Blaise la risorsa è letta con il dialetto del
progetto: oggi passa, e ogni guardia futura di dialetto va provata anche su di essa.

## 2026-12-10 — 1.49.0: gli oggetti del server completati nelle pagine

Commit `80ecf22` (membri dopo una chiamata) e `69cc809` (oggetti del server, e il completamento che non rompe
più la pagina). Gate sul commit di rilascio: suite con la RTL vera e `PSP_SERVER_SOURCE` (1526 verdi, 32 opt-in
saltati), `fpcIntegrationTest --rerun` con i quattro strumenti (32/32: 7 + 6 + 10 + 9), `verifyPlugin`
`Compatible` su 262.8665.337, 262.11879.100 e 263.7307.200 senza righe di API deprecate, `buildPlugin`;
risultati e ZIP in `~/.cache/activemind-pascal-toolchains/work/gate-1.49.0/`. **Corpus non rieseguito**: né
`Pascal.bnf` né `Pascal.flex` sono cambiati. **Non eseguito, dichiarato:** l'installazione dello ZIP nell'IDE
in uso e la prova a mano (popup su `Request.`, Ctrl+B verso il file dell'API): è dell'owner. **Né tag né
push**: non richiesti.

## 2026-12-10 — Il wizard chiede compilatore e strumenti (verso la 1.50.0)

Richiesta dell'owner: creare un progetto scegliendo cartella, compilatore, PasBuild. Il wizard c'era, ma
scriveva sempre `{$mode objfpc}`, non sapeva di Blaise e un `project.xml` senza `<compilers>`: un progetto
Blaise creato così sarebbe tornato Free Pascal al primo import.

**Forma.** La pagina raccoglie un `PascalProjectRequest`; cosa significa lo decide `PascalNewProject`
(`create`, `configure`, `runPlans`), che non ha bisogno di wizard, progetto o IDE: è lì che stanno i test.
`PascalToolProbes` dà le stesse parole al pulsante *Test* del wizard e alla pagina delle impostazioni.

**Misurato con gli strumenti veri prima di scrivere** (`work/wizard-probe`): Blaise 0.16.2 accetta programmi
e unit con o senza direttiva di modo — i sorgenti Blaise nascono senza; PasBuild 1.11.1 costruisce programma
singolo, libreria e due moduli (`core` libreria, `app` che la usa) sia con fpc sia con `--compiler <blaise>`;
il profilo `debug` della radice arriva ai moduli sotto fpc (`-g -gw3 -O-` nel log di `app`); sotto Blaise
quelle opzioni non compaiono, quindi un progetto Blaise non ha il profilo.

**Regole del contratto.** Niente modulo dal wizard (0-bis 3): il wizard scrive file e impostazioni, e
`PascalPendingFile.configurationChanged` chiede all'attività di apertura la chiamata che 0-bis 14 impone dopo
aver scritto `compilerKind` e `mode`. Il pulsante *Test* gira su un thread del pool e torna con la modalità
del dialogo (`ModalityState.stateForComponent`): `runProcessWithProgressSynchronously` è `@Obsolete` su 262
e 263 e non si usa. La visibilità delle righe dipende dai combo con due `ComponentPredicate` scritti a mano.
`javap` su 262 e 263: `ComponentPredicate`, `and`/`not`/`selected`, `Row.visibleIf/enabledIf`,
`ModalityState.stateForComponent`, `RunManager.createConfiguration(String, ConfigurationFactory)` puliti.

**Test.** `PascalNewProjectTest` (11), `PascalProjectScaffoldTest` (+3), `PasBuildScaffoldTest` (+4);
mutazioni rosse: tolto `<compilers>`, tolta la scrittura di `compilerKind`. Integrazione, +5 (37 con i quattro
strumenti): fpc costruisce ed esegue il programma del wizard nei due modi e la unit di libreria; Blaise il suo
programma e la sua unit; PasBuild la libreria e i due moduli con fpc (con il profilo `debug` deciso dal
planner) e le tre forme con il binario Blaise configurato. Suite con la RTL: 1549, nessun fallimento.

**Non eseguito, dichiarato:** la pagina (righe che compaiono e spariscono, il pulsante *Test*, il Browse) e
l'apertura del progetto creato — modulo, import PasBuild, run configuration selezionata — si vedono solo
nell'IDE: `runIde` è dell'owner. Corpus non rieseguito: grammatica e lexer non toccati.

## 2026-12-10 — 1.50.0: il wizard con compilatore e strumenti

Commit `3006aba`. Gate: suite con la RTL vera e `PSP_SERVER_SOURCE` (1549, nessun fallimento, 37 opt-in
saltati) eseguita sul commit della funzione — il commit di rilascio cambia solo versione e documenti —,
`fpcIntegrationTest --rerun` con i quattro strumenti (37/37: 9 + 6 + 12 + 10), `verifyPlugin` `Compatible` su
262.8665.337, 262.11879.100 e 263.7307.200 senza righe di API deprecate, `buildPlugin`; risultati e ZIP in
`~/.cache/activemind-pascal-toolchains/work/gate-1.50.0/`. **Corpus non rieseguito**: grammatica e lexer non
toccati. **Non eseguito, dichiarato:** `runIde`, l'installazione dello ZIP nell'IDE in uso e la prova a mano
del wizard nelle sue combinazioni. **Né tag né push**: non richiesti.

## 2026-12-10 — Sintassi Blaise, verso la 1.51.0: il corpus largo e la prima cosa che ha trovato

**Corpus largo.** Il «165 su 165» del corpus Blaise misurava RTL e stdlib, che non usano metà della lingua.
`work/widen.py` prende i sorgenti di Blaise master (compilatore, stdlib, strumenti, gli esempi dei due
manuali) e del progetto `pascalscript/blaise`, e tiene solo ciò che `blaise --check` **0.16.2** accetta:
490 file su 795 (205 scartati sono i test del compilatore di master, che vogliono la stdlib di master).
Linea di base: fpcsrc 5129/7595 puliti (17 325 error element), Blaise 165/165, largo 471/487 con 30 error
element. `work/corpora.sh` ora misura i tre, fuori da `build/`.

**Trovato per primo, e non è di dialetto:** `WriteLn(D:0:2)` — larghezza e decimali dopo un argomento — era
un errore di sintassi **anche per Free Pascal** (dieci dei sedici file sporchi del corpus largo erano esempi
del manuale che stampano un numero). `argumentList` ora legge `expr writeFormat?`; `writeFormat` è un nodo
suo, così le espressioni figlie dirette della lista restano gli argomenti. Fixture compilata con fpc 3.2.3.
`stubVersion` 24. fpcsrc: **5178** puliti (+49), 17 158 error element; largo 478/487.

**`var` nel corpo di una classe (generale, non di dialetto).** `private var FA: Integer;`, `public var …`:
fpc 3.2.3 lo accetta, Blaise lo scrive (`private static var`), il plugin lo rifiutava e con lui l'intero corpo.
La parola è un membro a sé; i campi dopo sono campi normali. **Trappola pagata subito:** presa a vista, la
parola faceva inghiottire a una classe ancora senza `end` la sezione `var` della unit
(`PascalHelperTest.testTruncatedHelperRecovers` rosso). `<<memberVarWord>>` la prende solo se, leggendo avanti
per indice grezzo (lineare, 8000 token), il corpo si chiude con `end` prima di un `begin`, di
`implementation` o della fine del file. `stubVersion` 25. fpcsrc 5188 puliti (+10), 17 122; largo 479/487.

**Blaise, membri statici.** Misurati su 0.16.2: `private static var`, `strict private static var`,
`public static const`, `public static` prima dei metodi, `static property`, `static function` in un record,
`property` come nome di campo (un record di `x11.pas`). Rifiutata dalla 0.16.2, quindi fuori: la sezione
`static` nuda («Expected ':'»). Le sezioni passavano già come parole di visibilità seguite da `var`/`const`;
mancavano `static property` (`staticModifierWord` ora accetta `property` dopo di sé) e il campo `property`,
che è un token rimappato a identificatore solo sotto Blaise e solo davanti a `:` o dopo un punto. Sotto Free
Pascal restano errori (test). `stubVersion` 26. fpcsrc **identico** (5188 / 17 122); largo 480/487.

**Blaise, attributi fuori dai membri e capture list.** Misurati: un attributo prima di un tipo e prima di
una variabile globale (`[Packed]` no: è una parola riservata); `procedure [Weak Self] ()` — la 0.16.2 vuole
`Weak` come prima parola («Expected 'Weak' in anonymous-method capture-modifier list») e poi una lista di nomi,
che sono riferimenti. **Due cose pagate.** Un attributo troncato (`[Table(`) chiudeva la sezione `type` e
perdeva ogni tipo: `sectionAttribute` recupera come una dichiarazione, dietro `&attributeStart` perché una
regola con `recoverWhile` che fallisce prima del pin è un errore. E una scelta dentro il ciclo di `varSection`
spostava 36 error element negli include Amiga di fpcsrc (17 122 → 17 086, file puliti invariati): non è «non
peggiore» che la regola chiede, quindi le variabili con attributo stanno in `blaiseVarSection`, provata prima
e solo sotto Blaise, e `varSection` è rimasta la regola di prima. `stubVersion` 27. fpcsrc **identico**.

**Blaise, lambda più ricche e `TList<>`.** Misurati: `(A: Int32) -> var T: Int32; const K = 2; begin … end`,
parametri `A: TBox<Int32>`, `A: array of Int32`, `B: Int32 = 2`, e `TBox<>.Create()`. `lambdaAhead` rifiutava
la parentesi al primo `<`, `array` o `=`; il corpo non aveva sezione locale — che entra solo dietro
`&(VAR | CONST | TYPE)`, perché `declaration` recupera e, provata su un'espressione, se la prenderebbe come
errore. `<>` è un token solo: `<<diamondAhead>>` vuole nome, `<>`, poi un punto o una parentesi, e `A <> B`
resta un confronto (test). **Scoperto per via, generale:** il ricevitore `TBox<…>` non era mai tipizzato
(l'identificatore sta nel `qualifiedName` della specializzazione, non fra i figli diretti), quindi nessun
membro dopo `>` si risolveva, nemmeno in un progetto Free Pascal; corretto in `typeOfReceiver`, con un test
in modo Delphi compilato da fpc. `stubVersion` 28. fpcsrc **identico**.

**Blaise, lexer: `sar`, `&7_55`, `{$EMBED}`.** Misurati sulla 0.16.2. `sar` lì è riservata (una variabile
`Sar` è «Expected 'begin'»), per fpc è un nome: il lexer la rende `SHR` solo in dialetto Blaise — sta dove sta
`shr`, nessuna regola nuova. L'ottale con separatori segue le altre basi (`separatedNumber`). `{$EMBED 'f'}` e
`{$EMBEDSTR 'f'}` sono l'unica direttiva che **è un valore**: come trivia lasciavano `Text = ;`. In Blaise il
lexer emette `EMBED_DIRECTIVE`, che `literal` accetta; in Free Pascal resta `COMPILER_DIRECTIVE` e la costante
è l'«Illegal expression» che fpc dice. `{$EMBEDDED …}` resta una direttiva (serve lo spazio dopo la parola).
`stubVersion` 29. fpcsrc **identico**.

**Blaise, rifiuti — dichiarazioni.** 44 forme misurate con `blaise --check` 0.16.2; 20 di quelle che rifiuta il
plugin le leggeva pulite. Scelta: non una guardia che fa fallire la regola (l'errore generico arriva lontano e la
dichiarazione si perde), ma controlli a larghezza zero che riescono sempre e lasciano l'errore *con il motivo*
(`<<refusedByBlaise "…">>`, `classMemberCheck`, `routineDirectiveCheck`, `propertyAccessorCheck`,
`classModifierCheck`, `untypedParameterCheck`), come già `callParensCheck`: il membro resta un membro, con il
suo nome. Le direttive rifiutate sono quelle misurate una per una (`stdcall`, `safecall`, `register`, `pascal`,
`dynamic`, `message`, `export`, `far`), non il complemento di una lista bianca. Un parametro senza tipo è lecito
solo in una lambda: il controllo guarda se la lista finisce in `->`. `class abstract`: Blaise legge `abstract`
come nome di campo; il plugin lo leggeva come parola di sezione. **Il corpus ha fermato un falso positivo:** il
primo giro segnava `class operator` — l'unico `class` che Blaise ha — in `numerics.decimal.pas` e
`numerics.money.pas` (165 → 163 puliti, e `PascalBlaiseOmissionsTest` rosso); il controllo ora si ferma davanti
a `operator`. È il motivo per cui un rifiuto si misura anche sui sorgenti che il compilatore accetta. Già
rifiutati da prima: `class var`, `bitpacked`, `absolute`, record varianti, `operator` globale, helper.
`stubVersion` 30. fpcsrc **identico**, Blaise 165/165, largo 487/487.

**Blaise, rifiuti — istruzioni, espressioni, nomi.** 50 forme misurate. Già rifiutate dal plugin: `with`,
`goto`/`label`, `+=`, `otherwise`, `raise … at`, `**`, `inherited` nudo, `for var`, `var N := 1`. Lette pulite e
ora segnate, con lo stesso schema a larghezza zero: `+` unario; `Exit()`, `Break()`, `Continue()` con parentesi
vuote (`Exit(1)` è lecito, `Loop.Break()` è una chiamata: test); `var A, B: T` fra le istruzioni; un nome
dichiarato `Exit`, `Break`, `Continue`, `virtual`, `override`, `external` (variabile, campo, parametro,
costante, tipo) — riservati in Blaise ma lasciati identificatori nel lexer, che le istruzioni e le direttive
vogliono così. **Non coperto:** una *routine* con uno di quei nomi (`procedure Break()`, che Blaise rifiuta con
«Expected method name»): il nome sta in un `qualifiedName` condiviso con ogni riferimento. `stubVersion` 31.
fpcsrc **identico**, Blaise 165/165, largo 487/487.

**Blaise, nomi.** `Supports(Obj, IFoo)` misurato senza `uses`: OK, entra in `BlaiseBuiltins`. `New` e `Dispose`,
che il piano ipotizzava, **non esistono** nella 0.16.2 («Undeclared procedure 'New'»): restano fuori, con un
test che li vuole irrisolti. `FillChar` resta: il compilatore lo conosce quanto basta a dire «use FillByte».

**Blaise, lato editor.** Quattro punti leggevano ancora Free Pascal in un progetto Blaise. (1) Le parole chiave
del completamento erano due liste fisse: ora `PascalCompilerDriver.completionKeywords` le filtra — fuori `with`,
`resourcestring`, `object`, `library`; dentro `sar`, `static`, `reference`. (2) Il postfix `.with` scriveva un
errore: spento nel suo `Condition`. (3) `static`, `reference` (prima di `to`) e `Weak` (in testa a una capture
list) sono colorati dall'annotator dove il parser li ha letti come parole — nessuna domanda sul dialetto: solo
in un file Blaise il parser li legge così. (4) `PascalIdentifiers` chiedeva al lexer Free Pascal: ora prende
il dialetto del file (`dialectOf`), e in Blaise rifiuta anche le sei parole riservate che il lexer lascia
identificatori. Mutation check: tolte le quattro correzioni, quattro test rossi. Restano con il default Free
Pascal i due dialoghi che validano mentre si scrive (`PascalNewClassDialog`, `PascalNewMemberDialog`): il
piano che segue rifiuta comunque con il dialetto giusto.

**Blaise, skeleton.** I template scrivevano `{$mode objfpc}{$H+}` e `Integer` in ogni progetto: Blaise ignora la
prima e rifiuta il secondo («Unknown type 'Integer'»). File template: due skeleton Blaise accanto a quelli di
Free Pascal, scelti da `PascalFileTemplates` (File | New e New Class). Live template: un contesto figlio
`OBJECT_PASCAL_BLAISE` (`baseContextId`), così i dodici template uguali restano uno solo, e i quattro che
differiscono si spengono lì (`value="false"`) e hanno la loro grafia Blaise in un secondo gruppo, stessa
abbreviazione. Nessuna API nuova: `TemplateContextType` e l'EP `liveTemplateContext` erano già in uso (letto
dagli XML dei jar 262 e 263).

**Blaise, tipo del parametro di una lambda** (aperto di ROADMAP). `U := B -> B.Count`: `B` non ha tipo scritto,
quindi `B.` non offriva nulla. `PascalLambdaParameters` lo legge dal tipo dichiarato dall'altra parte —
variabile, campo, proprietà o parametro a sinistra di `:=`, o la variabile che la lambda inizializza — seguendo
gli alias fino a `reference to function(…)`. Sconosciuto, non indovinato: lambda passata come argomento;
numero di parametri diverso; `(N, S) ->`, che è **un** elemento con due nomi, quando le due posizioni hanno
tipi diversi (test). Il primo fixture aveva un `var` di blocco nel corpo del programma, che la 0.16.2 rifiuta
(«only allowed inside a routine»): corretto prima del commit — la misura precede il test anche quando il test
è già verde.

**Blaise, schede di documentazione** (aperto di ROADMAP). Sotto Blaise `Ctrl+Q` su un nome fornito non mostrava
nulla, per decisione: le schede descrivono Free Pascal. `BlaiseBuiltinDocumentation` ne ha di proprie, e **ogni
frase è misurata eseguendo un programma compilato con la 0.16.2**: `SizeOf` dei tipi (`Int`, `UInt`, `Float` =
8 byte su linux-x86_64), `MaxInt` = 9223372036854775807, `Pos('b','abc')` = 1 e `Copy('abcd',2,2)` = 'cd' — le
stringhe sono **a base zero** e `S[0]` è un numero —, `Round(2.5)` = 2, `GetMem` è una funzione. Sono le
differenze che il testo di Free Pascal avrebbe sbagliato. 75 nomi su ~140: chi non è stato misurato non ha
scheda (test), e nessuna scheda sta fuori dalla tabella dei nomi (test). Le firme mostrano la forma della
chiamata, non tipi che nessuno ha letto dal compilatore.

**Blaise, direttive — misurate, non decise** (§0.3). Sulla 0.16.2: `{$IFDEF}`/`{$IFNDEF}`/`{$ELSE}`/`{$ENDIF}`/
`{$DEFINE}`/`{$UNDEF}` funzionano, e il plugin li legge uguale. `{$IF expr}` è **ignorata**: il corpo di
`{$IF 1 > 2}` viene compilato («Bare reference to 'this'…» su testo che il plugin, valutando l'espressione come
fpc, collassa in ramo morto e mostra pulito). `{$IFOPT}` idem. `{$I file}` e `{$INCLUDE file}` sono ignorate
in silenzio — nemmeno un file mancante è un errore — mentre il plugin ne fa un riferimento d'include.
`(*$IFDEF*)` non è una direttiva ma un commento. La grammatica di master (0.17) dichiara `{$IF}`, `{$IFOPT}`,
`{$ELSEIF}`, `{$IFEND}` e l'include **errori** (ADR-0115, ADR-0140 di Blaise). Due strade — leggere come la
0.16.2 (rami sempre vivi, include inerte), o segnalare la direttiva in un progetto Blaise anticipando la 0.17
— e la scelta cambia cosa l'editor mostra grigio: è dell'owner, portata nel rapporto e in ROADMAP. Niente è
stato cambiato.

**Corpus largo.** `work/widen.py` raccoglie i sorgenti Blaise che usano davvero il linguaggio (test del
compilatore, esempi del manuale e della guida di porting in `blaise-master`, i sorgenti Blaise dell'owner),
li passa a `blaise --check` 0.16.2 e tiene i 487 accettati (270 861 righe). 471 puliti all'inizio della
1.51.0, 487 alla fine; il corpus della release (RTL + stdlib, 165 file) era a 165 dall'inizio e non vedeva
nessuna di queste forme. Non è nel repository: i sorgenti non sono nostri.

**Gate 1.51.0** (2026-12-10, risultati in `work/gate-1.51.0/`). Suite con `FPC_SOURCE_DIR` e `PSP_SERVER_SOURCE`:
1598 test, 0 falliti, 37 saltati (i 37 d'integrazione, che girano nel loro task; `PascalRtlIntegrationTest` 7
eseguiti). `fpcIntegrationTest --rerun` con i quattro strumenti: 37/37 (fpc 9, gdb 6, PasBuild 12, Blaise 10).
Verifier `Compatible` su 262.8665.337, 262.11879.100, 263.7307.200, nessuna riga di API deprecate, sperimentali
o interne. Corpus: fpcsrc 5188/7595 (68,31%), 17 122 error element; Blaise 165/165; largo 487/487; nessuna
eccezione, nessun file abbandonato. **Non eseguiti:** `runIde`, l'installazione dello ZIP nell'IDE 2026.3 con
il contatore «Plugin to blame», il passaggio manuale su un progetto Blaise — sono dell'owner. Nessun push,
nessun tag.

**Blaise, direttive — decise e fatte** (owner, 2026-12-10: «la 2, segnalare con avviso»). Rimisurato il modello
prima di scrivere, un programma per forma con un `Bad()` non dichiarato come testimone (`work/dialect/dir/`, 26
casi). La 0.16.2 non «valuta sempre vero» un `{$IF}`: **non lo legge**. Conosce sei direttive (`IFDEF`, `IFNDEF`,
`ELSE`, `ENDIF`, `DEFINE`, `UNDEF`, fra graffe) e ogni altra non apre né chiude nulla: l'`{$ENDIF}` scritto per
un `{$IF}` chiude l'`{$IFDEF}` che lo contiene (il testo dopo è compilato), e un `{$ELSE}` rimasto senza
apertura spegne il testo fino all'`{$ENDIF}` — quindi di `{$IF c} A {$ELSE} B {$ENDIF}` Blaise compila `A` e
salta `B`, qualunque sia `c`. Ignorate anche `{$ELSEIF}`, `{$IFEND}`, le grafie Mac (`IFC`, `ELSEC`, `ENDC`,
`DEFINEC`, `UNDEFC`), `{$MODE}`, `{$I file}` e la forma `(*$…*)`. «Rami vivi» preso alla lettera avrebbe
mostrato vivo `B`, che non viene compilato: l'evaluator segue il compilatore
(`PascalConditionalConfiguration.symbolConditionalsOnly`, `BlaiseDirectives`), e lo scostamento dalla frase
della decisione è stato detto all'owner durante il lavoro. `BlaiseIgnoredDirectiveAnnotator` mette un WARNING
su ogni direttiva saltata che un lettore prenderebbe per condizionale, definizione o include; non su
`{$MODE}`, `{$R-}`, `{$I+}`. `PascalIncludes` non compone più un include in un file Blaise (la navigazione sul
percorso resta). Non imitato: un `{$IFDEF}` non chiuso, che Blaise salta fino a fine file — mentre si scrive
ingrigirebbe tutto il resto. `stubVersion` 32: nessuna grammatica, ma cambiano i rami morti e quindi gli stub
dei progetti Blaise. Corpora identici (5188 / 17 122; 165/165; 487/487). Dieci test, otto rossi prima.

**1.51.0, passaggio dell'owner** (2026-12-10, dopo push, tag e release GitHub). L'owner ha installato lo ZIP
nell'IDE in uso e provato un progetto Blaise: «funziona». Quello che il gate dichiarava non eseguito è quindi
eseguito per l'installazione e per il progetto Blaise. Non riferiti, e quindi non dati per fatti: il contatore
`grep -c "Plugin to blame"` di `idea.log`, `runIde`, la pagina del wizard nelle sue combinazioni, il popup su
`Request.` in una pagina `.psp`.

**Pagine `.psp`: il compilatore è l'interprete del server, non più Pascal Script** (owner, 2026-12-19: «fino
alla versione attuale del plugin seguiamo fpc e blaise. Dalla prossima release solo Blaise», letto — e detto
nella sessione — come riferito alle sole pagine: Free Pascal per i file `.pas` non è toccato). Origine: l'elenco
«da segnalare a chi mantiene il plugin» in fondo a `doc/NEXT_SESSION.md` del server; `doc/en/TECHNICAL.md` dice
il resto: su `main` le pagine le esegue `pspscript.pas`, scritto in Blaise, e Pascal Script è rimasto sul ramo
`fpc`. La regola 0-bis 20 nominava un compilatore che il server non usa più, e il confronto
`PSP_SERVER_SOURCE` leggeva `src/pspengine.pas`, che non esiste più (`motore/src/main/pascal/`).
Misurato sul `pspd` del server a 13c99c6 (`pspd/target/pspd --dev`, una pagina per forma e per nome; pagine e
risposte in `work/psp-probe-blaise/`): 159 forme, 190 nomi. Rispetto a Pascal Script **non compilano più**
enumerati, insiemi (tipo e `[a, b]`), `in`, array a lunghezza fissa, `with`, `goto` e `label`, tipi procedura e
`@P`; **compilano** le classi (campi, metodi, costruttori, `class(Base)`, `virtual`, `override`, `abstract`,
`inherited`, `is`, proprietà senza indice, `private`/`protected`/`public`, anche `strict` e `published`), le
costanti tipizzate, l'assegnazione al nome della funzione. Restano rifiutati puntatori, intervalli, generici,
`raise`, `on E`, `for … in`, routine annidate, parametri con default, `uses`…; nuovi rifiuti delle classi:
metodi e variabili di classe, costanti nella classe, distruttori, proprietà con indice, `as`, helper, `class
abstract`/`sealed`, direttive diverse da `forward`/`virtual`/`override`/`abstract`. Rifiutati e **non**
segnalati, perché l'albero non li mostra: `T(O)`, due routine omonime, `class(TObject)`, `&nome`, una costante
record, un'istruzione in `<%! %>`; e `{$IFDEF}`, che l'interprete legge come commento. Nomi: 21 tipi primitivi
(il `case` di `ParseType`), 24 builtin (`FindBuiltin`); non ci sono più `Variant`, `PadL`, `Sqrt`, `Pi`,
`Succ`, `SizeOf`, le funzioni delle eccezioni, `Now`, `Date`.
Fatto: `PspScriptSubsetAnnotator` riscritto sulla misura, con le due tabelle di `PspScriptSubsetTest`
**generate** dalla tabella della sonda (59 accettate, 61 rifiutate); `PspScriptCompiler`/`PspBuiltins` con i
nomi e le parole chiave dell'interprete; `PspServerApi.pas` ritrascritta (date come record con campi e metodi,
`FieldDate`…, tolte `Now`, `Date`, `ParseDateTime(fmt, s)`, `IsDate(fmt, s)`); il confronto con il server
rilegge le liste nuove e copre anche builtin e tipi primitivi — confronta i **nomi**, non le firme, che vengono
dal manuale e da `DateUtils`. La radice della pagina apre una dichiarazione anche su `constructor`: il corpo
di un costruttore era «Unexpected 'constructor'». Una dichiarazione in un blocco `<% %>` è ora segnalata
(misurata: var, const, type, procedure, function). I nomi delle classi (`PspScript…`) restano: il file del
server si chiama `pspscript.pas`.
Due difetti trovati per strada. (1) `LocalNow(SystemOffset()).Date.` non completava: il sintomo era in una
pagina, la causa nel motore di ogni file Pascal — `precedingReceiverOf` prendeva per ricevitore la lista degli
argomenti, che non ha un nome, e la catena taceva dal secondo anello dopo una chiamata (`F(x).A.B`,
`O.M(x).A.B`). Ora salta la lista e tipizza il nome chiamato; fixture compilata con fpc 3.2.3
(`PascalMemberResolveTest.testAChainThroughACallIsTyped`). (2) Il messaggio mostrava `''raise''` con gli
apici doppi: il nome della forma entra in `{0}` senza passare da `MessageFormat`. Dalla 1.48.0, mai asserito.
Mutation check: tolta la correzione della catena, la regola di `with`, quella delle dichiarazioni in `<% %>` e
una funzione da `PspServerApi.pas`, cinque test rossi. `Pascal.bnf` non toccato, `stubVersion` invariato (una
pagina non ha stub: `PspFileElementType` è un `IFileElementType`). **Non fatto:** `before.psp` e
`<!--#include-->` (restano in ROADMAP, e pesano di più ora che le classi condivise del sito stanno lì), il
controllo della visibilità (`private` sul server vale per la sola classe), le variabili di `pspbean`; nessun
bump di versione, nessuna release; `verifyPlugin`, `fpcIntegrationTest` e l'IDE non eseguiti.

**1.52.0, gate** (2026-12-19). Suite con la RTL e `PSP_SERVER_SOURCE`: 1612 verdi, 37 opt-in saltati.
`fpcIntegrationTest --rerun` 37/37 (fpc 3.2.3, gdb 18.1, PasBuild 1.11.1, Blaise 0.16.2 — non il Blaise 0.17 con
cui è compilato il server delle pagine, che il plugin non prova). `verifyPlugin` `Compatible` su 262.8665.337,
262.11879.100 e 263.7307.200, senza righe su API deprecate, sperimentali o interne. ZIP in
`work/gate-1.52.0/`. Corpus non eseguito: `Pascal.bnf` non è cambiato. **Non eseguiti, dell'owner:**
l'installazione dello ZIP nell'IDE in uso, una pagina con una classe e una data, il contatore «Plugin to
blame» (1 prima del gate), `runIde`. Nessun push, nessun tag.

**1.52.0, passaggio dell'owner e pubblicazione** (2026-12-19). L'owner ha installato lo ZIP nell'IDE in uso e
riferito «tutto bene»; poi push, tag `v1.52.0` su 7b19b6c e release GitHub con lo ZIP del gate. Letto in
`idea.log`: il plugin caricato è la 1.52.0; il contatore «Plugin to blame» è passato da 1 a 2, e la riga nuova
(23:20:38, al riavvio per l'installazione) incolpa **MCP Server 263.9005.85** di JetBrains («Not connected»),
non questo plugin; nessuna riga SEVERE con `com.activemind` dopo l'installazione. Non riferito in dettaglio, e
quindi non dato per fatto: quali pagine e quali forme sono state provate. **Trovato leggendo il log:** l'IDE in
uso è ora la 2026.3.2 (`263.9005.84`), che non è nella matrice del verifier (`platformVerifyVersions` risolve
«2026.3» in `263.7307.200`): la prova a mano su quella build c'è stata, `verifyPlugin` no. Da aggiungere alla
matrice (§2.2).

**La 2026.3.2 entra nella matrice del verifier** (2026-12-20). L'IDE in uso era passato a `263.9005.84` senza che
`platformVerifyVersions` lo seguisse: trovato leggendo `idea.log` per il gate della 1.52.0, non cercandolo.
Aggiunta `2026.3.2` (la `2026.3` = `263.7307.200` resta); `verifyPlugin` sulla 1.52.0: `Compatible` su tutte e
quattro le build, nessuna riga «usages of deprecated/experimental/internal API». Il conteggio grezzo
`grep -ci "deprecated\|experimental\|internal"` del log dava 14: sono nomi di file dell'IDE appena scaricato
(`jdk.internal.*`, `intellij.internal.jcef.jar`), non usi di API — al primo giro su una build nuova quel numero
si legge, non si confronta con zero. Solo il verifier: suite e integrazione non rieseguite (nessun codice
cambiato), `javap` sui jar della build nuova non fatto.
