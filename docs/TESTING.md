# Testing strategy

Operationalizes CLAUDE.md §22. The goal is a fast, deterministic suite that pins behavior
(golden tests), plus an opt-in differential layer that checks ambiguous Pascal semantics against
a real FPC. **Note:** platform-dependent tests need the IntelliJ Platform artifacts; they run on a
local machine and in CI (1211 green at 1.43.0). The 2026-07 remote sandbox could not resolve them
(`docs/VERIFICATION.md` §7).

## 1. Test pyramid

**Pure JVM (no IDEA):** fast unit tests for logic that does not need the platform —
case-insensitive key normalization, FPC command builder, FPC output parser, XML (.lpi) model,
path macros, type utilities. These must not boot IDEA.

**Light platform tests (`BasePlatformTestCase` / `ParsingTestCase`):** parsing, PSI, resolve,
completion, formatter, inspections, find usages, rename. The bulk of the suite; keep on Linux.

**Heavy / integration (only where needed):** run configurations, project import, real indexing,
process execution, FPC/lazbuild, GDB (the debugger's engine, opt-in).

**Manual smoke:** `runIde`, install-from-ZIP, open a real project, edit, build/run.

## 2. Test class naming (CLAUDE.md §22.2)

`PascalLexerTest`, `PascalParserTest`, `PascalIncompleteParserTest`,
`PascalStubSerializationTest`, `PascalUnitResolveTest`, `PascalMemberResolveTest`,
`PascalCompletionTest`, `PascalFindUsagesTest`, `PascalRenameTest`, `PascalFormatterTest`,
`PascalCompilerOutputParserTest`, `PascalRunConfigurationTest`, `LazarusProjectImporterTest`.

## 3. Fixture conventions

- `<caret>` — caret position; `<selection>…</selection>` — selection range.
- `*.after.pas` — expected result of a quick-fix / refactoring.
- `*.txt` — expected AST/PSI dump for parser golden tests.
- `*.expected` — expected compiler-output parse.
- Resolve tests assert **file + offset** of the target, never just the name text (CLAUDE.md §B.3).
- **There is no `src/test/testData/`.** This section used to describe one, inherited from the original
  spec; it was never created. Every fixture is inline (`myFixture.configureByText`,
  `myFixture.addFileToProject`) and no test extends `ParsingTestCase`. The `*.after.pas` / `*.txt` /
  `*.expected` conventions above therefore describe *string* fixtures built in the test, not files on
  disk. `docs/REPOSITORY.md` (ex CLAUDE.md §5) is the authority and says the same thing.

### What cannot be tested, and what that forces

Some platform surfaces cannot be constructed in a light test at all: a `DiagramDataModel` needs a
`DiagramBuilder` and a `Graph2D`, a `TypeHierarchyBrowserBase` builds a `JTree` and a toolbar in its
constructor, and the Structure View's selection needs a tree that
`PascalStructureViewTest` never builds (it passes a `null` editor).

That is an architectural constraint, not an excuse. Everything that **decides** something moves into a
plain object that works on PSI — `PascalGenerateAccessors`, `PascalIntroduceVariable`,
`PascalClassGraph`, the `HierarchyTreeStructure` subclasses, `PascalDiagramElementManager` — and the
untestable class becomes an adapter with no decisions in it. Where a decision has to be reachable
through a signature the platform fixed (`getItemName` requires a `DiagramBuilder`), the decision is
extracted into a function of its own and the override is a wrapper, so the test drives shipped code
rather than a reimplementation of it.

The residue is then stated rather than hidden — and **checked**, because the first estimate of it was
too pessimistic. 1.13.0 declared `PascalDiagramDataModel`'s nodes and edges untestable; they are not.
`DiagramDataModel(project, provider)` takes no builder and no `Graph2D`: those are needed to *render*,
not to decide what to render, so the node set, the edge relations and the member filtering are all
reachable from a light test and `PascalDiagramDataModelTest` drives them.

The lesson generalises: before writing "cannot be tested", try to construct the thing. The genuinely
untestable surface here turned out to be only the drawing itself, and `./gradlew runIde` is where that
closes.

The debugger (1.37.0) applies the same split. An `XDebugSession` cannot be opened in a light test: it
needs the Debug tool window and the run content manager. So everything that decides lives below it —
the MI parser, the stop reasons, the value cleaning, the step policy, the client's state machine — in
`debugger/mi` and `debugger/gdb`, which import no `com.intellij.xdebugger` class and run on a stock JVM;
the client is tested against `FakeGdb`, a `ProcessHandler` that replays recorded MI transcripts, and
against the real gdb in the opt-in `PascalGdbIntegrationTest`. The adapters are tested where the
platform exposes them (`ProgramRunner.getRunner`, `XDebuggerUtil.findBreakpointType`, `canPutAt`, the
editors provider). The console is pinned below the UI: `PascalDebugConsoleTest` (a `FakeGdb` handler reaches
the console, in `test`), `PascalInferiorTtyTest` (the pty holder reports a device and forwards output; needs
`/dev/ptmx`), and `PascalDebugLauncherTest` (the program's `WriteLn` reaches the console handler, with a real
fpc and gdb) — that last one is opt-in inside `test`: it returns unless `FPC_EXECUTABLE` and `GDB_EXECUTABLE`
are set. What stays manual, and is listed per release in `docs/HISTORY.md`: the gutter, the Frames and
Variables views, typing into the console, Stop from the toolbar, the Evaluate dialog. The expression rewriter
(`PascalDebugExpressionsTest`, 1.38.0) is a platform test with the user's unit as fixture and no gdb: what
GDB does with the rewritten text is pinned by the integration test (`LegCount(Dog) + 1`, `IntToStr(3)`).

### Dead branches have no PSI in fixtures

Since 1.31.0 (ADR-0002) a `{$IFDEF X}` branch the configuration proves dead — `WINDOWS` on a Linux host, a
symbol the test did not define, in a `.pas` fixture (strict) — is one `INACTIVE_CODE` comment leaf: nothing
inside it can be found with `PsiTreeUtil`. A fixture that needs both branches parsed uses a symbol the lenient
reading cannot decide in an `.inc` fixture, or defines the symbol through `PascalToolchainSettings` and calls
`configurationChanged()` (see `PascalDeadBranchParsingTest`).

### Testing the completion auto-popup

`CompletionAutoPopupTester(myFixture)` (test framework, public) types with pauses and waits for the popup. It
must run off the EDT: the test class overrides `runInDispatchThread() = false` and wraps the test body in
`tester.runWithAutoPopupEnabled(testRunnable)` from `runTestRunnable`; `configureByText` goes through
`EdtTestUtil.runInEdtAndWait`. `tester.lookup` is null when nothing opened (`PascalDotAutoPopupTest`).

### Testing a debugger fragment (1.43.0)

A fragment is a light `PascalFile` (`PascalExpressionFragments.create(project, text, context)`); its context is a leaf
of a fixture file (`file.findElementAt(text.indexOf("// anchor"))`). Resolution is asserted on the fragment's own
references (`fragment.findReferenceAt(offset)?.resolve()`, target file and text) and on `PascalScopes.completionCandidates
(leaf)`; the end-to-end popup through `myFixture.configureFromExistingVirtualFile(fragment.virtualFile!!)` — a
`LightVirtualFile` opens in the fixture's editor — then `caretModel.moveToOffset`, `completeBasic()` and
`lookupElementStrings` (null when a single candidate was inserted). The editors provider is tested through
`createDocument(project, expression, position, mode)` and `PsiDocumentManager.getPsiFile(document)`; a committed edit
must leave the same instance with its context. The Evaluate dialog itself is `runIde`.

### Testing a Pascal Server Page (1.48.0)

`myFixture.configureByText("x.psp", …)` gives the page; its Pascal tree is `file.viewProvider.getPsi(PspLanguage)`,
its HTML tree `getPsi(HTMLLanguage.INSTANCE)`, and both must have the page's whole text. Fixtures are cut from
the server project's own pages. `PspLexerTest` runs on a stock JVM (every character in one token, restart in
the middle of a block). `PspScriptSubsetTest` holds the measurement of the page interpreter as two tables — pages the
real server compiled, pages it refused — and asserts no error on the first and an error on each of the second:
a new form is measured on the server first (`.claude/rules/psp.md`) and then added to one of the two. Errors
of the annotator are read with `myFixture.doHighlighting(HighlightSeverity.ERROR)`.

