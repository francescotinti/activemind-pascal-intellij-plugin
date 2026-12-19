# Architecture

How the plugin is put together. This describes the shape of the code as it is; `docs/HISTORY.md` records
how it got that way and why particular alternatives were rejected, and `CLAUDE.md` is the binding
specification the shape answers to.

## The one rule everything else follows

The plugin is a **native IntelliJ Platform language plugin**: PSI, references, indices and platform
services. Not a Language Server client, not a syntax highlighter with extras, not a fork of an existing
plugin. Free Pascal stays the authority on what compiles; the plugin maintains an incremental,
error-tolerant model so the editor stays useful while code is half-written (`CLAUDE.md` §0.1).

Two consequences show up everywhere below: the parser must produce something usable from broken input,
and **no feature may scan the project** — anything cross-file goes through an index.

## Layers

§4.2, in the appendix below, defines five layers. Each maps to packages under
`src/main/kotlin/com/activemind/intellij/pascal/`:

| Layer | Packages | Responsibility |
|---|---|---|
| **A — Syntax** | `src/main/grammar/` (`Pascal.flex`, `Pascal.bnf`), `parser/`, `src/main/java/…/parser/PascalParserUtil.java`, `lexer/`, `psi/`, `psi/impl/` | tokens, grammar, error recovery, PSI |
| **B — Symbols & types** | `resolve/`, `types/`, `stubs/`, `index/`, `directives/` | scopes, visibility, inference, cross-file symbols, conditional compilation |
| **C — Project model** | `project/`, and the settings half of `toolchain/` | defines, paths, main source, the fpc and gdb executables |
| **D — Toolchain** | `toolchain/`, `run/`, `debugger/mi/`, `debugger/gdb/` | finding fpc and gdb, building command lines, compiling, running, diagnostics; the GDB/MI protocol and client |
| **E — IDE features** | `editor/`, `completion/`, `navigation/`, `documentation/`, `refactoring/`, `inspections/`, `formatter/`, `generate/`, `hierarchy/`, `diagram/`, `debugger/` (root) | everything the user touches — the XDebugger adapters included |

Shared: `lang/` (language, file type, icons), `util/` (`PascalKeys.kt`), `PascalBundle.kt`.

## Layer A — syntax

**Dialect (1.47.0, ADR-0005).** A file is read in the dialect of its project's compiler:
`PascalFileElementType` gives it to the lexer (`setBlaise`) and to the parser (`<<blaiseDialect>>`,
`<<freePascalDialect>>`). Free Pascal is the default wherever none is given. A form one compiler alone
accepts is never added for every file.

**Lexer** (`Pascal.flex` → generated `PascalLexer`). Keywords are matched case-insensitively through a
single lookup table, so there is exactly one keyword list in the project. Compiler directives are
distinguished from comments by the `$` immediately after the opener, and are separate tokens — never
comments. Unterminated strings and comments are returned as recoverable tokens rather than errors.

**Parser** (`Pascal.bnf` → generated `PascalParser`). Recovery is attached **per rule**, never globally
(`docs/GRAMMAR-DESIGN.md` decision 4): a global `recoverWhile` hides real errors. Pins mark the token
after which a rule is committed — several carry comments explaining that moving them would turn a stray
word into a cascade of errors.

`PascalParserUtil` is deliberately **Java**: the generated parser inherits `GeneratedParserUtilBase`'s
statics through it. It supplies three things the grammar cannot express:

- `contextualKeyword` — for words that steer the grammar in one position and are ordinary identifiers
  everywhere else (`helper`), which must therefore never become lexer keywords;
- `typeArgumentListAhead` / `typeArgumentListAheadInExpr` — the balanced-bracket lookahead that tells
  Delphi's `TList<Integer>` from `A < B`;
- `consumeAnyToken` — for `asm … end`, whose body is another language and is swallowed token by token.

