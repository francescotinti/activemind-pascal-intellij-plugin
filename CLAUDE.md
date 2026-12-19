# CLAUDE.md — contratto di progetto

## Active Mind Object Pascal — plugin linguistico nativo per IntelliJ IDEA

**Stato:** 1.52.0 · 1612 test verdi (37 opt-in saltati) · `fpcIntegrationTest` 37/37 · dettaglio in `docs/ROADMAP.md` «Where … stands»  
**Target di compilazione:** IntelliJ IDEA 2026.2.0.1, build `262.8665.337`, `since-build 262`  
**Verificato su:** `262.8665.337`, `262.11879.100` (2026.2.4), `263.7307.200` (2026.3) e `263.9005.84` (2026.3.2, la build in uso) — tutte `Compatible`  
**Plugin ID:** `com.activemind.pascal` — **permanente dopo la pubblicazione** · **Package radice:** `com.activemind.intellij.pascal` · **Vendor:** Active Mind · **Licenza:** Artistic License 2.0  
**Toolchain Pascal:** FPC 3.2.3 di sviluppo, **3.2.2 minima supportata** · Lazarus 4.8 · GDB (18.1 in sviluppo), `gdbExecutablePath` vuoto = PATH · opzionali: PasBuild (minima 1.10.0), Blaise (minima 0.16.0)

Questo file è il **contratto**: le regole che valgono per ogni modifica, una riga ciascuna. Il *perché* di ogni
regola è in `docs/HISTORY.md`; il *come* nella skill `activemind-pascal-workflow`; il dettaglio delle regole che
pesano solo in un package è in `.claude/rules/` (caricato quando si tocca quel percorso) e in
`src/main/grammar/CLAUDE.md`. Non contiene storia né lavoro da fare.

---

# Dove sta tutto il resto

| Documento | Risponde a |
|---|---|
| `docs/ROADMAP.md` | cosa resta da fare, in che ordine, con i numeri correnti («Where … stands») |
| `docs/HISTORY.md` | cosa è stato fatto e perché; log in append, l'ultima sezione è lo stato corrente |
| `CHANGELOG.md` | cosa noterebbe un utente, per release (letto da `build.gradle.kts` per le note del Marketplace) |
| `docs/REPOSITORY.md` | l'albero del repository per layer (ex §5) |
| `docs/ARCHITECTURE.md` · `docs/RESOLUTION.md` | com'è fatto il codice; come un nome diventa una dichiarazione |
| `docs/TESTING.md` · `docs/BUILD.md` · `docs/RELEASE.md` | test e fixture; prerequisiti e sandbox; gate, CI, pubblicazione |
| `docs/TROUBLESHOOTING.md` · `docs/VERIFICATION.md` | sintomi ricorrenti; fact-check di versioni e API con le fonti |
| `docs/SCOPE.md` · `docs/GRAMMAR-COVERAGE.md` · `docs/GRAMMAR-DESIGN.md` | cosa è in ambito; cosa è supportato e a che profondità; le decisioni del parser |
| `docs/CONVENTIONS.md` · `docs/PLUGIN-XML.md` · `docs/REFERENCES.md` · `docs/decisions/` | convenzioni di codice; extension point; fonti; ADR (0004 PasBuild e Blaise, 0005 il dialetto è del compilatore) |
| `.claude/rules/psp.md` | le pagine Pascal Server Pages: formato, misura su Pascal Script, trappole |
| `docs/SPEC.md` · `docs/20260727_fable5.md` | archivio: specifica di bootstrap e milestone 0–12; analisi del 2026-07-27. Non si aggiornano |
| skill `intellij-plugin-development` | le lezioni di piattaforma riutilizzabili: **non duplicarle qui** |
| skill `activemind-pascal-workflow` (`.claude/skills/`) | il metodo di questo progetto: ricette, comandi, indice dei sintomi |