### The light project is shared — reset what you configure

`BasePlatformTestCase` reuses one light project across the tests of a class **and across classes**. A
project service keeps its state between them: `PascalToolchainSettings` set by one test is what the next
test reads. A test that configures the toolchain state (defines, target, mode, extra arguments, source
directory) resets it in `setUp` and `tearDown` and calls `PascalDefinesSettings.configurationChanged()`,
so caches keyed on the tracker do not answer from the previous test; `PascalDefinesSettingsTest` is the
model. Pin the target too (`targetOs = "linux"`, `targetCpu = "x86_64"`): the default is the host, and the
suite must not depend on the machine it runs on.

## 4. Golden-test discipline (CLAUDE.md §22.5)

When a golden file changes: inspect the diff, never bulk "update all", explain the change, and
confirm error-recovery did not regress. A golden diff is a review event, not a rubber stamp.

## 5. Regression protocol (CLAUDE.md §22.6)

Every fixed bug adds: a minimal failing fixture → a named test (with issue ref) → the fix →
green test → changelog entry if user-visible.

## 6. FPC differential tests (opt-in)

For semantics that are ambiguous from docs alone (overload resolution, resolution order, literal
suffixes, mode-dependent behavior), compile a minimal program with the configured FPC and compare.

```
src/test/testData/fpcDifferential/<case>/   # layout del piano originale: NON esiste, i casi sono inline (§3)
├── main.lpr
├── unit1.pas
└── expected.json
```