**PSI.** Generated interfaces and implementations, with behaviour added through Grammar-Kit `mixin`
attributes — no generated class is ever edited. Named declarations share `PascalNamedElementImpl`
(AST-backed) or `PascalStubbedNamedElementImpl` (stub-backed); the naming logic itself lives once, in
`PascalNamedElementSupport`, because a stubbed element must extend `StubBasedPsiElementBase` and cannot
also extend `ASTWrapperPsiElement`.

**Pascal Server Pages (1.48.0, `psp/`).** A `.psp` page is HTML with `<% statements %>`, `<%= expression %>`
and `<%! declarations %>`, which a server translates into one script. It is two trees over one
document (`PspFileViewProvider`): the HTML, cut out with `TemplateDataElementType`, and the Pascal of the
blocks — a `PspFile`, which is a `PascalFile` under `PspLanguage`, a *dialect* of `PascalLanguage`. Being a
dialect is what makes the rest of the plugin apply unchanged: the elements are Pascal's own. `Pascal.bnf` knows
nothing of pages. `PspLexer` gives HTML, delimiters and Pascal tokens; its parser view turns the delimiters
into white space, the `%>` of an expression block into `;` and the `%>` of a declaration block into a stop
token, and `PspFileElementType` then enters the grammar's public `declaration` and `statementList` rules as
the debugger fragment enters `expr`. The compiler of a page is the server's own interpreter (`pspscript.pas` on the server's `main` branch; Pascal
Script until 1.51.0), so `PspScriptSubsetAnnotator`
reports the forms it was measured to refuse (ADR-0005's principle, applied on the tree instead of in the
grammar because here the dialect only takes away). Names the server registers at run time are in no source
of the project: `PspServerApi` declares them (1.49.0) — `resources/psp/PspServerApi.pas`, a transcription of
the server's member lists, read once per project into a Pascal tree that is not indexed. A page reaches
them through `PascalFile.ownCompiler` (`resolve/PascalFileCompiler`): the compiler of ONE file when it is not
the project's. `PspScriptCompiler` is the only one; the scope walk yields its declarations after the page's
own, the implicit units and the cross-unit completion stage stand down, and completion takes its builtins and
keywords from it. A site's own objects are still unknown, so the unresolved-reference inspection stays silent
in a page. The HTML support is an optional dependency
(`pascal-psp.xml`).

## Layer B — symbols, types and stubs

**Stubs are the load-bearing design decision.** A stub is a small serialized summary of a declaration,
stored in an index, so a cross-file question can be answered without parsing the file that holds the
answer. The current API is used throughout — `LanguageStubDefinition` + `StubRegistryExtension`
(`stubs/PascalStubDefinition.kt`); the obsolete `IStubFileElementType` appears nowhere, even though the
SDK documentation still describes it.

Stubs exist for the unit header, top-level declarations (type, routine, const, var) and members (field,
property, enum member) — **except inside a conditional branch the project's configuration proves dead**
(1.28.0). The verdict is `PascalDeclarationStubFactory.shouldCreateStub`, because the platform compares the
stub tree read from the index with the stubbed *spine* of the AST through that predicate and not through
the builder; `PascalStubBuilder.skipChildProcessingWhenBuildingStubs` only prunes dead subtrees early. The
stubs therefore depend on `PascalDefinesSettings`, and every change to it reindexes (0-bis 14). Each carries: every name it introduces (`A, B: Integer` declares two), whether
it is visible to importers, its Pascal visibility, its ancestor names, whether it declares a body of its
own, and the type a helper extends. Six indices are keyed on those:
`PascalUnitIndex`, `PascalTypeIndex`, `PascalRoutineIndex`, `PascalConstantIndex`, `PascalMemberIndex`,
`PascalHelperIndex`.

**The performance invariant.** `StubBasedPsiElement.getStub()` is non-null only while a file's AST has
not been loaded. Tests assert it after cross-unit resolution, typing and member enumeration — so the
claim "this does not parse the declaring unit" is checked mechanically rather than believed. It is also
how three separate accidental parses were found, one of which parsed *every file in the directory* on
every unresolved name.

