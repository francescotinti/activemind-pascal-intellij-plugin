---
name: activemind-pascal-workflow
description: Use for any work in the Active Mind Object Pascal IntelliJ plugin repository — a user report, a grammar change, a resolution or completion feature, a test that will not pass, the release gate, a product decision. The project's own method, distilled from every release and closed report since 1.0 — how things are done here, with the commands; the rules themselves live in CLAUDE.md.
---

# Working on the Active Mind Object Pascal plugin

`CLAUDE.md` is the contract (what must hold). `docs/HISTORY.md` is the log (what happened). This file is
the **method**: what to do, in which order, with which command, and the trap that taught each step. Every
item below was paid for; the release that paid for it is named so the story can be read in HISTORY.

Three ideas run through everything:

1. **Reproduce before reasoning.** Ten reports in a row named the wrong subsystem. The fixture with the
   real RTL and the user's own files decides; opinions do not.
2. **The compiler and the bytecode are the authorities.** A fixture compiles with `fpc` before a grammar
   rule exists; an API's status is read with `javap`; "the platform already does X" is verified in bytecode.
3. **A green test is evidence only if it was red first**, or if removing the fix makes it red. Mutation-check
   anything that matters.

---

## Recipe 1 — A user report arrives

1. **Which build is installed?** More than one report dissolved because the IDE ran an older plugin
   (1.9.x, 1.13.1, 2026-10-31). `ls ~/.local/share/JetBrains/<IDE><version>/` — the plugin directory sits
   directly there, no `plugins/` level (path in `CLAUDE.local.md`) — or the plugin list; a version
   already on someone's machine is never reused — fix forward with a patch (1.13.1, 1.15.1).
2. **Read `idea.log` first** (Help → Show Log; grep the plugin ID, `PluginException`, `Stub count`,
   `Cannot find module entity`, `IndexNotReadyException`). It twice named the cause verbatim while the
   report pointed elsewhere (1.10.1, 1.10.3).
   Read it **whole**: `grep -n "IDE STARTED"` splits the sessions, and the owner's second session can hold a
   different failure (the hover, 1.44.1). «Suppressed a frequent exception» dedupes by *message*, so the traces
   shown are a sample: `grep "at com.activemind" | sort | uniq -c` lists every hook involved.
3. **Reproduce in a fixture with the real RTL and the user's files.** Pattern: `PascalRtlIntegrationTest`
   (opt-in, `FPC_SOURCE_DIR=/usr/share/fpcsrc`) mounts `rtl/unix/*.pp` + `rtl/objpas/**/*.inc` +
   `rtl/inc` + `rtl/linux` as project files; add the user's units with `addFileToProject`; insert the
   failing line at the reported row. If it works here, the engine is right and the gap is a trigger, a
   presentation seam or the environment (1.34.0: 63 members found, no popup; 1.35.0).
4. **Probe the parser before the resolver.** The index contains only what parsed. A throwaway
   `Zz*Test` that parses the real file and prints the first error elements with their line (and
   `DebugUtil.psiToString` for a tree) — read it from `build/test-results/test/*.xml` `system-out`, the
   console is condensed. Delete the probe before committing. (1.28.1, 1.30.0, 1.31.0)