Gated behind an env var so normal CI does not require FPC:

```bash
FPC_EXECUTABLE=/usr/bin/fpc ./gradlew fpcIntegrationTest
```

The same task runs the debugger's engine against the real gdb (1.37.0) when a second variable is set —
the gdb tests need fpc anyway and have the same stock-JVM constraint, so one task is one thing to remember:

```bash
FPC_EXECUTABLE=/usr/bin/fpc GDB_EXECUTABLE=/usr/bin/gdb ./gradlew fpcIntegrationTest --rerun
```

With both variables set the task runs 15 tests: `PascalFpcIntegrationTest` (9, needs `FPC_EXECUTABLE`) and
`PascalGdbIntegrationTest` (6, needs both; skipped by `assumeTrue` otherwise). Since 1.47.0 two more classes
ride on the same task, each behind its own variable: `PasBuildIntegrationTest` (12, `PASBUILD_EXECUTABLE`; one of them needs `BLAISE_EXECUTABLE` too; it
uses the `fpc` on the PATH) and `BlaiseIntegrationTest` (10, `BLAISE_EXECUTABLE`; includes the differential
that keeps `BlaiseBuiltins` equal to what the compiler knows). **37 with all four** (since 1.50.0, which builds what the New Project wizard writes); a missing variable skips,
it does not fail — the release gate counts the total. `--rerun` forces a real
execution: without it Gradle can report the earlier result in seconds.

`PascalGdbIntegrationTest` compiles its fixtures with `-g -gw3 -O-`, drives `GdbClient` through the
launcher's own startup list and asserts: the breakpoint hits where it was set; a numeric condition registered
before the run compares and does not assign (`I = 1` with `Result = 10`, the language pinned to Pascal, 1.41.3);
a step from `Sum(Numbers)` lands in `Sum`'s first line and not in the RTL; `$highVALUES` is in the raw locals
and gone from the visible ones; `-exec-finish` returns to `$main`; an AnsiString reads as text; a getter of
another unit is reached through the C-mode bracket (1.41.1); `Halt(10)` comes back as 10 (gdb prints it in
octal); `-exec-interrupt` stops a loop with `SIGINT`; after `exit()` no process of the program survives
(`ProcessHandle.allProcesses()`); a `raise` stops in `fpc_raiseexception` with the exception's class, message
and raise site, also when the RTL raises (1.42.0).

The FPC output parser under test must key on the real FPC severities — **Fatal, Error, Warning,
Note, Hint** — and the `file(line,col) Severity: text` format (`docs/VERIFICATION.md` §5).