**Types** (`types/`) are a deliberately shallow model (§20.2, in the appendix below). `Unknown` and `Error` are
distinct and the distinction is load-bearing: "we could not work this out" must never be presented as
"this is wrong". Inference covers what member access needs — declared types, aliases, pointers, arrays,
generic substitution — and returns `Unknown` rather than guessing. Arithmetic is *not* folded, because
the result type depends on promotion rules and operator overloads.

**Directives** (`directives/`) give the opaque `{$…}` token meaning: one parser serves both include
navigation and conditional evaluation. Evaluation (`PascalConditionalBranches`) runs on the **lexer** over
the file's text, against a `PascalConditionalConfiguration` — symbols known defined, known undefined, the
numeric version macros, and whether an unmentioned symbol is undefined (a project unit, as for `fpc`) or
unknown (a library file or a fragment). The logic is three-valued (`PascalDefineState`, Kleene), so only a
branch the configuration can *prove* dead is reported; `{$IF expr}` is parsed by `PascalConditionalExpression`,
and what it cannot read (`declared`, `sizeof`, `option`) is unknown, never false. Inactive branches are
reported as ranges; since 1.31.0 (ADR-0002) the parser's lexer, `lexer/PascalConditionalLexer`, collapses each
proven-dead range into one `INACTIVE_CODE` leaf — the text stays, greyed and editable, but without structure —
and the live branch parses alone. `parser/PascalFileElementType` installs that lexer with the file's own
configuration (§20.4, in the appendix below).

## Layer C — project model

Intentionally thin. There is no custom `Sdk`; configuration is a project-level
`PersistentStateComponent` (`toolchain/PascalToolchainSettings.kt`, stored in `.idea/pascal.xml`).
`project/PascalDefinesSettings.kt` builds the conditional configuration from that same state — the
`defines` list, the `-d` flags in `extraArguments`, `targetOs`/`targetCpu` (host when empty), `mode` — plus
the compiler's predefined symbols (`directives/PascalPredefinedSymbols`, read from `fpc -va` and checked
against it by the opt-in differential test) rather than keeping a second list: a symbol that changes what
fpc compiles and one that changes what the editor greys out must be the same symbol, or the editor is
lying. It owns a `SimpleModificationTracker`; **every write to defines, target or mode goes through
`configurationChanged()`**, which bumps the tracker and restarts the daemon — `PascalInactiveRanges` is
cached on it, and from 1.28.0 the stub indices depend on this configuration too. It also decides a file's
reading: strict for a project unit, lenient (unknown symbols keep both branches) for a file under the RTL
roots or a fragment without a `unit`/`program`/`library` header.

## Layer D — toolchain

`PascalToolchainDetector` probes a candidate compiler with `-iV`, `-iTP`, `-iTO`, accepting a **version
range** (≥ 3.2.2) rather than matching one release. `PascalCommandLineBuilder` produces arguments as a
**list** handed to `GeneralCommandLine`; no shell is ever involved, so a path with spaces needs no
quoting and a project setting cannot smuggle in a second command. `PascalCompilerOutputParser` handles
all three shapes fpc actually emits — with column, with line only, and with no position at all — and
requires a *known* severity word, because banner lines look exactly like diagnostics.

Every flag and every probe was verified by compiling with it. That habit belongs to the architecture,
not just to the history: the compiler is the authority (§35), and the differential suite
(`fpcIntegrationTest`, opt-in) keeps it that way.