5. **When nothing reproduces, enumerate the eliminations in writing**, then go to the environment:
   `.idea/modules.xml` + `.iml` (no module → nothing indexed), rival plugins claiming `.pas`
   (`disabled_plugins.txt`; *Pascal Flow* exists on the owner's machine), file mtime, user settings,
   dumb mode, the first reindex after a `stubVersion` bump. (1.10.2, TROUBLESHOOTING §28.12)
6. **Known answers that are not bugs:** an ancestor from a unit not in `uses` is unresolved (fpc would
   reject it too); `TObject`/RTL classes are leaves in Ctrl+H (library scope); a diagram needs the
   Diagrams plugin; `WriteLn` has no declaration (Ctrl+Q instead, 1.33.0); a condition on `Pos := Stream.Position`
   compares a **byte offset** (0, 2834, 5668…), not a record number — `Pos = 1` never holds (1.41.3 follow-up:
   replaying the user's program with the plugin's command sequence showed the debugger was right).
7. **A feature reachable only by a shortcut nobody tries is not delivered** — put it on the surface the
   user reaches first (right-click, toolbar). (1.15.1)
8. **Record the closed report** in memory `closed-reports-and-their-causes.md` (symptom → real cause)
   and in HISTORY; the list is what makes step 3 credible next time.

## Recipe 2 — Changing the grammar (`Pascal.bnf`, `Pascal.flex`)

Order, never skipped:

1. **Fixture first, compiled**: `fpc -vew fixture.pas` in the scratchpad. A construct fpc rejects does
   not enter; a distinction fpc makes (trailing `;` in record aggregates ok, trailing `,` in arrays not)
   is encoded. Two fixtures per construct: valid and truncated.
2. **Red test** in `src/test/kotlin/.../parser/` (`BasePlatformTestCase`, inline text): assert no error
   elements **and** names and resolution — a clean parse proved nothing three times (`platform`,
   `absolute`, `cdecl` became variable names: 1.29.0, 1.36.0).
3. **Rule.** Guidelines that recur: `pin` on the first token that can only mean the construct, never on
   an optional element (renumber when prepending `GENERIC?`); contextual words (`helper`, `private`,
   `cdecl`, `absolute`, `platform`…) stay `IDENTIFIER` and are matched by `<<contextualKeyword>>` plus
   lookahead on the next token; any word parsed after a declaration lives in a **public** rule (private
   rules leave tokens as direct children of the parent); `recoverWhile` predicates list every keyword
   that can legitimately follow the rule — recovery runs after a *successful* rule too (1.36.0 `uses`
   ate `initialization`); a rule with `recoverWhile` that fails before its pin is closed as an error,
   not backtracked — guard alternatives with `!(...)` (1.31.0 `!visibilityWord`).
4. **Generate and refresh the fingerprint**: `./gradlew generateParser generateLexer`, then run
   `PascalStubVersionTest`; it fails and prints the new `GRAMMAR_FINGERPRINT` — copy it into the test
   and bump `stubVersion` in `PascalStubDefinition` with a one-line KDoc reason. Also bump when *which*
   nodes get stubs or an index's contents change without a grammar change (1.13.0, 1.28.0).
5. **Corpus, compared**: `PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest`, read
   `build/reports/corpus/summary.txt`: clean share, error elements, the "worst 50". Compare with the
   previous release's numbers (ROADMAP "Where … stands"); when in doubt run the previous grammar in a
   `git worktree` on the same tree (`./gradlew prepareTestSandbox corpusTest` there). Clean share is the
   metric; error elements rising while clean files rise means out-of-scope files are now read line by
   line instead of abandoned (1.29.0, 1.31.0). Raise `CLEAN_SHARE_FLOOR` to just under the new share.
   New entrants in the worst-50 are the next faces: probe them (step 4 of Recipe 1).
6. **Diagnostics that work**: the reported error element is the *farthest* point any alternative
   reached, not the cause — bisect with one-line fixtures (1.31.0 `class property` thirty lines below
   the reported `private`); a parser hang that ignores the watchdog is a rule cycle — take a thread dump
   (`jstack`), the cycle names the rule (WP3 `routineHasBody`); a guard tried once per declaration must
   be O(1) (precompute on the builder, binary search), a scan window makes it quadratic.
7. **Residual contract** (ADR-0002): both branches of a conditional stay in the *text*; a branch the
   evaluator proves dead is one `INACTIVE_CODE` leaf (`PascalConditionalLexer`, installed by
   `PascalFileElementType` with the file's own configuration); undecidable branches are parsed on both
   sides; `{$I}` is a reference, never inlined.

## Recipe 3 — Resolution, indices, members

- **Order, first hit wins**: scope outward → members of the enclosing type / implicit `Self` → file →
  interface-visible declarations of `uses` units *and their interface include closure* (stub indices)
  → implicit `System`/`ObjPas` → builtins. The walk stops at the `PsiFile`: climbing to the directory
  parsed every file on every highlighting pass (Milestone 4).
- **Nothing scans.** Cross-file = keyed stub lookup. Index by the question that will be asked
  (`PascalHelperIndex` by extended type, `PascalAncestorIndex`): a relation stored in a stub but not
  emitted as a key is "written to disk and unaskable".
- **Performance canary**: assert `getStub() != null` on the declaring unit after resolve → type →
  member enumeration, ordered before anything that loads the AST. Timing cannot tell index from scan at
  a few hundred files (M11).
- **Names**: `A, B: Integer` is one element with two names — compare through `PascalDeclaredNames`,
  never `getName()` (bit four features: inspection, Change Signature, Extract Routine, Safe Delete).
  AST and stub compute the same name (`PascalNamedElementSupport.nameIdentifierOf`: identifierList
  first, then a direct IDENTIFIER, last segment of a qualified name).
- **Never resolve while building stubs** (§11.5); store names and *derived* facts (visibility,
  `declaresBody`, `kind`) — stubs are rebuilt on every change, they cannot go stale (1.32.0).
- **Prefer the complete declaration** over a forward one everywhere names are looked up
  (`PascalForwardDeclarations.preferComplete`; `TStream = class;` has no members). (1.31.0)
- **Only routines overload**; same-named var/const/type shadows. One collector (`PascalOverloads`)
  serves resolve and Parameter Info; Parameter Info never filters by arity.
- **Implicit receivers** (`with` expression, `TObject`) are resolved from *outside* the scope being
  built — `TObject` straight from the `System` unit — or you get `StackOverflowError` (1.32.0).
- **Unknown ≠ Error ≠ False**: return Unknown rather than guess, in types, heritage, expected type and
  conditional symbols (three-valued; strict for project units, lenient for RTL files and `.inc`).
- **Never `StubIndex.getElements` inside `processAllKeys`** (deadlock); `getAllKeys` first.
- **Whole-file scans** (directives, includes, inactive ranges) run on text with the lexer, not PSI.
- **A `PsiReferenceContributor` is not consulted on Grammar-Kit nodes**; references need a mixin.

## Recipe 4 — Completion and editor features

- **Member completion** passes the identifier *leaf* before the dot (the copy holds the dummy
  identifier); the reference's `getVariants()` returns nothing when a contributor exists (duplicates).
- **Lookups carry their declaration**: `LookupElementBuilder.create(declaration, name)` — the
  documentation card beside the popup reads `psiElement` (1.34.0). The popup on `.` is scheduled by
  `PascalTypedHandler` (`scheduleAutoPopup(editor, BASIC, condition)`): the platform fires on letters
  only. After an insert handler writes `()`, call `autoPopupParameterInfo` yourself (1.35.0).
- **Ranking never filters**: assert both that the matching candidate is promoted *and* that the rest is
  still offered; return null when overloads disagree (`PascalExpectedType`).
- **Inspections prefer silence**: anything reasoning about absence stands down through
  `PascalInspectionGuards` on a parse error, a directive, an `asm` block; `uses` usage is decided by
  name, never by resolution; never reorder `uses`.
- **Refactorings**: a pure planner (PSI in, edits + refusal reasons out) and `PascalTextEdits` applying
  bottom-up in one write command; never a Document edit then a PSI edit on the same file; copy
  signatures verbatim when generating code; insert generated code as *text* and let the parser build
  the tree (a hand-built PSI child fails the stub consistency check).
- **Actions**: a registration without `action.<id>.text` in the bundle is silently dropped from every
  menu — test through `ActionManager` (1.20.1); never rename an action id (keymaps); Diagrams actions
  are `DiagramNodeIntentionAction` with `isUndoable = false`, context menu via `UML.DefaultGraphPopup`
  in `pascal-diagram.xml` only.
- **Formatter**: `SpacingBuilder` is first-match-wins (specific `aroundInside` before generic
  `around`); never space generic brackets; assignment-like tokens go in
  `PascalTokenSets.ASSIGNMENT_OPERATORS` (formatter, data flow, expected type read it).
- **Settings shown must be honoured** and tested to change output; set language defaults where the
  platform's are Java's (`SPACE_BEFORE_COLON`).
- **Refuse rather than guess**: a feature right half the time is worse than silence (Introduce Variable
  on unknown type, accessor generation, ancestor matching by name).

## Recipe 5 — Tests

- **Inline fixtures only** (`configureByText`, `addFileToProject`); no `testData`, no golden trees.
  Fixtures must be valid Pascal — `unit Library;`, `const Label`, a body-less `register;` routine each
  hid a real defect behind a fixture error.
- **Red first; then mutation-check**: remove the fix and watch it go red; ask what mutation would fail
  it. A test that constructs the object by hand instead of obtaining it from the EP/`ActionManager`
  asserts on the wrong object (1.10.0, 1.20.1).
- **JUnit 3 runs `void` methods only**: `fun testX() = helperReturningValue()` is silently skipped.
- **The light project is shared across classes**: reset toolchain state in `setUp` and `tearDown` and
  call `PascalDefinesSettings.configurationChanged()`; pin `targetOs = "linux"`, `targetCpu = "x86_64"`;
  assert properties, not exact membership, for index-fed popups.
- **Dead branches have no PSI in a `.pas` fixture** (strict); use an undecidable symbol in an `.inc`
  fixture, or define the symbol through the settings (`PascalDeadBranchParsingTest`).
- **Threading guards are silent headless**: assert `!isDispatchThread` yourself where it matters (1.4.2).
- **Resolve tests assert the target's file and text**, not a name; `multiResolve` for overload sets.
- **Platform-driven refactoring tests**: `SafeDeleteHandler.invoke`, `ConflictsInTestsException` via
  `org.junit.Assert.assertThrows`, `runWithDisabledPreview<RuntimeException>`, compare
  `file.fileDocument.text` after undo, `TestDialogManager` from `com.intellij.openapi.ui`.
- **Auto-popup**: `CompletionAutoPopupTester(myFixture)`, `runInDispatchThread() = false`, body wrapped
  in `runWithAutoPopupEnabled`, `configureByText` via `EdtTestUtil.runInEdtAndWait`.
- **"Cannot be tested" is verified by trying to construct the object** (a `DiagramDataModel` can be;
  a `DialogWrapper` cannot). Split decision (planner) from UI applier so the decision is always
  testable; name the residual for `runIde` in the test or in HISTORY.
- **An integration test replays the plugin's order of commands**, not a convenient one, and asserts a witness
  the wrong semantics cannot produce: the 1.41.0 condition test set `I = 1` from a stopped frame and asserted
  `I`, which an assignment also leaves at 1 — green twice with the defect in (1.41.3). Run opt-in tasks with
  `--rerun` for a mutation check: without it Gradle reuses the result and says BUILD SUCCESSFUL in 2 s.
- **Opt-in suites**: `FPC_EXECUTABLE=/usr/bin/fpc GDB_EXECUTABLE=/usr/bin/gdb PASBUILD_EXECUTABLE=<pasbuild> BLAISE_EXECUTABLE=<blaise> ./gradlew fpcIntegrationTest --rerun`
  (differential, both directions against the compiler's own tables, the debugger against a real gdb, and the
  two optional tools: `PascalFpcIntegrationTest` 9, `PascalGdbIntegrationTest` 6, `PasBuildIntegrationTest` 12,
  `BlaiseIntegrationTest` 10 — **37 with all four variables; a missing variable skips its tests, it does not
  fail them**, so count them; with fpc and gdb set `test` also runs `PascalDebugLauncherTest`), `FPC_SOURCE_DIR=… ./gradlew test` (real RTL),
  `PASCAL_CORPUS_DIR=… ./gradlew corpusTest` (in a fresh checkout: `prepareTestSandbox` first).

## Recipe 6 — The gate and the release

1. **Bump `pluginVersion`** in `gradle.properties` (the verifier names the artefact).
2. **Gate, chained in one background command**, results read from the JUnit XML:
   ```bash
   FPC_SOURCE_DIR=/usr/share/fpcsrc ./gradlew test --no-build-cache
   FPC_EXECUTABLE=/usr/bin/fpc GDB_EXECUTABLE=/usr/bin/gdb PASBUILD_EXECUTABLE=<pasbuild> BLAISE_EXECUTABLE=<blaise> ./gradlew fpcIntegrationTest --rerun   # 37/37
   ./gradlew verifyPluginProjectConfiguration verifyPluginStructure verifyPlugin buildPlugin
   PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest      # only when the grammar changed
   PASCAL_CORPUS_COMPILER=blaise PASCAL_CORPUS_MAX_LINES=100000 PASCAL_CORPUS_DIR=<blaise> ./gradlew corpusTest   # with it, when a dialect rule changed
   ```
   Write the gate's logs and copied results **outside `build/`**: `clean` removes them, and the earlier
   ZIPs in `build/distributions/` with them (1.47.0). A corpus report that lists `SKIP` lines has not
   measured those files — "N of N clean" is a claim only without them.
   The verifier verdict must read `Compatible` with **no** "usages of deprecated/experimental/internal
   API" line — that line is a failure (1.5.0, 1.10.2, 1.27.0) — on **every** build of
   `platformVerifyVersions`: the matrix follows the IDEs in use, and a new IDE build is added there first.
   `NoSuchMethodError` surviving `clean` → `./gradlew compileTestKotlin --rerun` (TROUBLESHOOTING §28.14).
   The verifier does not see run-time threading rules (the 2026.3 paint-lock ban showed only in the installed
   IDE), so the gate ends in the IDE in use: install the ZIP from `build/distributions/`, exercise the change,
   and check that `grep -c "Plugin to blame" idea.log` has not grown (paths in `CLAUDE.local.md`). That pass
   is the owner's; when it has not run yet, say so (step 5).
3. **Documents, in this order**: `CHANGELOG.md` (what a user notices; "Known limit" when something
   deliberately stays out), `docs/HISTORY.md` in append (symptom → cause → why this fix → what was not
   run; annotate an earlier entry in place when a later finding falsifies it), `docs/ROADMAP.md` ("Where
   X stands" with the numbers; strike delivered items; new faces), `docs/GRAMMAR-COVERAGE.md` rows,
   `docs/VERIFICATION.md` for any API checked, `CLAUDE.md` state line and any rule a decision made
   obsolete; the corpus floor in `PascalCorpusTest`. `docs/SPEC.md` is archive. Section numbers are
   never renumbered (code comments cite them).
4. **Commit** on `feature/<topic>` — **after `git status --short`**, never a blind `git add -A`: an
   `OutOfMemoryError` in a test leaves a multi-gigabyte `java_pid*.hprof` in the project root, and the
   1.39.0 push was rejected by GitHub for it (`*.hprof` is ignored since; delete the dump as soon as the OOM
   is fixed). `feat|fix(scope): subject (X.Y.Z)`; the body is the story (symptom,
   real cause, why this fix, what was not verified). Then `git push -u origin <branch>`,
   `git push origin HEAD:main && git branch -f main HEAD`, annotated tag `vX.Y.Z` with message
   `X.Y.Z — …`, `git push origin vX.Y.Z`, then the GitHub release with the ZIP:
   `gh release create vX.Y.Z build/distributions/<zip> --verify-tag --title "X.Y.Z — …" --notes-file <notes>`
   (notes = the install line of the previous release + this version's `CHANGELOG.md` entry). Push and tags only when the owner asked (they do, per release).
5. **State what was not run**: `corpusTest` when the parser did not change, the manual pass in the
   installed IDE (`runIde` and the ZIP install, always the owner's), CI.
6. **Memory**: closed report → `closed-reports-and-their-causes.md`; platform-generic lesson → the
   `intellij-plugin-development` skill; project method → this file.

## Recipe 7 — Verifying a platform API

`javap -v -p -cp "<platform jars>" <class>` (paths in `CLAUDE.local.md`): read the annotations of the
**member you use** and the class-level block after the body; a `@Internal` in the constant pool may
belong to `EP_NAME` only. Read the member's **`Deprecated: true` attribute too** — Java's `@Deprecated`
is an attribute, not an `ApiStatus` annotation, and a grep for `ApiStatus` alone called
`XDebuggerManager.startSession` clean when it was deprecated (1.37.0). `InnerClasses` entries naming
`ApiStatus$Internal` after the closing brace are references, not class-level annotations. Forbidden: `@Internal`, `@Experimental`, `@ScheduledForRemoval`, `impl`
packages, `@NonExtendable` implementations (even in tests), copies from old plugins. Read EP names from
the jar's `*ExtensionPoints.xml` — an unknown EP is a fatal descriptor error. Look at how the platform's
own implementation uses a base class before choosing it (`JavaUmlProvider`, `UmlCategorySwitcher`).
Findings so far are tabulated in `docs/VERIFICATION.md` §4, §8 and `docs/PLUGIN-XML.md`.

## Recipe 8 — A product decision

Stop (CLAUDE.md §0.3) when a choice changes the shape of a feature or reverses a pinned contract. Put it
to the owner with the evidence (measured on the corpus or the user's files), the cost, and a
recommendation; record it as an ADR in `docs/decisions/` and in ROADMAP "Decise"; rewrite the
contradicting test *per decisione*, never silently (ADR-0002, 1.31.0). Deliver everything that does not
depend on the answer first.

---

## Symptom index (first check → fix)

| Symptom | First check | Fix / reference |
|---|---|---|
| A `.psp` page marks valid Pascal as an error, or misses a wrong name | the server's interpreter (branch `main`) is the page's compiler, Pascal Script until 1.51.0; the server's names come from `PspServerApi.pas`, a site's own stay silent | re-measure on `pspd` (`.claude/rules/psp.md`, §28.31) |
| In a Blaise project the `{$ELSE}` branch of an `{$IF}` is grey, or an include's names do not resolve | by decision: Blaise does not read `{$IF}` nor `{$I}` | the warning on the directive says so (0-bis 21, `BlaiseDirectivesTest`) |
| "X does nothing across files" | `.idea/modules.xml` + `.iml`; dumb mode; first reindex after a bump | add module / wait (§28.12) |
| `Stub count (N) doesn't match stubbed node length (M)` | grammar changed without `stubVersion`; or `shouldCreateStub` ≠ builder | bump; verdict in `shouldCreateStub` (0-bis 2, 14) |
| `Cannot find module entity for ModuleId` | module created from the wizard | create from a `ProjectActivity` (0-bis 3) |
| Completion works only with Ctrl+Space | nothing schedules the popup | `PascalTypedHandler` (1.34.0) |
| `NoSuchMethodError` surviving `clean` | `javap` caller vs callee | `compileTestKotlin --rerun` (§28.14) |
| `corpusTest` alone: `ClassNotFoundException …PascalFileType` | fresh checkout | `prepareTestSandbox` first (§28.16) |
| Parser hang / watchdog ignored | thread dump | rule cycle; O(1) guard (WP3) |
| Error element far from the construct | farthest-error artefact | bisect with fpc-compiled one-liners |
| Variable/field named after a trailing word | private rule's token as direct child | public rule; `nameIdentifierOf` (1.29.0, 1.36.0) |
| `Nesting processElements … deadlock` | `getElements` inside `processAllKeys` | `getAllKeys` first (1.13.0) |
| `StackOverflowError` in member lookup | implicit receiver resolved inside its own scope | resolve from outside (`with`, `TObject`) |
| Action absent from every menu | missing `action.<id>.text` | bundle key; test via `ActionManager` (1.20.1) |
| Diagram click "does nothing" | state changed, no redraw | `builder.queryUpdate()…` (1.15.2) |
| Formatter breaks `TList<Integer>` | generic `around(LT)` | specific rules first; never space brackets |
| Verifier `Compatible. N usages of …` | the line is a failure | replace the API; never suppress |
| Test green with the fix removed | test asserts the wrong object / coincidental order | mutation-check; obtain from the EP |
| An opt-in task (`fpcIntegrationTest`, `corpusTest`) runs old code | `build/instrumented` and the jar precede `build/classes` on the captured classpath | own classes first on that task's classpath (§28.14-bis) |
| `membersOf` answers, then answers nothing for the same type | `Named(body = null)` from a stub, file loaded in between | `PascalMembers.liveBodyOf` (1.38.0); never cache a `Named` across a load without it |
| A walk over `node.getChildren(null)` skips or misreads | whitespace and comment leaves are in that list | filter `PsiWhiteSpace`/`PsiComment`; wrappers (`expr`, `primaryExpr`) are collapsed by Grammar-Kit, so `(x)` holds the `POSTFIX_EXPR` itself |
| Evaluate: "no component named X" / a call crashes the program | GDB has fields, not getter properties; fpc's hidden result parameter | `PascalDebugExpressions` rewrite; `unwind-on-signal on` (1.38.0) |
| Debug console empty, no warning | the platform does not attach its console to the debug process handler (2026.2) | `PascalDebugConsole` in `createConsole()` (1.40.1); `PascalDebugConsoleTest` |
| Evaluate/condition: "No symbol X in current context" for a routine `info functions` lists | the routine is in another compilation unit | C-mode file scope `'unit.pp'::X(args)` in an atomic batch, value substituted into the Pascal text (`GdbEvaluation`, 1.41.1) |
| A conditional breakpoint stops although the condition is false | GDB cannot evaluate it in that frame (string compare, `Length`) | the plugin reports once and stops anyway; string conditions are decided plugin-side (1.41.0) |
| Evaluate/Condition field completes nothing, or offers `program`/`begin` | the fragment has no context (position null) or a resolve/completion path reads `containingFile` of the origin without the host hop | `PascalFragmentHosts.hostElement/hostFile`; `PascalScopes.visibleDeclarations` hop; `isDebuggerFragment` (1.43.0) |
| A TStringList/TList shows fields, not items; a TDateTime is a number | declared type not in `PascalRtlContainers`, count unreadable, or the DWARF type name is not the RTL's | `GdbContainers.find`; `PascalGdbValues.classify` keys on the type name (1.44.0) |
| Debug: "GDB was not found" | `gdbExecutablePath` empty and no gdb on PATH | install gdb or set it in Settings → Tools → Free Pascal (1.37.0) |
| Evaluate has no "Code fragment" mode | hidden on purpose since 1.43.0: GDB evaluates expressions only | `PascalDebugEvaluator.isCodeFragmentEvaluationSupported` |
| The program does not stop on a raised exception | the *Pascal Exceptions* entry disabled in the Breakpoints dialog; or `FPC_RAISEEXCEPTION` pending (no exception support linked) | enable it; `GdbExceptions`, `PascalExceptionBreakpointHandler` (1.42.0) |
| A numeric condition stops on every hit and the variable reads the compared value; `<>` never stops | gdb's `language auto` is C until the first stop and the plugin registers conditions before the run: `=` assigned | `-gdb-set language pascal` pinned in `GdbStartup`, the C bracket closes on `pascal` (1.41.3) |
| A setting that decides library roots "works after reopening the project" | the refresh compares roots computed *after* the setting was written, finds no change, fires nothing | compare against the last computed value without recomputing; assert on `ProjectFileIndex.isInLibrary`, not on the plugin's own list (1.45.0) |
| `pasbuild` refuses a project the plugin wrote or read fine | the tool's own rules (project name: letters, digits, `-`, `_`; a `<path>` leaving the source directory is project-relative) | measure with the real binary; `PasBuildIntegrationTest` with `PASBUILD_EXECUTABLE` (1.45.0) |
| A directory silently missing from a list of roots or paths; a test that compares paths is off by a few entries | `java.nio.file.Path` is an `Iterable<Path>` of its own segments: `list + path`, `list - path`, `mutableList += path` pick the `Iterable` overload | `+ listOf(path)`, `.add(path)`, `.filter { it != path }` (Blaise roots, 2026-12-07) |
| A build with a second compiler or tool fails, or builds something else than the settings say | the command line left a setting out because the tool "might not know it" | pass everything; respell what has an exact equivalent, measured on the real tool; say in the run configuration what has no word at all (§15.2 again, owner's review 2026-12-07) |
| Variables view empty in a program's main body | a program's variables are globals; `-stack-list-variables` lists locals only | `PascalGlobalsGroup` from the PSI (1.39.0) |
| gdb stops answering on `-var-list-children` | an `array[0..MaxInt]` (134 M children) | elements by index, paged; never list an array (1.39.0) |

## Where things live

The tree is in `docs/REPOSITORY.md`. The contract (`CLAUDE.md`) states every rule in a line; the *detail* of the
rules that matter only in one package lives in `.claude/rules/` and loads when a matching file is read or
edited — `debugger.md`, `diagram-hierarchy.md`, `stubs-and-indices.md`, `psp.md` (Pascal Server Pages), `tests.md`
(the eight test-cycle traps).
`src/main/grammar/CLAUDE.md` does the same for the grammar. Read them before touching those paths; a rule
there is a guard that was paid for.


`lang/ lexer/ parser/ psi/` + `src/main/grammar` (layer A; `psp/` is the `.psp` page: its own lexer and root over
the same grammar, HTML as a second tree, judged by the server's page interpreter — measure a form on the server before accepting
or reporting it) · `resolve/ types/ stubs/ index/ directives/` (B;
`resolve/PascalFragmentHosts` is the hop from a debugger fragment to its host) · `project/` (C) · `toolchain/
run/ debugger/mi debugger/gdb` (D; `gdb/GdbExceptions` for `fpc_raiseexception`, `gdb/GdbObjects` for a class
name from the VMT) · `editor/ completion/ navigation/ documentation/ refactoring/ inspections/ formatter/
generate/ hierarchy/ diagram/ debugger/` (E; `PascalExpressionFragments`, `PascalDebuggerEditorsProvider`,
`PascalExceptionBreakpointType/Handler`). The debugger's engine is platform-free
and tested on a stock JVM against `FakeGdb` and the real gdb (`GDB_EXECUTABLE`); the XDebugger adapters
are thin and what they decide lives below them (ADR-0003). Details: `docs/ARCHITECTURE.md`; pipeline: `docs/RESOLUTION.md`;
grammar decisions: `docs/GRAMMAR-DESIGN.md`; coverage: `docs/GRAMMAR-COVERAGE.md`; fixtures and harness
mechanics: `docs/TESTING.md`; symptoms: `docs/TROUBLESHOOTING.md` §28.x; API status:
`docs/VERIFICATION.md`; extension points: `docs/PLUGIN-XML.md`; what is not planned and what is still
open: `docs/ROADMAP.md`.