**Mappa delle sezioni storiche.** Oltre duecento commenti del codice citano sezioni per numero (`CLAUDE.md §15.2`,
`§20.5`, …); la numerazione **non cambia**, le sezioni si sono solo spostate: §0, §0-bis, §2, §4.3–4.5, §27,
§29.1 e Appendice E sono in questo file; §5 in `docs/REPOSITORY.md`; §1, §3 in `docs/SCOPE.md`; §4.1–4.2, §20 in
`docs/ARCHITECTURE.md`; §6–19, §31–32 in `docs/SPEC.md`; §21 in `docs/GRAMMAR-COVERAGE.md`; §22 e Appendice B
in `docs/TESTING.md`; §23 e Appendice F in `docs/BUILD.md`; §24–26 e Appendice C in `docs/RELEASE.md`; §28 in
`docs/TROUBLESHOOTING.md`; §29.2–29.5 in `docs/HISTORY.md`; §30, §33, §34 in `docs/ROADMAP.md`; §35 in
`docs/REFERENCES.md`; Appendice A in `docs/PLUGIN-XML.md`; Appendice D in `docs/CONVENTIONS.md`. La numerazione
di questo file è quindi volutamente lacunosa.

---

# 0. Istruzioni operative

1. ispezionare lo stato effettivo del repository, non assumere che una fase sia completata;
2. incrementi piccoli e verificabili; test pertinenti prima e dopo ogni cambiamento;
3. non modificare file generati sotto `build/generated/sources/grammarkit-*` (un hook lo rifiuta);
4. non introdurre API IntelliJ `@ApiStatus.Internal`, `@IntellijInternalApi`, `@Experimental`,
   `@ScheduledForRemoval`, `@Deprecated(forRemoval = true)`. Si verifica con `javap -v -p` **su ogni build della
   matrice** (jar dello SDK nella cache Gradle e dell'IDE installato, percorsi in `CLAUDE.local.md`) leggendo le
   annotazioni **del membro usato** — un `@Internal` nel constant pool può essere di `EP_NAME` — **e** l'attributo
   `Deprecated: true`, che un grep delle sole `ApiStatus` non vede (`XDebuggerManager.startSession`, 1.37.0;
   `DynamicBundle(String)` pulito nella 262 e deprecato nella 263, 1.44.1);
5. non aggirare il Plugin Verifier con suppressioni generiche; non cambiare versioni di Gradle, Kotlin, IntelliJ
   Platform Gradle Plugin, Grammar-Kit o IDEA senza una decisione esplicita (§2.2);
6. un solo cambiamento sostanziale per commit; branch compilabile, oppure il blocco documentato con il comando che
   lo riproduce; una funzionalità è completata solo quando è verificata (§29.1).

**Documenti da aggiornare** quando il cambiamento lo richiede: `CHANGELOG.md` (se visibile all'utente);
`docs/HISTORY.md` in append (cosa è stato trovato e perché); `docs/ROADMAP.md` (voce consegnata o priorità
cambiata); `README.md` e `docs/GUIDE.md` (se cambia cosa fa il plugin o come si installa); i test; questo file
**solo** quando una decisione approvata lo rende obsoleto. `docs/SPEC.md` e gli archivi non si aggiornano.

## 0.1 Regola fondamentale

Il plugin è un **plugin linguistico nativo per la IntelliJ Platform**: PSI, riferimenti, indici e servizi della
piattaforma. Non è e non deve diventare un syntax highlighter, un wrapper attorno a un Language Server, un editor
separato, un fork di I-Pascal, un compilatore alternativo, né un parser che pretende codice completo. Il compilatore
del progetto — Free Pascal, o Blaise dove il progetto lo dichiara (ADR-0004) — resta l'autorità su cosa compila; il plugin mantiene un modello incrementale **tollerante al codice incompleto**.
Due conseguenze che ritornano sempre: il parser produce PSI usabile da input rotto, e **nessuna funzione scandisce
il progetto** — tutto ciò che è cross-file passa da un indice.

## 0.2 Protocollo di lavoro per ogni task

1. identificare cosa si cambia e quale criterio lo dichiara fatto; per una **segnalazione**, riprodurla prima in
   una fixture con la RTL vera e i file dell'utente: dieci casi su dieci il sintomo indicava il sottosistema
   sbagliato (`docs/HISTORY.md`, memoria «closed reports»);
2. leggere le classi e i test pertinenti; scrivere prima un test che fallisce, quando praticabile;
3. implementare il cambiamento minimo; eseguire i test mirati, poi `./gradlew test`; se tocca API IntelliJ o
   packaging, anche i controlli di compatibilità;
4. ispezionare il diff (niente segreti, sandbox, generati, cache IDE, binari FPC); aggiornare la documentazione;
5. riassumere cosa è cambiato, quali test sono stati eseguiti, cosa resta fuori scope. **Un test non eseguito si
   dichiara**: un «tutto verde» non verificato costa più di un blocco dichiarato.

## 0.3 Stop condition

Fermarsi e riportare evidenze (comando, output essenziale, file, almeno due alternative), senza inventare, quando:
la documentazione ufficiale contraddice questo contratto; un'API necessaria è interna o rimossa; il target
`2026.2.0.1` non è risolvibile; un test fallisce per un problema esterno riproducibile; una decisione richiede una
scelta di prodotto non definita (`docs/ROADMAP.md`); occorre riutilizzare codice terzo senza licenza chiara.

## 0.4 Commit e pull request

- Un commit per cambiamento coerente: non mescolare fix, refactoring e bump di versione. Messaggio in inglese,
  prefisso convenzionale (`feat`, `fix`, `docs`, `refactor`, `test`, `chore`), scope fra parentesi quando aiuta,
  versione in coda al soggetto per una release: `fix(stubs): … (1.10.3)`.
- **Il corpo spiega il perché**: sintomo osservato, causa reale, perché questa correzione; dove il sintomo indicava
  il sottosistema sbagliato, scriverlo. Dichiarare cosa non è stato verificato.
- `git push` e tag **solo su richiesta esplicita**. Integrazione: si pusha `feature/*`, poi `main` in fast-forward
  (`git push origin HEAD:main && git branch -f main HEAD`); niente merge commit né PR. Tag annotati `vX.Y.Z` con
  messaggio `X.Y.Z — descrizione`, uno per commit di release; nessun workflow si attiva sui tag, la pubblicazione
  è manuale.
  La release GitHub segue il tag: `gh release create vX.Y.Z build/distributions/<zip> --verify-tag`, titolo
  `X.Y.Z — descrizione`, note = riga d'installazione + la voce di `CHANGELOG.md`.
- **`git status --short` prima di `git add -A`** (un hprof di 3,7 GB è finito in un commit di rilascio, 1.39.x).
  Mai committare `build/`, `.gradle/`, `.intellijPlatform/`, sandbox, `.idea/` (tranne `.idea/icon.svg`),
  `.agents/`, binari FPC, credenziali. Un push sbagliato si corregge con un commit successivo: niente force push.
- Una release è: bump di `pluginVersion`, voce in `CHANGELOG.md`, gate verde (sotto), tag. Procedura in `docs/RELEASE.md`.

---

# 0-bis. Vincoli verificati

Ogni voce è una **regola**, verificata (`docs/VERIFICATION.md`) o pagata con un guasto (`docs/HISTORY.md`). Il
dettaglio delle regole 2, 9, 11, 14, 21 è in `.claude/rules/stubs-and-indices.md`; 12, 13, 18 in
`.claude/rules/diagram-hierarchy.md`; 15, 16, 17 in `.claude/rules/debugger.md`; 20 in `.claude/rules/psp.md`.

1. **Plugin ID** senza la parola `intellij` (`verifyPlugin`: `TemplateWordInPluginId`); vale solo per l'ID, non
   per package, `pluginGroup` o id dei `Configurable`. Mai `-mute`. L'ID è permanente.
2. **`PascalStubDefinition.stubVersion` si incrementa a ogni modifica di `Pascal.bnf`** e quando cambia quali nodi
   hanno stub o il contenuto di un indice; `PascalStubVersionTest` lo impone. Sintomo altrimenti: `Stub count (N)
   doesn't match stubbed node length (M)` dentro il completamento.
3. **Dal wizard non si crea un modulo**: `newModule` in `setupProject` scrive `.iml` e fallisce con `Cannot find
   module entity`. Dal wizard solo filesystem e impostazioni; moduli, root e indici da una `ProjectActivity`.
4. **Un progetto senza modulo non indicizza nulla**: per «X non funziona fra file diversi» il primo controllo è
   `.idea/modules.xml` e il `.iml`.
5. **Threading 2026.x**: `ReadAction.compute()`/`run()`/`runReadAction()` deprecati → `readAction {}`,
   `smartReadAction {}`, `ReadAction.nonBlocking()` (`ReadAction.computeBlocking` resta pulito e serve ai
   contesti sincroni come un hover); gli handler AWT non hanno il write-intent lock: PSI in mouse, hover e gutter
   sotto read action; `OSProcessHandler.waitFor()` su EDT o sotto read-lock è `LOG.error`.
6. **Severità FPC**: Fatal / Error / Warning / Note / Hint, formato `file(riga,col) Severità: testo`.
7. **Baseline FPC**: 3.2.2 è la minima supportata (la macchina ha 3.2.3 = pacchetto `3.2.4~rc1`); niente feature
   esclusive di 3.2.3/3.2.4; la toolchain detection accetta un **intervallo** di versioni.
8. **`since-build = 262`** è corretto; il «261» della tabella JetBrains è un errore.
9. **Attributi Grammar-Kit**: `pathToParser`, `pathToPsiRoot` correnti; `targetOutputDir`, `targetFile` legacy;
   output con `targetRootOutputDir`.
10. **IDEA 2026 è unificata**: `intellijIdea(...)` è l'helper di dipendenza.
11. **Generatori bundle di 2.18.1**: JFlex 1.10.17, Grammar-Kit 2023.3.4, skeleton `idea-flex.skeleton`.
12. **Il plugin Diagrams è una dipendenza `optional="true"` con `config-file="pascal-diagram.xml"`** e deve
    restarlo (licenza, `com.intellij.modules.jetbrains`); il suo EP e i suoi gruppi solo in quel file. Vietati
    `DiagramDataModel.getRemovedElements/Edges()` e `DiagramNodeBase.getFQN()`; il provider è `DiagramProvider<PsiElement>`.
13. **Il `kind` di un tipo non è nello stub**: classificare una clausola di eredità richiede risoluzione e carica
    due file; `PascalHeritageResolver` non classifica ciò che non prova e il prefisso `I` non è una prova.
14. **Gli stub dipendono dalla configurazione condizionale e dal compilatore**: ogni scrittura di `defines`,
    `targetOs`, `targetCpu`, `mode`, `extraArguments`, `compilerKind` passa da `PascalDefinesSettings.configurationChanged()`; il parser
    collassa i rami provatamente morti in trivia con la configurazione *del file* (ADR-0002); nei test il progetto
    light è condiviso, lo stato si azzera in `setUp`/`tearDown`.
15. **GDB in `auto` è C finché il programma non si ferma**: `GdbStartup` fissa `language pascal`, ogni parentesi
    `language c` torna a `pascal`, mai ad `auto`.
16. **Il debugger non chiama routine di file di libreria** (DWARF della RTL inaffidabile): `isInLibrary` → rifiuto motivato.
17. **Il frammento del debugger è un `PascalFile` con il contesto in copyable user data**: resolve e completamento
    passano da `hostElement()`/`hostFile()` (`resolve/PascalFragmentHosts`), non da `getContext()`.
18. **Diagrams costruisce i nodi dentro `paint()`, e dalla 2026.3 lì il lock è vietato**: ogni risposta che il
    paint chiede si calcola in `rebuild()` e si legge da `PascalDiagramPresentation`; l'hover prende la sua read action.
19. **Il dialetto è del compilatore del progetto** (ADR-0005): una forma che un solo compilatore accetta sta
    dietro `<<blaiseDialect>>`/`<<freePascalDialect>>` o `PascalLexer.setBlaise`, con due test (letta sotto
    l'uno, **rifiutata sotto l'altro**); nomi forniti e tipi primitivi si chiedono al `PascalCompilerDriver`.
    Il corpus di fpcsrc deve restare **identico** a ogni commit di dialetto, non «non peggiore».

20. **Il compilatore di una pagina `.psp` è l'interprete del server** (`pspscript.pas`, scritto in Blaise, ramo
    `main`; fino alla 1.51.0 era Pascal Script, che resta sul ramo `fpc` e dalla release successiva non si segue
    più — owner, 2026-12-19): il formato è quello del traduttore del server, una forma si accetta o si segnala
    solo dopo averla misurata sul server (`PspScriptSubsetTest` ne tiene le due metà), e `Pascal.bnf` non viene
    toccato per le pagine — tutto sta nel lexer e nella radice di `psp/`.
21. **Anche le direttive sono del compilatore** (1.51.0, ADR-0005 punto 10): Blaise 0.16 legge solo `IFDEF`,
    `IFNDEF`, `ELSE`, `ENDIF`, `DEFINE`, `UNDEF` fra graffe; ogni altra **non è una direttiva** (non apre né
    chiude nulla, quindi sposta `{$ELSE}`/`{$ENDIF}` attorno) e porta un avviso. L'evaluator segue il
    compilatore (`symbolConditionalsOnly`, `BlaiseDirectives`); un include non compone nulla in un file Blaise.

**Vincolo d'ambiente:** una sessione remota non raggiunge `*.jetbrains.com`: i task che scaricano la piattaforma
girano in locale, e i difetti che solo il verifier trova si cercano in locale prima di ogni release.

---

# 2. Baseline tecnica vincolante

## 2.1 Versioni fissate

| Componente | Versione | Nota |
|---|---:|---|
| IntelliJ IDEA (compilazione) | `2026.2.0.1` | build `262.8665.337` |
| IntelliJ IDEA (verifier) | `2026.2.0.1`, `2026.2.4`, `2026.3`, `2026.3.2` | `platformVerifyVersions`; vedi §2.2 |
| `since-build` | `262` | `until-build` non specificato — vedi §2.2 |
| Java toolchain · target Kotlin/JVM | `25` | richiesta da IntelliJ Platform 2026.2+ |
| Gradle Wrapper | `9.5.0` | massima pienamente supportata da Kotlin Gradle Plugin `2.4.10`; non passare a `9.6+` |
| IntelliJ Platform Gradle Plugin | `2.18.1` | con subplugin `settings` e `grammarkit` |
| Kotlin Gradle Plugin | `2.4.10` | Kotlin 2.x obbligatorio |
| JUnit | `4.13.2` | con il test framework della piattaforma |
| Free Pascal Compiler | `3.2.3` | sviluppo; **minima supportata 3.2.2** (0-bis 7) |
| Lazarus | `4.8` | consigliata |
| PasBuild | `1.11.1` | sviluppo; build system opzionale (ADR-0004); **minima supportata 1.10.0** (misurata: la 1.9.0 non ha `--offline`) |
| Blaise | `0.16.2` | sviluppo; compilatore opzionale (ADR-0004); **minima supportata 0.16.0** |

## 2.2 Regole sulle versioni

- Mai range dinamici (`+`, `latest.release`, `LATEST`). Ogni aggiornamento di toolchain in un commit dedicato,
  dopo: API changes JetBrains, suite, Plugin Verifier, smoke test in sandbox pulita.
- **Si compila contro la build più vecchia supportata e si verifica contro ogni IDE su cui il plugin gira.**
  `until-build` non è specificato, quindi `platformVerifyVersions` (lista) tiene la matrice allineata alle build in
  uso; aggiornando l'IDE, aggiungere la versione e rieseguire `verifyPlugin`. Il verifier **non** vede i vincoli di
  threading a run time (il divieto di lock nel paint della 2026.3 lo ha mostrato solo l'IDE installato): una build
  nuova si prova anche a mano.
- Non spostare `platformVersion` su una patch più recente solo perché l'IDE locale è stato aggiornato: un SDK più
  nuovo può introdurre riferimenti assenti nelle patch precedenti che `since-build 262` promette.
- Kotlin stdlib e `kotlinx-coroutines` le fornisce la piattaforma: non includerle (`kotlin.stdlib.default.dependency=false`).

## 2.3 Dipendenze del descriptor

Minimo `<depends>com.intellij.modules.platform</depends>`; un plugin bundled si aggiunge solo quando il codice lo
usa davvero.

---

# 4. Architettura — vincoli

## 4.3 Scelte architetturali

Progetto Gradle a modulo singolo · Kotlin scritto a mano, Java generato da Grammar-Kit/JFlex sotto
`build/generated/sources/grammarkit-{lexer,parser}/` · PSI nativo, non LSP · `PersistentStateComponent` di
progetto per la configurazione, non un `Sdk` custom · il compilatore del progetto come processo esterno, dietro `PascalCompilerDriver` (ADR-0004), via API pubbliche · stub index per
dichiarazioni top-level e membri · normalizzazione case-insensitive centralizzata (`util/`, `Locale.ROOT`) ·
read action brevi, nessuna I/O sull'EDT · UI DSL v2 per ogni schermata.

## 4.4 Vincoli di threading

Niente FPC, `lazbuild`, scansioni del filesystem o parsing XML pesante sull'EDT; operazioni lunghe come background
task o coroutine **con cancellazione** e progress; letture PSI sotto read action, modifiche sotto write action e
command processor; prima di una build salvare i documenti con le API della piattaforma; mai `runBlocking` sull'EDT.

## 4.5 API proibite

Reflection verso API interne · classi in package `impl` senza documentazione pubblica · `@ApiStatus.Internal` ·
frontend Kotlin K1 · Kotlin UI DSL v1 · override di interfacce non estendibili · API copiate da versioni IntelliJ
vecchie o da I-Pascal (nessuna licenza: **riuso non permesso**).

---

# 5. Struttura del repository

L'albero è in `docs/REPOSITORY.md`. Tre cose non ovvie: **non esiste `src/test/testData/`** (fixture inline,
nessun `ParsingTestCase`); `META-INF/pluginIcon.svg` è l'icona del plugin, `icons/pascal.svg` quella del tipo di
file; i generati vivono sotto `build/`, in due root separate, e si correggono solo nella grammatica, nei mixin o in
Gradle (§5.1 lì).

---

# Sviluppo e test

Fixture inline, `BasePlatformTestCase`, nessun file su disco (`docs/TESTING.md`). **Ogni bug corretto richiede un
test che falliva prima** e che torna rosso togliendo la correzione. Non eseguire FPC per inspection, hover o
completamento: è l'autorità sulla compilazione, non un servizio interattivo. Le nove trappole del ciclo test sono
in `.claude/rules/tests.md`; due regole sono imposte da hook (`.claude/settings.json`): scrivere sotto
`build/generated/` è rifiutato, e modificare `Pascal.bnf` ricorda `stubVersion` con il valore corrente.

```bash
./gradlew test                                              # suite completa
./gradlew test --tests '*StubVersion*'                      # mirato
./gradlew generateParser generateLexer                      # dopo una modifica alla grammatica
FPC_SOURCE_DIR=/usr/share/fpcsrc ./gradlew test             # con la RTL vera (PascalRtlIntegrationTest): il gate di ogni release
FPC_EXECUTABLE=/usr/bin/fpc GDB_EXECUTABLE=/usr/bin/gdb PASBUILD_EXECUTABLE=<pasbuild> BLAISE_EXECUTABLE=<blaise> ./gradlew fpcIntegrationTest --rerun
# i quattro strumenti veri (percorsi in CLAUDE.local.md); senza una variabile i suoi test sono SALTATI, non falliti: 37/37 solo con tutte; senza --rerun riusa il risultato
PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest    # corpus reale dopo OGNI modifica alla grammatica; i numeri si confrontano, non si guardano verdi
PASCAL_CORPUS_COMPILER=blaise PASCAL_CORPUS_MAX_LINES=100000 PASCAL_CORPUS_DIR=<blaise> ./gradlew corpusTest   # i sorgenti di Blaise letti come Blaise: il controllo di ogni regola di dialetto (ADR-0005)
# le righe SKIP del rapporto (> 20 000 righe) NON sono misurate: un «N su N puliti» vale solo senza SKIP
./gradlew fetchCorpus && ./gradlew corpusTest               # in CI (checkout fresco: prima prepareTestSandbox)
```

# Build e verifica

```bash
./gradlew clean buildPlugin                                 # ZIP in build/distributions/
# `clean` cancella tutto `build/`: ZIP delle versioni precedenti e ogni log salvato lì. I risultati del gate fuori da `build/`
./gradlew runIde                                            # sandbox sul target; cleanSandbox runIde per una pulita
./gradlew verifyPluginProjectConfiguration verifyPluginStructure verifyPlugin
```

**Gate di release**: suite con la RTL verde, `fpcIntegrationTest --rerun` verde, `verifyPlugin` `Compatible` su
ogni build della matrice (§2.1) **senza** righe «usages of deprecated/experimental/internal API» (quella riga è un
fallimento), `buildPlugin`, `runIde`, e l'installazione da ZIP **nell'IDE in uso**: dopo, `grep -c "Plugin to
blame" idea.log` non deve crescere. Le inspection del DevKit sono bloccanti (API interne, registrazioni errate,
threading, `plugin.xml`, chiavi del bundle, stdlib nel pacchetto, API obsolete).

---

# 27. Sicurezza

- **27.1 Processi:** argomenti strutturati (lista, mai stringa di shell), environment controllato, working
  directory validata, path canonicalizzato, output limitato, processo cancellabile, segreti redatti nei log.
- **27.2 XML** (`.lpi`/`.lpk`): DTD e external entity disabilitate, risorse limitate, nessuna URL remota, test XXE.
- **27.3 File system:** non scrivere fuori da progetto e output senza conferma; non cancellare directory utente;
  non seguire symlink in cancellazioni ricorsive; preview per i refactoring multi-file; scrittura atomica.
- **27.4 Dati:** nessun upload; nessuno script del progetto eseguito all'apertura; FPC, Blaise, `lazbuild` e
  `pasbuild` solo su azione o configurazione esplicita; gli extra argument importati si mostrano prima di fidarsi.

# 29.1 Definition of Done — per ogni commit

Scope coerente · test aggiunti o aggiornati e **verdi** · suite completa verde, o il motivo scritto · nessun warning
nuovo non giustificato · nessuna API interna · documentazione pertinente aggiornata (§0) · diff ispezionato · voce
in `CHANGELOG.md` se visibile all'utente.

# Appendice E — Criteri di revisione

Si **respinge** una modifica che: aggiunge una classe non registrata o non usata; registra extension inesistenti;
dichiara una feature senza test; trasforma il resolver in una scansione globale; usa regex per parsing strutturale
o search/replace per un Rename; abbassa la copertura per far passare la build; aggiunge `@Suppress("UnstableApiUsage")`
globale; imposta `until-build` senza strategia; decide nel debugger dentro gli adapter XDebugger invece che nel
motore testabile senza piattaforma (ADR-0003); aggiunge alla grammatica o al lexer, per ogni file, una forma che
un solo compilatore accetta — o chiede a una tabella globale ciò che è del compilatore (nomi forniti, tipi
primitivi) invece che al `PascalCompilerDriver` (ADR-0005); viola §4.4, §4.5 o §27. Si **accetta** una modifica piccola, che
deriva da `docs/ROADMAP.md`, ha test, usa solo API pubbliche, conserva le prestazioni, documenta le scelte, passa
build e verifier, e degrada in modo sicuro quando l'informazione manca. **Il principio che ordina tutto il resto:**
qualunque proposta che salti parser, PSI o resolve per arrivare prima a completion o refactoring va respinta.