**More than one compiler (1.47.0, ADR-0004).** Everything that differs between two compilers is asked of a
`PascalCompilerDriver`: command line, expected executable, how a line of output reads, predefined symbols,
implicit units, library sources, whether GDB can read the result — and, for the editor, the `dialect`
(ADR-0005), the `builtins` (names that need no `uses`) and the `primitives` (primitive types and the types of
literals). `FpcCompilerDriver` is the behaviour the plugin always had; `BlaiseCompilerDriver` is the second.
No caller names fpc. `pasbuild/` is a build system on top: it reads `project.xml`, asks `pasbuild resolve
--offline`, and passes `--compiler` so the build and the editor are about the same binary.

`run/PascalProgramBuild` is the one build step Run and Debug share (1.37.0): save, compile under a modal
progress, locate the executable; the only difference between the two is `PascalBuildRequest.debugInfo`,
which appends `-g -gw3 -O-` *after* the user's extra arguments because fpc keeps the last of two flags.

### The debugger (1.37.0, ADR-0003)

Three packages, two layers, Linux x86_64 by decision (ADR-0003). `debugger/mi` is the GDB/MI protocol: a value model (`MiValue`: const, tuple,
list) and a hand-written recursive-descent parser for one output line (`MiParser`), platform-free.
`debugger/gdb` is the client and what it knows about fpc programs: `GdbClient` owns one thread ("Pascal
GDB") that holds the command queue — one command in flight, numbered tokens to match answers,
`*stopped`/`*running` delivered to a listener — over any `ProcessHandler` (a `KillableProcessHandler` on the
real gdb, a `FakeGdb` in tests); `GdbStartup` is the ordered list of what gdb is told before `-exec-run`,
shared with the integration test; `GdbModels` are the typed MI answers (breakpoints, frames, stop reasons);
`GdbExecutable` resolves gdb from the settings field or the PATH; `GdbEvaluation` (1.41.1) evaluates a routine
of another unit by file scope in GDB's C mode (`'classes.pp'::GetPosition(Stream)`), in one atomic batch that
returns to `language pascal` (1.41.3); `GdbObjects` reads an object's class name from its VMT; `PascalRtlContainers` and `GdbContainers` (1.44.0) know
where a `TStringList` or an object list keeps its count and its elements and read them a page at a time;
`PascalGdbValues` turns `0x491088 'Rex\000'` into `Rex` and hides the
compiler's `$highVALUES`; `PascalStepPolicy` decides that a stop in a file that is not a project file on
disk is stepped out of; `PascalInferiorTty` gives the program a pseudo-terminal of its own through a
holder process under `PtyCommandLine`, so output is live and `ReadLn` works. The root `debugger/` package
is layer E: `PascalDebugRunner` (the Debug executor; builds, then `PascalDebugLauncher` starts gdb under a
modal progress), `PascalDebugProcess` (one MI command per user action, one `PascalSuspendContext` per stop),
`PascalDebugConsole` (the console attached to the pty holder's handler, 1.40.1), the two breakpoint types and
their handlers (`PascalLineBreakpointType`/`PascalBreakpointHandler`, which also relocates a marker to the line
GDB chose; `PascalExceptionBreakpointType`/`PascalExceptionBreakpointHandler`), `PascalStackFrame`, `PascalValue`,
`PascalDebugEvaluator` and `PascalDebuggerEditorsProvider`. Since 1.38.0 `PascalDebugExpressions` rewrites what
Evaluate sends through the PSI (properties to fields or getter calls, unsafe calls refused), and since
1.39.0 `GdbValues` (layer D) answers structured values through variable objects that live one question
each — every `PascalValue` holds the expression that reaches it, so the tree needs no state across stops —
while `PascalFrameContexts` reads from the PSI what GDB cannot say: the locals' names as written and the
file's globals (`PascalGlobalsGroup`), which `-stack-list-variables` never lists. `PascalDebugConditions`
(layer D, 1.41.0) decides the breakpoint conditions GDB cannot — the ones comparing fpc strings — on the
text GDB prints, delegating every other fragment whole. `GdbExceptions` (layer D, 1.42.0) describes the exception the
program stopped on in `fpc_raiseexception` — class from the VMT, message from `^EXCEPTION(addr)^.FMESSAGE` — for
`PascalExceptionBreakpointType` and its handler, the one breakpoint without a line. `PascalExpressionFragments` (1.43.0)
builds the code fragment behind Evaluate, watches and conditions — a `PascalFile` parsed from the `expr` rule, resolved
through an explicit hop to its context, `resolve/PascalFragmentHosts.kt` (`hostElement()`/`hostFile()`;
`docs/RESOLUTION.md`, "Debugger fragments"). Nothing in `mi` or `gdb` imports `com.intellij.xdebugger`
or PSI, which is what makes them testable on a stock JVM.

## Layer E — IDE features

Standard platform extension points — 48 of them (69 registrations) in `META-INF/plugin.xml`, grouped there by
concern, plus `diagram.Provider` in the optional `META-INF/pascal-diagram.xml`. Two patterns recur:

- **Inspections prefer silence.** `inspections/PascalInspectionGuards.kt` holds the conditions under
  which any inspection reasoning about *absence* must say nothing: a parse error (the parser has already
  spoken), a compiler directive (a declaration may be in a branch the plugin cannot see), an `asm` block
  (its identifiers are invisible). A false positive costs more than a missed warning (§17.2, §34).
- **Quick fixes and refactorings separate decision from edit.** `PascalIntroduceVariable` returns a
  *plan* — including a refusal with a reason — and the handler turns it into a document change. That
  split is what makes the decision testable without an editor, and refusing is a large part of the
  behaviour. `generate/PascalGenerateAccessors` follows the same shape: a pure planner returning edits
  and skip reasons, and `PascalAccessorWriter` applying them bottom-up in one write command. From 1.20.0
  the refactorings share `refactoring/PascalTextEdits` for the applying half, and `PascalMoveDeclaration`
  is the template for a refactoring surfaced as an intention: `isAvailable` answers structurally, every
  resolution and search waits for `invoke`, and the preview is written out because an action that does
  not start in a write action gets none by default. From 1.23.0 `PascalChangeSignatureProcessor` is the
  template for a refactoring on `BaseRefactoringProcessor`: the planner (`PascalChangeSignature`) stays
  pure, `findUsages` is `ReferencesSearch` on every target de-duplicated by element and range, conflicts go
  through `showConflicts`, and the edits are **deferred** — range markers created before anything moves,
  each edit computing its text from the document as it is when its turn comes, applied bottom-up inside
  the processor's own command. That is what lets a call nested in another call's argument, or an argument
  a parameter rename touched, come out right with no ordering rules.
  `PascalExtractRoutine` (1.24.0) is the two-step planner: `analyze` reads the code alone — selection,
  container, the role of every variable from `PascalDataFlow` — and `plan` takes the name the dialog asked
  for; the data flow is occurrence order and "used elsewhere", not control flow, conservative by
  construction (a `var` where a value would do costs nothing; the reverse drops a write).
  `PascalMoveToUnit` (1.25.0) reuses the same-unit planner's text machinery (`Block`, `insertion`,
  `interfaceAnchor`, now `internal`) and adds the implementation half and the `uses` edits — as text, so
  that a file's cuts, insertions and imports are one list applied bottom-up in one command, never a
  document edit followed by a PSI edit on the same file.
- **Deletion goes through the element.** The platform deletes with `PsiElement.delete()`, so a named
  declaration decides what leaves the tree with it (`psi/impl/PascalDeletion`): its wrapper, or its whole
  section when it was the last entry. Safe Delete and Move declaration both rely on that one answer.

### `hierarchy/` and `diagram/` — one model, two surfaces

`hierarchy/PascalClassGraph` is a project service and the only place the class hierarchy is computed:
which classes a project declares, what each derives from, and which types derive from it. Both views on
top of it are adapters that decide nothing.

The split is not a preference. Neither surface can be instantiated in a light test — a
`DiagramDataModel` needs a `DiagramBuilder` and a `Graph2D`, a `TypeHierarchyBrowserBase` builds a
`JTree` and a toolbar in its constructor — so logic that lived in either would be logic that ships
untested. `PascalClassGraphTest`, `PascalClassGraphStubTest` and `PascalTypeHierarchyTest` all drive the
model and the tree structures directly.

- **Upwards** the graph resolves, because a type's kind is not in its stub: `class(TBase, IStore)` can
  only be split by resolving both ends, and `PascalHeritageResolver` refuses to classify what it cannot
  prove. So classification is pay-per-node, and an unresolvable ancestor becomes a named leaf with an
  `UNCLASSIFIED` relation rather than a guessed inheritance arrow.
- **Downwards** it is a single keyed lookup in `PascalAncestorIndex`, which is why the direction that
  used not to exist — the implementors of an interface — is now the cheap one.
- Scope is `projectScope`, which excludes the RTL for free, because `PascalLibraryRootsProvider`
  registers the Free Pascal sources as a `SyntheticLibrary`. `TObject` is therefore a named leaf and
  not an expandable node, with no filtering written anywhere.

`diagram/` is reachable only where the Diagrams plugin is: it is registered from
`META-INF/pascal-diagram.xml` through an **optional** dependency, so everything else behaves
identically where that plugin is absent or unlicensed. `hierarchy/` needs nothing beyond platform-lang
and is always available, which is the reason the two are separate packages rather than one.

The diagram has one more rule since 1.44.1, imposed by IntelliJ IDEA 2026.3: **the canvas reads, it never
computes.** The Diagrams plugin builds its node components inside `paint()`, where 2026.3 forbids the
read/write lock, and from there it asks the provider for the node's icon and title and for each member's
label, icon, category and visibility. `PascalDiagramDataModel.rebuild()` therefore fills a
`PascalDiagramPresentation` — one `Node` per class, one `Item` per member, keyed by PSI identity — under the
read action the platform holds while the model is built, and every paint-time hook answers from it:
`PascalDiagramNode` from the `Node` it was constructed with, `PascalDiagramElementManager` through
`builder.dataModel` (the `DiagramBuilder`-taking overloads), `PascalDiagramVisibilityManager` through the
cache the model hands it, the content manager through `isCollapsed`. The live computations stay in one
place each (`PascalStructureIcons`, `PascalStructureText`, `PascalVisibility`, `liveNodeItems`) and are what
the cache is filled from and what the tests check; a cache miss is answered live only where a read is
allowed. The hover (`getNodeTooltip`) is not paint but has no read action either, so it takes its own.
This is the shape of JetBrains' `JavaUmlDataModel`/`JavaUmlNodeItems`, read from the 2026.3 bytecode.

## Threading

External processes are never *waited for* on the EDT. The toolchain probe goes through
`ExecUtil.execAndGetOutput` with an explicit timeout and refuses to run on the EDT. The platform calls
`startProcess` and a runner's `doExecute` **on** the EDT, under the write-intent lock, so the compile
(`run/PascalProgramBuild`) and the start of gdb (`debugger/PascalDebugLauncher`) wait under
`runWithModalProgressBlocking` on the IO dispatcher, each with a `check(!isDispatchThread)` the tests
enforce: since the 2026.1 cycle `OSProcessHandler.waitFor()` logs an error off its allowed threads, and
that logged error is what `PascalCommandLineStateTest` and `PascalProgramBuildTest` would fail on.
GDB's own I/O lives on the client's dedicated thread; the `XDebugSession` callbacks it makes are
thread-safe by the platform's contract, and `stop()` asks and returns without waiting. (This paragraph
once said the compile ran off the EDT because the platform called it there; it does not — corrected 1.37.0.)