**Version matrix.** The development baseline is FPC **3.2.3**, but **3.2.2 is the minimum
supported** version (it is the latest stable upstream, so most users will have it). Differential
cases should therefore be runnable against both, and the toolchain detection tests must assert a
version *range* rather than an exact string match — see `CLAUDE.md` §0-bis item 8.

## 7. Real-world corpus — with license discipline

Beyond hand-written fixtures, exercise the parser on real Pascal. **After the I-Pascal finding
(`docs/VERIFICATION.md` §6), no external source is used without checking its license.**

**Rules.**
- **Prefer reference-by-manifest over vendoring.** Do not copy third-party source into this repo.
  Instead keep a manifest entry per corpus with **URL, commit, license, checksum, purpose**
  (CLAUDE.md §18.5). The corpus is fetched by an opt-in task, not committed.
- **Hand-written fixtures are the default** for unit/light tests — originally authored here, no
  third-party license attaches, full control over edge cases.
- If a minimal snippet from a permissively/LGPL-licensed source is ever vendored, verify the
  specific file's license first and preserve required notices.

**Candidate corpora (verify license before use — do not assume):**

| Corpus | Typical license (verify per-repo) | Use |
|---|---|---|
| FPC RTL / packages | LGPL-with-static-linking-exception (verify) | broad `objfpc`/`delphi` coverage |
| Lazarus LCL / components | modified LGPL (verify); Lazarus IDE itself is GPL | large real units, generics, helpers |
| Small open FP CLI projects | per-project (verify each) | end-to-end program+unit shapes |
| Synthetic generated corpus | authored here | performance / fuzz, thousands of units |
| Reduced, anonymized issue cases | authored here | regression |

Each external corpus entry must carry the five-field manifest above; a corpus with an
unverifiable or incompatible license is not used.

## 8. Determinism & performance

- Fuzz/lexer-robustness tests use a **fixed seed**; assert no exceptions, no zero-length loops,
  monotonic offsets (CLAUDE.md §8.7).
- Record benchmark numbers with hardware + corpus in `docs/HISTORY.md`; treat the §18.2 budgets as
  targets to measure, not assertions to assume.

---

# Appendice — la strategia di test, per esteso

Da `CLAUDE.md` §22 e Appendice B. In `CLAUDE.md` resta la regola operativa: fixture inline, un test
di regressione per ogni bug, e i comandi.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

# 22. Testing strategy completa

## 22.1 Piramide dei test

### Test puri Kotlin/JVM

Per:

- normalizzazione nomi;
- command builder;
- output parser;
- XML model;
- path macros;
- type utility.

Devono essere veloci e non avviare IDEA quando non serve.

### Light platform tests

Con `BasePlatformTestCase` per:

- parsing;
- PSI;
- resolve;
- completion;
- formatter;
- inspections;
- find usages;
- rename.

### Heavy/integration tests

Solo dove necessario:

- run configurations;
- project import;
- indexing reale;
- process execution;
- FPC/lazbuild.

### Manual smoke tests

- `runIde`;
- installazione ZIP;
- apertura progetto reale;
- editing;
- build/run.

## 22.2 Naming

```text
PascalLexerTest
PascalParserTest
PascalIncompleteParserTest
PascalStubSerializationTest
PascalUnitResolveTest
PascalMemberResolveTest
PascalCompletionTest
PascalFindUsagesTest
PascalRenameTest
PascalFormatterTest
PascalCompilerOutputParserTest
PascalRunConfigurationTest
LazarusProjectImporterTest
```

## 22.3 Fixture markers

Adottare convenzioni:

- `<caret>`;
- `<selection>...</selection>`;
- expected result files;
- `.after.pas` per quick fixes/refactoring;
- `.txt` per AST dump;
- `.expected` per compiler output.

## 22.4 Test FPC differenziali

Creare programmi minimi compilabili per verificare comportamenti ambigui:

```text
src/test/testData/fpcDifferential/<case>/   # layout del piano originale: NON esiste, i casi sono inline (§3)
├── main.lpr
├── unit1.pas
└── expected.json
```