Caching goes through `CachedValuesManager` keyed on a `PsiFile` with
`PsiModificationTracker.MODIFICATION_COUNT`. No service holds PSI; no `VirtualFile` is cached without
invalidation; the resolution objects are stateless.

## Case insensitivity

Pascal is case-insensitive, so there is exactly **one** normalisation function:
`String.toPascalKey()` in `util/PascalKeys.kt`, `Locale.ROOT`, tested under a Turkish default locale.
Every index key and every name comparison goes through it. Original casing is never lost — it stays in
the PSI for rendering and rename.

One subtlety worth knowing: a declaration list takes its **first** name (`A, B: Integer` → `A`) while a
qualified name takes its **last** segment (`TPerson.Describe` → `Describe`), because the parts mean
different things. The AST and the stub agreed on this only after a bug where a field's name depended on
whether its file happened to be parsed.

## Build

Single-module Gradle project. Generated lexer and parser sources live under
`build/generated/sources/grammarkit-lexer/` and `…-parser/` — separate roots, never committed, always
reproducible from the grammars. `generateLexer` needs `pathToClass` set explicitly or it reports
UP-TO-DATE with its output deleted. Kotlin stdlib is not bundled; the platform provides it.

---

# Appendice — la specifica di architettura

Le due sezioni che seguono vengono da `CLAUDE.md` §4 e §20. Il corpo del documento sopra descrive
il codice **come è**; questa appendice descrive ciò che era stato **specificato**, e resta qui perché
molti commenti nel codice la citano per numero (§20.4, §20.5 e §20.6 in particolare).

I vincoli operativi — scelte architetturali (§4.3), threading (§4.4) e API proibite (§4.5) — **non**
sono qui: restano in `CLAUDE.md`, perché vincolano ogni modifica.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

# 4. Architettura

## 4.1 Vista generale

```text
IntelliJ Platform
├── Editor e UI
├── PSI / AST / References
├── Stub Index / File-Based Index
├── Completion / Navigation / Refactoring
├── Inspections / Quick Fixes
├── Run Configuration / Process Handler
└── Settings / Project Services
        │
        ▼
Object Pascal Plugin
├── Lexer JFlex
├── Parser Grammar-Kit
├── PSI generato + mixin manuali
├── Modello dei simboli
├── Resolver e type system incrementale
├── Indici case-insensitive
├── Project model Pascal
├── Integrazione FPC
└── Importatore Lazarus
        │
        ▼
Tool esterni
├── fpc
├── lazbuild
└── GDB (debugger, dalla 1.37.0 — ADR-0003; LLDB per macOS in una fetta successiva)
```

## 4.2 Layer obbligatori

### Layer A — Syntax

Responsabilità:

- tokenizzazione;
- parser;
- gestione degli errori;
- AST/PSI;
- file root differenti per program/unit/include;
- compiler directives.

### Layer B — Symbols and Types