Uno script/task opt-in:

```bash
FPC_EXECUTABLE=/usr/bin/fpc ./gradlew fpcIntegrationTest
```

Non rendere obbligatoria FPC per i normali unit test della CI, salvo job dedicato.

## 22.5 Snapshot/golden test

Quando un golden cambia:

- ispezionare il diff;
- non usare update-all senza revisione;
- spiegare il cambiamento;
- assicurarsi che error recovery non sia peggiorato.

## 22.6 Test di regressione

Ogni bug corretto richiede:

1. fixture minima che falliva;
2. test con nome/issue;
3. fix;
4. test verde;
5. aggiornamento changelog se user-visible.

## 22.7 Test su sistemi operativi

Matrice minima CI, quando il plugin raggiunge build/run:

- Linux;
- Windows;
- macOS, se runner disponibile e budget compatibile.

La maggior parte dei test IDE può restare su Linux; path/process/toolchain richiedono cross-platform.

## 22.8 Comandi standard

Controllo rapido:

```bash
./gradlew test
```

Rigenerazione:

```bash
./gradlew generateParser generateLexer
```

Controllo completo locale:

```bash
./gradlew clean \
  generateParser \
  generateLexer \
  test \
  verifyPluginProjectConfiguration \
  verifyPluginStructure \
  verifyPlugin \
  buildPlugin
```