Responsabilità:

- dichiarazioni nominali;
- scope;
- visibilità;
- overload;
- inheritance;
- tipi;
- riferimenti;
- risoluzione;
- simboli builtin.

### Layer C — Project Model

Responsabilità:

- sorgenti;
- main program;
- unit path;
- include path;
- library path;
- defines;
- mode;
- target CPU/OS;
- build modes;
- dipendenze tra unit e package.

### Layer D — Toolchain

Responsabilità:

- individuazione FPC;
- interrogazione versione/target;
- costruzione comando;
- compilazione;
- diagnostica;
- esecuzione;
- cancellazione del processo;
- output console;
- debug: il protocollo GDB/MI e il client (`debugger/mi`, `debugger/gdb`, dalla 1.37.0).

### Layer E — IDE Features

Responsabilità:

- highlighting;
- navigation;
- completion;
- documentation;
- find usages;
- rename;
- formatter;
- inspections;
- quick fixes;
- refactoring;
- debug: gli adattatori XDebugger — runner, breakpoint, frame, valori, console, campi delle espressioni
  (`debugger/`, dalla 1.37.0).

---

# 20. Modello semantico dettagliato

## 20.1 Scope

Rappresentare scope senza costruire un secondo AST completo. Possibili astrazioni:

```text
PascalScope
PascalSymbol
PascalCallableSymbol
PascalTypeSymbol
PascalVariableSymbol
PascalUnitSymbol
PascalVisibility
PascalResolveContext
PascalResolveResult
```

Le astrazioni devono poter referenziare PSI o stub senza forzarne il caricamento.

## 20.2 Tipi

Gerarchia logica iniziale:

```text
PascalType
├── PascalUnknownType
├── PascalErrorType
├── PascalPrimitiveType
├── PascalNamedType
├── PascalAliasType
├── PascalPointerType
├── PascalArrayType
├── PascalSetType
├── PascalFileType
├── PascalRoutineType
├── PascalClassType
├── PascalRecordType
├── PascalInterfaceType
├── PascalEnumType
├── PascalSubrangeType
├── PascalGenericParameterType
└── PascalSpecializedType
```

Distinguere:

- unknown: informazione non disponibile;
- error: costruzione semanticamente invalida;
- unresolved named type;
- nil-compatible types;
- aliases;
- identity vs compatibility.

## 20.3 Inferenza

Implementare progressivamente:

- literal;
- variable/reference;
- unary/binary;
- call return;
- member access;
- index;
- cast;
- `Self`;
- `inherited`;
- generic specialization;
- conditional/case expression solo se il dialetto la supporta.

Ogni inferenza deve avere:

- input PSI;
- context;
- risultato;
- dipendenze cache;
- test.

## 20.4 Direttive condizionali

Questa è una delle parti più rischiose.

Fase 1:

- tokenizzare e mostrare;
- non eliminare rami dal PSI;
- mantenere struttura tollerante.

Fase 2:

- valutare subset:
  - `IFDEF`;
  - `IFNDEF`;
  - `DEFINE`;
  - `UNDEF`;
  - `ELSE`;
  - `ENDIF`;
- configurazione defines di progetto;
- evidenziare ramo inattivo senza rimuoverlo.

Fase 3:

- espressioni condizionali FPC — **consegnata in 1.26.0** (`{$IF}`, `{$ELSEIF}`, `{$IFOPT}` come ignoto,
  `{$MODE}`; logica a tre valori);
- include;
- mode/target-dependent defines — **consegnata in 1.27.0** (`PascalPredefinedSymbols`, da `fpc -va`);
- cache per configuration — **consegnata in 1.27.0** (`PascalInactiveRanges`, sul tracker di
  `PascalDefinesSettings`).

Fase 4 — **consegnata in 1.31.0** (ADR-0002, decisione dell'owner): il ramo provatamente inattivo è un unico
token di trivia per il parser; il ramo vivo viene letto da solo, quindi un condizionale dentro un costrutto
parsa. La fase 1 ("non eliminare rami dal PSI") vale ancora per il *testo* — resta nell'albero come foglia —
e non più per la struttura.

Requisiti:

- il ramo inattivo deve restare modificabile;
- navigation può degradare;
- non indicizzare simboli inattivi come attivi nella configurazione selezionata;
- valutazione coerente con casing;
- nessuna esecuzione di direttive pericolose.

## 20.5 Include

Fase iniziale:

- risolvere il path di `{$I ...}`/`{$INCLUDE ...}`;
- navigation al file include;
- diagnostica path mancante.

Fase avanzata:

- comporre visibilità/simboli fra includente e include;
- evitare duplicazioni di PSI;
- gestire include usato in più contesti;
- invalidare correttamente.

Non implementare include come copia fisica del testo nel documento.

## 20.6 Pairing declaration/implementation

Per routine di unit/class:

- collegare declaration e implementation;
- Go to Declaration/Implementation;
- considerare overload;
- signature matching;
- generic parameters;
- calling convention/direttive rilevanti;
- method qualifiers.

Non accoppiare per solo nome.