Strumenti veri (opt-in; 32 test con le quattro variabili: 7 fpc + 6 gdb + 10 PasBuild + 9 Blaise; una
variabile mancante salta i suoi test; `--rerun` per un'esecuzione reale):

```bash
FPC_EXECUTABLE=/usr/bin/fpc GDB_EXECUTABLE=/usr/bin/gdb PASBUILD_EXECUTABLE=<pasbuild> BLAISE_EXECUTABLE=<blaise> ./gradlew fpcIntegrationTest --rerun
```

Parsing su corpus reale (opt-in, scarica sorgenti esterni):

```bash
./gradlew fetchCorpus    # scarica il corpus secondo il manifest (URL, commit, licenza, checksum)
./gradlew corpusTest     # misura error element per 1000 righe; non fa parte di `test`
PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest                        # i sorgenti installati, più veloce
PASCAL_CORPUS_COMPILER=blaise PASCAL_CORPUS_MAX_LINES=100000 PASCAL_CORPUS_DIR=<blaise> ./gradlew corpusTest
#   i sorgenti di Blaise letti nel dialetto Blaise (ADR-0005). PASCAL_CORPUS_MAX_LINES alza il limite di
#   20 000 righe: i file oltre il limite sono elencati come SKIP e NON sono misurati.
```

Un test di dialetto imposta `compilerKind` a `BLAISE` in `setUp` e lo riporta a `FPC` in `tearDown`, con
`PascalDefinesSettings.configurationChanged()`; ogni forma ha la sua metà «rifiutata sotto l'altro compilatore»
(`PascalBlaiseOmissionsTest` è la tabella a due vie).

Su Windows eseguire task equivalenti con `gradlew.bat`.

---

# Appendice B — Convenzioni di test

**La convenzione del repository è: fixture inline, nessun file su disco.** Tutti i test di
piattaforma estendono `BasePlatformTestCase` e costruiscono il sorgente con
`myFixture.configureByText`. Non esiste `src/test/testData/`, nessun test usa `getTestDataPath`,
`configureByFile` o `ParsingTestCase`, e non ci sono golden file `.txt` di dump AST.

La ragione è leggibilità del fallimento: con la fixture accanto all'assert si vede cosa è stato
parsato senza aprire un secondo file, e un albero atteso non va riallineato a ogni modifica di
`Pascal.bnf`. Il prezzo è che i sorgenti molto grandi non stanno in un test: quelli vanno nel
corpus esterno (`./gradlew corpusTest`).

## B.1 Test parser

```kotlin
package com.activemind.intellij.pascal.parser

import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalParserTest : BasePlatformTestCase() {

    private fun parse(text: String): PsiFile = myFixture.configureByText("Test.pas", text)

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }

    private fun assertParsesCleanly(text: String) {
        val file = parse(text)
        assertEquals("unexpected parse errors", emptyList<String>(), errorsOf(file))
    }

    fun testMinimalProgram() = assertParsesCleanly(
        """
        program Hello;
        begin
          WriteLn('Hello');
        end.
        """.trimIndent()
    )
}
```

Un test di error recovery asserisce il numero di error element e che i nodi nominali
sopravvivano, non il testo del messaggio di errore, che non è un contratto.

## B.2 Test completion

```kotlin
class PascalCompletionTest : BasePlatformTestCase() {

    fun testLocalVariable() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var Total: Integer;
            begin
              Tot<caret>
            end.
            """.trimIndent()
        )
        val items = myFixture.completeBasic()
        assertNotNull(items)
        assertTrue(items.map { it.lookupString }.contains("Total"))
    }
}
```

## B.3 Test resolve

Un test multi-file crea ogni unit con `configureByText`/`addFileToProject`, mette `<caret>` sul
riferimento e confronta **file e offset** del target risolto, non il solo testo del nome.

Attenzione: senza un modulo con content root gli indici sono vuoti, quindi un test cross-unit che
dipende dagli indici va scritto con la fixture che il modulo lo fornisce (§0-bis punto 11).

## B.4 Test compiler output parser

```kotlin
class PascalCompilerOutputParserTest {
    @Test
    fun parsesErrorWithPosition() {
        val line =
            "src/main.pas(18,12) Error: Identifier not found \"Somma\""

        val message = parser.parse(line)

        assertEquals(Severity.ERROR, message?.severity)
        assertEquals(18, message?.line)
        assertEquals(12, message?.column)
    }
}
```

Il frammento è illustrativo; la fixture testuale è preferibile per output complessi.

## B.5 Test dei refactoring sulla piattaforma (1.19.0, 1.20.0, 1.23.0)

Quando il refactoring è la piattaforma a eseguirlo, il test guida **la piattaforma**, non una copia del
suo lavoro:

- **Safe Delete:** `SafeDeleteHandler.invoke(project, arrayOf(element), true)` esegue il processor in
  sincrono; un uso rimasto diventa `BaseRefactoringProcessor.ConflictsInTestsException`, da catturare con
  `org.junit.Assert.assertThrows` (quello di `UsefulTestCase` non ritorna l'eccezione tipizzata) e leggere
  con `getMessages()`. Dopo un conflitto si asserisce anche che il file **non** è cambiato.
- **Intention con preview:** `myFixture.findSingleIntention(text)` + `myFixture.launchAction(intention)`
  per l'applicazione; `myFixture.getIntentionPreviewText(intention)` per la preview, che per un'azione
  con `startInWriteAction() = false` è vuota finché non la si scrive in `generatePreview`.
- **Planner + writer:** come per Introduce Variable, `plan(...)` sulla dichiarazione al caret e
  `PascalTextEdits.apply` per il testo finale, confrontato byte per byte: la forma di ciò che resta e di
  ciò che arriva è il contenuto del refactoring.
- **Processor proprio (`BaseRefactoringProcessor`):** si costruisce il processor con i target e il modello
  e lo si esegue dentro `BaseRefactoringProcessor.runWithDisabledPreview<RuntimeException> { processor.run() }`
  (il type parameter va scritto: Kotlin non lo inferisce da una lambda che non lancia). Con la preview
  disabilitata **ogni** `isPreviewUsages == true` diventa `RuntimeException("Unexpected preview in tests")`,
  quindi il processor risponde `false` in unit-test mode e il caso cross-file si verifica sul testo del
  secondo file (`addFileToProject(...).text`). Un conflitto è `ConflictsInTestsException`, come sopra.
  Dopo un undo si confronta `file.fileDocument.text`, non `file.text`: il PSI viene ricommesso in modo lazy.
- **Undo di un comando multi-file:** la piattaforma chiede conferma quando il comando ha toccato un file
  non aperto nell'editor (`Undo Move to Unit?`), e nei test la domanda è una `RuntimeException`. Si risponde
  prima: `TestDialogManager.setTestDialog(TestDialog.OK)` (package `com.intellij.openapi.ui`, **non**
  `testFramework`), ripristinando il valore precedente in `finally`.
