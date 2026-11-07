# CLAUDE.md — contratto di progetto

## Active Mind Object Pascal — plugin linguistico nativo per IntelliJ IDEA

**Stato:** 1.44.1 · milestone 0–10 consegnate · debugger Linux/GDB (milestone 12 in corso: breakpoint, step, stack, locali e globali, valori strutturati modificabili, Evaluate via PSI, condizioni, breakpoint log e temporanei, Run to Cursor, stop sulle eccezioni, campo delle espressioni con completamento, contenitori della RTL come contenuto) · diagramma senza lock nel paint (2026.3) · 1232 test verdi (13 opt-in saltati) · `fpcIntegrationTest` 13/13  
**Target di compilazione:** IntelliJ IDEA 2026.2.0.1, build `262.8665.337`, `since-build 262`  
**Verificato su:** `262.8665.337`, `262.11879.100` (2026.2.4) **e** `263.7307.200` (2026.3, la build in uso) — tutte
`Compatible`  
**Plugin ID:** `com.activemind.pascal` — **permanente dopo la pubblicazione**  
**Package radice:** `com.activemind.intellij.pascal` · **Vendor:** Active Mind  
**Licenza:** Artistic License 2.0  
**Toolchain Pascal:** FPC 3.2.3 di sviluppo, **3.2.2 minima supportata** · Lazarus 4.8 · GDB (18.1 in sviluppo) per il debugger, `gdbExecutablePath` vuoto = PATH

Questo file è il **contratto**: le regole e i vincoli che valgono per ogni modifica. Non contiene
storia né lavoro da fare.

---

# Dove sta tutto il resto

| Documento | Risponde a |
|---|---|
| `ROADMAP.md` | **cosa resta da fare**, in che ordine e perché |
| `docs/HISTORY.md` | **cosa è stato fatto**, come si è arrivati qui, quali guasti e perché. Log in append: l'ultima sezione è lo stato corrente |
| `CHANGELOG.md` | cosa noterebbe un utente, per release |
| `README.md` | cos'è il plugin, per chi lo installa |
| `docs/SPEC.md` | la specifica di bootstrap e delle milestone 0–12 (archivio) |
| `docs/ARCHITECTURE.md` | com'è fatto il codice, layer per layer |
| `docs/SCOPE.md` | quali dialetti, file e costrutti sono in ambito |
| `docs/GRAMMAR-COVERAGE.md` | quali costrutti sono supportati, e a che profondità |
| `docs/GRAMMAR-DESIGN.md` | le decisioni fondanti di lexer e parser |
| `docs/RESOLUTION.md` | come un nome diventa una dichiarazione |
| `docs/TESTING.md` | strategia di test completa e convenzioni delle fixture |
| `docs/BUILD.md` | prerequisiti, sandbox, debug, installazione locale |
| `docs/RELEASE.md` | gate di verifica, CI, pubblicazione, checklist manuale |
| `docs/TROUBLESHOOTING.md` | guasti ricorrenti e cosa controllare |
| `docs/CONVENTIONS.md` | convenzioni di codice per esteso |
| `docs/PLUGIN-XML.md` | quale extension point serve a quale funzione |
| `docs/REFERENCES.md` | fonti ufficiali |
| `docs/VERIFICATION.md` | fact-check di versioni, API e toolchain, con le fonti |
| `docs/decisions/` | ADR |
| skill `intellij-plugin-development` | le lezioni di piattaforma riutilizzabili. **Non duplicarle qui** |
| skill `activemind-pascal-workflow` (`.claude/skills/`) | **il metodo di questo progetto**: le ricette passo per passo (segnalazione, grammatica, resolve, completamento, test, gate e release, API, decisioni) con i comandi e l'indice dei sintomi. Si carica a richiesta; le regole restano qui |

## Mappa delle sezioni storiche

Circa 200 commenti nel codice citano sezioni per numero (`CLAUDE.md §15.2`, `§20.5`, …). La
numerazione **non è cambiata**: le sezioni si sono solo spostate. Dove trovarle:

| Sezioni | File |
|---|---|
| §0, §0-bis, §2, §4.3–§4.5, §5, §27, §29.1, Appendice E | **questo file** |
| §1, §3 | `docs/SCOPE.md` |
| §4.1–§4.2, §20 | `docs/ARCHITECTURE.md` |
| §6–§19, §31–§32 | `docs/SPEC.md` |
| §21 | `docs/GRAMMAR-COVERAGE.md` |
| §22, Appendice B | `docs/TESTING.md` |
| §23, Appendice F | `docs/BUILD.md` |
| §24, §25, §26, Appendice C | `docs/RELEASE.md` |
| §28 | `docs/TROUBLESHOOTING.md` |
| §29.2–§29.5 | `docs/HISTORY.md` |
| §30, §33, §34 | `ROADMAP.md` |
| §35 | `docs/REFERENCES.md` |
| Appendice A | `docs/PLUGIN-XML.md` |
| Appendice D | `docs/CONVENTIONS.md` |

La numerazione di questo file resta quindi volutamente lacunosa (0, 0-bis, 2, 4, 5, 27, 29): è il
prezzo di non invalidare circa 200 commenti.

---

# 0. Istruzioni operative

1. ispezionare lo stato effettivo del repository e non assumere che una fase sia già completata;
2. lavorare per incrementi piccoli e verificabili;
3. eseguire i test pertinenti prima e dopo ogni cambiamento;
4. non modificare manualmente file generati sotto `build/generated/sources/grammarkit-*`;
5. non introdurre API IntelliJ marcate `@ApiStatus.Internal`, `@IntellijInternalApi`,
   `@Experimental`, `@ScheduledForRemoval` o `@Deprecated(forRemoval = true)`; si verifica con `javap -v -p`
   **su ogni build della matrice** (JDK del toolchain Gradle; jar dello SDK nella cache Gradle e dell'IDE installato per
   le build che Gradle non ha, percorsi in `.claude.local.md`: `DynamicBundle(String)` era pulito nella 262 e deprecato
   nella 263, 1.44.1) leggendo
   le `RuntimeInvisibleAnnotations` **del membro usato** — un `@Internal` nel constant pool può appartenere a un
   altro membro, tipicamente `EP_NAME` — **e l'attributo `Deprecated: true`** del membro, che una ricerca delle
   sole annotazioni `ApiStatus` non vede (`XDebuggerManager.startSession` era deprecato e il primo grep lo
   aveva dato pulito, 1.37.0);
6. non aggirare il Plugin Verifier con suppressioni generiche;
7. non cambiare versioni di Gradle, Kotlin, IntelliJ Platform Gradle Plugin, Grammar-Kit o IDEA
   senza una decisione esplicita (§2.2);
8. non implementare più di un cambiamento sostanziale per pull request;
9. lasciare il branch compilabile, oppure documentare il blocco e il comando che lo riproduce;
10. non dichiarare completata una funzionalità finché non è verificata (§29.1).

**Documenti da aggiornare** quando il cambiamento lo richiede:

- `CHANGELOG.md`, se è visibile all'utente;
- `docs/HISTORY.md`, **in append**, con cosa è stato trovato e perché;
- `ROADMAP.md`, quando una voce è consegnata o cambia priorità;
- `README.md`, se cambia cosa il plugin fa o come si installa;
- i test;
- questo file, solo quando una decisione approvata lo rende obsoleto.

`docs/SPEC.md` e le appendici storiche degli altri documenti **non** si aggiornano: sono archivio.

## 0.1 Regola fondamentale

Il plugin è un **plugin linguistico nativo per la IntelliJ Platform**: PSI, riferimenti, indici e
servizi della piattaforma.

Non è e non deve diventare: un syntax highlighter; un wrapper attorno a un Language Server; un
editor Pascal separato; un fork non controllato di I-Pascal; un compilatore alternativo; un parser
che pretende codice sintatticamente completo.

Free Pascal resta l'autorità finale su cosa compila. Il plugin mantiene un modello sintattico e
semantico incrementale e **tollerante al codice incompleto**, perché l'editor deve restare utile
mentre il file è a metà.

Due conseguenze che ritornano continuamente: il parser deve produrre PSI usabile da input rotto, e
**nessuna funzione può scandire il progetto** — tutto ciò che è cross-file passa da un indice.

## 0.2 Protocollo di lavoro per ogni task

1. identificare cosa si sta cambiando e quale criterio lo dichiara fatto; per una **segnalazione**,
   riprodurla prima in una fixture con la RTL vera e i file dell'utente: dieci casi su dieci il sintomo
   indicava il sottosistema sbagliato (`docs/HISTORY.md`, memoria "closed reports");
2. leggere le classi e i test pertinenti;
3. scrivere prima un test che fallisce, quando praticabile;
4. implementare il cambiamento minimo;
5. eseguire: test mirati, poi `./gradlew test`; se il cambiamento tocca API IntelliJ o packaging,
   anche i controlli di compatibilità;
6. ispezionare il diff e verificare che non contenga segreti, file di sandbox, generati, cache IDE
   o binari FPC;
7. aggiornare la documentazione pertinente;
8. riassumere cosa è cambiato, quali test sono stati eseguiti, cosa resta fuori scope.

Quando un test non è stato eseguito, **dirlo**. Un "tutto verde" non verificato costa più di un
blocco dichiarato.

## 0.3 Stop condition

Fermarsi e riportare evidenze, senza inventare una soluzione, quando:

- la documentazione ufficiale contraddice questo contratto;
- un'API necessaria risulta interna o rimossa;
- il target `2026.2.0.1` non è risolvibile;
- un test fallisce per un problema esterno riproducibile;
- una decisione richiede una scelta di prodotto non definita (`ROADMAP.md`, §33);
- occorre riutilizzare codice terzo senza licenza chiara.

Il rapporto di blocco include comando, output essenziale, file coinvolti e almeno due alternative.

## 0.4 Commit e pull request

- **Un commit per cambiamento coerente.** Non mescolare un fix, un refactoring e un bump di versione.
- **Messaggio in inglese**, prefisso convenzionale (`feat`, `fix`, `docs`, `refactor`, `test`,
  `chore`), scope fra parentesi quando aiuta: `fix(stubs): …`. Per una release, la versione in coda
  al soggetto: `(1.10.3)`.
- **Il corpo spiega il perché, non il cosa.** Il diff dice già cosa è cambiato. Il corpo dice quale
  sintomo è stato osservato, quale era la causa, e perché la correzione è quella. Dove il sintomo
  indicava il sottosistema sbagliato, scriverlo: è l'informazione che serve la volta dopo.
- **Dichiarare cosa non è stato verificato.** Se la suite non è stata eseguita perché nessun test
  copre il cambiamento, il messaggio lo dice.
- `git push` e i tag **solo su richiesta esplicita**.
- **Integrazione:** il branch `feature/*` si pusha, poi `main` si porta in fast-forward allo stesso
  commit (`git push origin HEAD:main && git branch -f main HEAD`). Niente merge commit né PR.
- **Tag:** annotati, uno per commit di release, `vX.Y.Z` con messaggio `X.Y.Z — descrizione breve`.
  Nessun workflow si attiva sui tag: `build.yml` gira solo su push a `main` e PR, la pubblicazione
  sul Marketplace è manuale.
- **`git status --short` prima di `git add -A`.** Un hprof di 3,7 GB e una cartella `.agents/` di un altro
  strumento sono finiti in un commit di rilascio così (1.39.x, 1.41.3). Non committare: `build/`, `.gradle/`,
  `.intellijPlatform/`, sandbox, `.idea/` (tranne `.idea/icon.svg`), `.agents/`, binari FPC, credenziali. Un
  commit già pushato per errore si corregge con un commit successivo: il force push non è disponibile in questo
  ambiente.
- Una release è: bump di `pluginVersion`, voce in `CHANGELOG.md`, suite verde, `verifyPlugin`
  `Compatible`, poi tag. Procedura completa in `docs/RELEASE.md`.

---

# 0-bis. Vincoli verificati

Ogni voce è una **regola**, verificata contro fonti autorevoli (`docs/VERIFICATION.md`) o pagata con
un guasto reale. Il racconto di come sono state scoperte è in `docs/HISTORY.md`; qui c'è solo ciò che
vincola il codice.

1. **Plugin ID.** Non può contenere la parola `intellij`: `verifyPlugin` lo rifiuta
   (`TemplateWordInPluginId`, dal 2024-03-26). La regola vale **solo per l'ID** — il package Kotlin,
   il `pluginGroup` Maven e gli id dei `Configurable` possono conservarlo. Non usare
   `-mute TemplateWordInPluginId`. L'ID è **permanente** dopo la pubblicazione.

2. **Stub version e grammatica sono legati.** `PascalStubDefinition.stubVersion` va incrementata a
   **ogni** modifica di `Pascal.bnf`, non solo quando cambia il formato serializzato: uno stub
   registra *quali nodi dell'AST ne portavano uno*, quindi cambiare una regola cambia la forma
   dell'albero e invalida ogni stub persistito. `PascalStubVersionTest` confronta un'impronta della
   grammatica e fallisce altrimenti; `Pascal.bnf` è dichiarato input del task `test`, senza di che
   il guard risulterebbe UP-TO-DATE. Il sintomo non assomiglia alla causa: `Stub count (N) doesn't
   match stubbed node length (M)` dentro un contributor di completamento, popup vuoto, nessuna
   spiegazione.

3. **Dal wizard non si crea un modulo.** In `setupProject` il progetto è ancora in costruzione e il
   workspace model non può contenerne uno: `newModule` scrive `.iml` e `modules.xml`, restituisce un
   *bridge* senza entità dietro, e la configurazione dei root fallisce con `Cannot find module
   entity for ModuleId(...)`. I file esistono e il modulo no — indistinguibile, da fuori, dal non
   aver fatto nulla. Dal wizard si toccano solo **filesystem e impostazioni semplici**; moduli, root
   e indici si registrano da una `ProjectActivity` a progetto aperto.

4. **Un progetto senza modulo non indicizza nulla.** Senza modulo non c'è content root, senza
   content root nessun file entra negli indici. Tutto ciò che opera su un singolo file continua a
   funzionare mentre ogni funzione basata sugli indici tace. Per una segnalazione del tipo "la
   funzione X non fa nulla fra file diversi", il primo controllo è `.idea/modules.xml` e il `.iml`.

5. **Threading, deprecazioni del ciclo 2026.1.** `ReadAction.compute()` / `ReadAction.run()` /
   `runReadAction()` sono deprecati perché non cancellabili → `readAction {}`, `smartReadAction {}`,
   `ReadAction.nonBlocking()`. Gli handler AWT non girano più sotto write-intent lock: l'accesso PSI
   in handler di mouse, hover e gutter va avvolto in una read action. **`OSProcessHandler.waitFor()`
   su EDT o sotto read-lock logga `LOG.error`** → off-EDT o in coroutine.

6. **Severità FPC.** Le cinque che il compilatore emette sono **Fatal / Error / Warning / Note /
   Hint**, nel formato `file(riga,col) Severità: testo`. Non indicizzare su altro.

7. **Baseline FPC.** `fpc -iV` sulla macchina di sviluppo riporta 3.2.3, ma il pacchetto è
   `fpc-3.2.4~rc1` (branch *fixes* pre-rilascio). **3.2.2 è l'ultima stable upstream e la minima
   supportata**: non usare feature esclusive di 3.2.3/3.2.4-rc. La toolchain detection deve
   accettare un **intervallo** di versioni, non fare match esatto su una stringa.

8. **`since-build = 262`** è corretto. La tabella della documentazione JetBrains riporta `261`: è un
   errore, ignorarlo.

9. **Attributi Grammar-Kit.** `pathToParser` e `pathToPsiRoot` sono **correnti**, non legacy. I veri
   legacy sono `targetOutputDir` (lexer) e `targetFile`. Per dirigere l'output:
   `targetRootOutputDir`.

10. **IDEA 2026 è unificata.** Community e Ultimate sono state fuse; `intellijIdea(...)` è l'helper
    di dipendenza preferito.

11. **Generatori bundle di 2.18.1:** JFlex 1.10.17, Grammar-Kit 2023.3.4; il lexer usa lo skeleton
    IntelliJ `idea-flex.skeleton`.

12. **Il plugin Diagrams è una dipendenza opzionale, e deve restarlo.** `com.intellij.diagram`
    dipende da `com.intellij.modules.jetbrains` — **non** da `modules.ultimate`: sono i suoi moduli di
    contenuto per linguaggio (`intellij.diagram.java`, `.maven`, `.gradle`, `.vcs`, `.properties`) a
    richiederlo — ma incorpora `intellij.platform.commercial.verifier`, quindi è soggetto a licenza. Va
    dichiarato `<depends optional="true" config-file="pascal-diagram.xml">`: senza `optional` il plugin
    **intero** non si carica dove Diagrams manca o non è licenziato. Il suo extension point
    `com.intellij.diagram.Provider` non può comparire nel descriptor principale — un extension point
    sconosciuto è un errore fatale del descriptor, non una riga ignorata — e in Gradle serve
    `bundledPlugin("com.intellij.diagram")`.

    Tre **membri** dell'API Diagrams sono vietati dalla regola 5 e non vanno chiamati né sovrascritti:
    `DiagramDataModel.getRemovedElements()` e `.getRemovedEdges()` (`@Experimental`),
    `DiagramNodeBase.getFQN()` (`@Internal`). Il nome qualificato si espone con `getQualifiedName()`.
    Tutte le **classi** usate sono pulite a livello di classe: verificato con `javap -v` sulle
    `RuntimeVisibleAnnotations` *della classe*, non sulle stringhe presenti nel file (`docs/VERIFICATION.md` §8).

13. **Il `kind` di un tipo non è nello stub.** `classType` non è un nodo stubbato, quindi distinguere
    `class(TBase, IStore)` richiede risoluzione: non si può fare da indice. Dedurlo dal prefisso `I` è
    vietato — è una convenzione, non una regola — e `PascalHeritageResolver` rifiuta per principio di
    classificare ciò che non può provare. Conseguenza di costo, misurata: enumerare i tipi del progetto
    e cercarne i sottotipi non carica nessun AST; **classificare** una clausola di eredità carica il
    file del soggetto e quello dell'antenato, quindi si classifica solo ciò che si disegna. Dalla 1.32.0 lo
    stub di un `typeDecl` porta un `kind` (class/object/interface/record), letto dal suo stesso corpo senza
    risolvere nulla: dice *che cosa* dichiara il tipo, non che cosa sono i suoi antenati — la regola resta.

14. **Gli stub dipendono dalla configurazione condizionale.** Una dichiarazione in un ramo `{$IFDEF}` che la
    configurazione prova morto non ha stub (`PascalDeclarationStubFactory.shouldCreateStub`), e la piattaforma
    confronta lo stub tree letto dall'indice con la *spine* stubbata dell'AST usando **quello stesso predicato**
    — non il builder: un `skipChildProcessingWhenBuildingStubs` da solo produce `Stub count doesn't match` al
    primo caricamento di un albero. Conseguenza: **ogni scrittura** di `defines`, `targetOs`, `targetCpu`,
    `mode` o `extraArguments` passa da `PascalDefinesSettings.configurationChanged()`, che reindicizza e
    riparsifica; uno stub costruito con una configurazione e legato a un albero letto con un'altra è lo
    stesso errore. Nei test il progetto light è condiviso fra le classi: chi tocca quello stato lo azzera in
    `setUp`/`tearDown`. Dalla 1.31.0 (ADR-0002) anche il **parser** dipende dalla configurazione: il suo lexer
    (`PascalConditionalLexer`, installato da `PascalFileElementType`) collassa ogni ramo provatamente morto in
    un token di trivia, con la configurazione *del file* — mai quella del solo progetto, e mai `file.text` dentro
    il parse — e un fixture con un `{$IFDEF}` morto non ha PSI dentro quel ramo.

15. **GDB in modalità `auto` è C finché il programma non si ferma.** Il linguaggio iniziale è quello del
    simbolo `main`, codice di avvio della RTL senza debug info; la piattaforma registra i breakpoint prima di
    `-exec-run`, quindi ogni `-break-condition` registrata in quel modo era un assegnamento (`Pos = 3` sempre
    vera, 1.41.0–1.41.2). `GdbStartup` fissa `language pascal`, e ogni parentesi `language c` torna a `pascal`,
    mai ad `auto`: una condizione già registrata sotto `auto` non si ripara cambiando lingua dopo.

16. **Il debugger non chiama routine di file di libreria.** Il DWARF della RTL installata descrive come `LONGINT`
    parametri `Int64` (`FileSeek`): una chiamata da GDB restituisce spazzatura e corrompe lo stato del programma
    (1.41.2). `ProjectFileIndex.isInLibrary` → rifiuto con il motivo; le unit del progetto, compilate con `-gw3`,
    restano chiamabili.

17. **Il frammento del debugger è un `PascalFile` con il contesto in copyable user data; il resolver non legge
    `getContext()`.** Sale per `parent` e si ferma al file: ogni punto nuovo di resolve/completamento che legge
    `containingFile` o `isAncestor(…, origin)` dell'*origine* deve passare da `hostElement()`/`hostFile()`
    (`resolve/PascalFragmentHosts`), altrimenti il campo Evaluate non lo vede (1.43.0). Nel frammento si saltano
    i contributor il cui insert handler scrive nel file (`uses`).

18. **Il Diagrams plugin costruisce i componenti dei nodi dentro `paint()`, e dalla 2026.3 lì il R/W lock è
    vietato.** `DiagramNodeContainer` nasce in `DefaultUmlRenderer.tuneNode` durante il paint e da lì chiama
    `getIcon`, `getQualifiedName`, `getPresentableTitle`, `isInCategory`, `getVisibilityLevel`, `getNodeItems`,
    `getItemIcon/Name` del provider; una `ReadAction` presa lì viene *riportata* e gira senza lock
    (`withLocksSoftlyProhibited`), e ogni lettura di PSI, stub o indice dentro è un `SEVERE` «Plugin to blame».
    Ogni risposta che il paint chiede si calcola in `rebuild()` del data model e si legge da
    `PascalDiagramPresentation` (è lo schema di `JavaUmlDataModel`); un `PsiDiagramNode.getIdentifyingElement()`
    nel paint è già una read action. L'hover (`getNodeTooltip`, `mouseMoved`) non è paint ma non ha read action:
    la prende da sé, oppure lancia fuori dal mouse handler (1.44.1).

**Vincolo d'ambiente:** una sessione remota non raggiunge `*.jetbrains.com`, quindi i task che
scaricano la piattaforma girano solo in locale. Conseguenza imparata: i difetti che solo il Plugin
Verifier può scoprire vanno cercati con una run locale prima di ogni release.

---

# 2. Baseline tecnica vincolante

## 2.1 Versioni fissate

| Componente | Versione | Nota |
|---|---:|---|
| IntelliJ IDEA (compilazione) | `2026.2.0.1` | build `262.8665.337` |
| IntelliJ IDEA (verifier) | `2026.2.0.1`, `2026.2.4` **e** `2026.3` | `platformVerifyVersions`; vedi §2.2 |
| `since-build` | `262` | `until-build` non specificato — vedi §2.2 |
| Java toolchain | `25` | richiesta da IntelliJ Platform 2026.2+ |
| Gradle Wrapper | `9.5.0` | vedi §2.2 |
| IntelliJ Platform Gradle Plugin | `2.18.1` | con subplugin `settings` e `grammarkit` |
| Kotlin Gradle Plugin | `2.4.10` | Kotlin 2.x obbligatorio |
| JUnit | `4.13.2` | con il test framework della piattaforma |
| Free Pascal Compiler | `3.2.3` | sviluppo; **minima supportata 3.2.2** (§0-bis 7) |
| Lazarus | `4.8` | consigliata |

## 2.2 Regole sulle versioni

- Mai range dinamici: `+`, `latest.release`, `LATEST`.
- Gradle `9.5.0` è fissato intenzionalmente: Kotlin Gradle Plugin `2.4.10` lo dichiara come massima
  versione Gradle pienamente supportata. Non passare a `9.6+` finché la matrice Kotlin non lo
  supporta e la suite non è verde.
- Ogni aggiornamento di toolchain in una **PR dedicata**, e prima: leggere le API changes JetBrains,
  eseguire tutti i test, eseguire il Plugin Verifier, fare uno smoke test in sandbox pulita.
- **Si compila contro la build più vecchia supportata e si verifica contro ogni IDE su cui il plugin gira.**
  `until-build` non è specificato, quindi il plugin dichiara compatibilità con ogni IDE successivo:
  una matrice del verifier con una sola build renderebbe quella dichiarazione non verificata.
  `platformVerifyVersions` (lista, virgole) tiene gli altri estremi allineati alle build realmente in uso:
  l'ultima patch 2026.2 e la 2026.3 dal 2026-11-06. Aggiornando l'IDE di sviluppo, aggiungere la versione e
  rieseguire `verifyPlugin`. Il verifier **non** vede i vincoli di threading a run time (il divieto di lock
  nel paint della 2026.3 lo ha mostrato solo l'IDE installato, 1.44.1): una build nuova si prova anche a mano.
- Non spostare `platformVersion` su una patch più recente solo perché l'IDE locale è stato
  aggiornato: compilare contro un SDK più nuovo può introdurre riferimenti assenti nelle patch
  precedenti dello stesso branch, che `since-build 262` continua a promettere.
- Target di compilazione Kotlin/JVM e Java: **25**.
- **Non** includere la Kotlin stdlib: la fornisce la piattaforma
  (`kotlin.stdlib.default.dependency=false`).
- **Non** aggiungere `kotlinx-coroutines` esplicitamente: usare la versione della piattaforma.

## 2.3 Dipendenze del descriptor

La dipendenza minima è `<depends>com.intellij.modules.platform</depends>`. Aggiungere un plugin
bundled solo quando il codice lo usa davvero: una dipendenza inutile riduce la portabilità.

---

# 4. Architettura — vincoli

La forma del codice è in `docs/ARCHITECTURE.md`. Qui ci sono solo i vincoli che ogni modifica deve
rispettare.

## 4.3 Scelte architetturali

1. **Progetto Gradle a modulo singolo**, finché non emerge una necessità concreta.
2. **Kotlin** per il codice scritto a mano.
3. **Java generato** da Grammar-Kit/JFlex sotto `build/generated/sources/grammarkit-{lexer,parser}/`.
4. **PSI nativo IntelliJ**, non LSP.
5. **`PersistentStateComponent` di progetto** per la configurazione Pascal, non un `Sdk` custom.
6. **FPC come processo esterno**, via API pubbliche.
7. **Stub indices** per dichiarazioni top-level e membri rilevanti.
8. **Normalizzazione case-insensitive centralizzata** (`util/`, con `Locale.ROOT`).
9. **Read action brevi**, nessuna I/O esterna sull'EDT.
10. **UI DSL v2** per ogni schermata di configurazione.

## 4.4 Vincoli di threading

- Niente FPC, `lazbuild`, scansioni del filesystem o parsing XML pesante sull'EDT.
- Operazioni lunghe come background task o coroutine della piattaforma, **con cancellazione** e
  progress.
- Le letture PSI rispettano le read action; le modifiche a PSI e documenti le write action e il
  command processor.
- Prima di una build, salvare i documenti con le API della piattaforma: il salvataggio VFS non è
  sincrono su disco.
- Mai `runBlocking` sull'EDT.

## 4.5 API proibite

- reflection per raggiungere API interne;
- classi in package `impl` senza documentazione pubblica che ne consenta l'uso;
- `@ApiStatus.Internal`;
- dipendenze dal frontend Kotlin K1;
- Kotlin UI DSL v1;
- override di interfacce non estendibili;
- API copiate da versioni IntelliJ vecchie o da I-Pascal.

---

# 5. Struttura del repository

Un punto non ovvio: **non esiste `src/test/testData/`**. Nessun test usa file di fixture su disco —
le fixture sono inline (`myFixture.configureByText`) e nessun test estende `ParsingTestCase`.

```text
activemind-pascal-intellij-plugin/
├── .github/workflows/              # build.yml, compatibility.yml
├── corpus/                         # popolato da ./gradlew fetchCorpus, non versionato
├── docs/                           # tutta la documentazione (indice sopra)
│   └── decisions/                  # ADR
├── gradle/wrapper/
├── src/
│   ├── main/
│   │   ├── grammar/                # Pascal.bnf, Pascal.flex  ← ha un CLAUDE.md proprio
│   │   ├── java/                   # PascalParserUtil.java
│   │   ├── kotlin/com/activemind/intellij/pascal/
│   │   │   ├── lang/ lexer/ parser/ psi/                   # layer A — sintassi
│   │   │   ├── resolve/ types/ stubs/ index/ directives/   # layer B — simboli e tipi
│   │   │   ├── project/                                    # layer C — project model
│   │   │   ├── toolchain/ run/                             # layer D — FPC
│   │   │   ├── debugger/ (mi/, gdb/ = layer D; radice = E)  # GDB/MI, dalla 1.37.0 (ADR-0003); eccezioni (gdb/GdbExceptions,
│   │   │   │                                               #   PascalExceptionBreakpointType/Handler), frammenti (PascalExpressionFragments;
│   │   │   │                                               #   il salto all'host in resolve/PascalFragmentHosts)
│   │   │   ├── editor/ completion/ navigation/ documentation/
│   │   │   ├── refactoring/ inspections/ formatter/        # layer E — funzioni IDE
│   │   │   ├── generate/ hierarchy/                        # layer E — scrive codice, legge gerarchie
│   │   │   ├── diagram/                                    # layer E — solo con il plugin Diagrams
│   │   │   ├── lazarus/ util/
│   │   │   └── PascalBundle.kt
│   │   └── resources/
│   │       ├── META-INF/
│   │       │   ├── plugin.xml
│   │       │   ├── pascal-diagram.xml  # modulo OPZIONALE: caricato solo con com.intellij.diagram
│   │       │   ├── pluginIcon.svg      # icona del PLUGIN (Marketplace, lista plugin)
│   │       │   └── pluginIcon_dark.svg
│   │       ├── messages/PascalBundle.properties
│   │       ├── colorSchemes/ fileTemplates/ liveTemplates/ inspectionDescriptions/ intentionDescriptions/
│   │       └── icons/pascal{,_dark}.svg   # icona del TIPO DI FILE, non del plugin
│   └── test/kotlin/com/activemind/intellij/pascal/   # fixture inline: nessun testData/
├── .claude/
│   ├── settings.json               # hook di progetto (versionato)
│   ├── hooks/                      # gli script che gli hook eseguono
│   └── skills/activemind-pascal-workflow/   # il metodo del progetto (versionato)
├── CHANGELOG.md  CLAUDE.md  LICENSE  README.md  ROADMAP.md
└── build.gradle.kts  gradle.properties  settings.gradle.kts
```

**Le due icone si confondono facilmente:** `META-INF/pluginIcon.svg` è quella del plugin sul
Marketplace, `icons/pascal.svg` quella del tipo di file. Cambiare la seconda non cambia la listing.

## 5.1 File generati

- `generateLexer` e `generateParser` scrivono sotto
  `build/generated/sources/grammarkit-{lexer,parser}/java/main`. Le due root restano **separate**:
  così la pulizia di un task non cancella l'output dell'altro.
- I generati **non sono versionati**: appartengono a `build/` e devono essere riproducibili dalla
  grammatica. La CI parte da checkout pulito e li rigenera.
- **Non correggere a mano una classe generata.** Ogni correzione va in `Pascal.bnf`, `Pascal.flex`,
  nei mixin Kotlin o nella configurazione Gradle.

---

# Sviluppo e test

**Convenzione:** fixture inline, nessun file su disco. I test di piattaforma estendono
`BasePlatformTestCase` e costruiscono il sorgente con `myFixture.configureByText`. La motivazione e
gli scheletri sono in `docs/TESTING.md`; i sorgenti troppo grandi per un test vanno nel corpus
esterno.

**Ogni bug corretto richiede un test di regressione** che falliva prima: fixture minima, nome che
dice il sintomo, e la verifica che rimuovendo la correzione il test torni rosso. È il solo modo per
cui una correzione non si riapre.

**Non eseguire FPC per ogni inspection, hover o completamento.** FPC è l'autorità sulla
compilazione, non un servizio interattivo.

**Otto trappole del ciclo test, pagate:**

- un test JUnit 3 con corpo a espressione che **restituisce un valore** (`fun testX() = helper(...)`) non è
  un test: viene saltato in silenzio. Corpo a blocco;
- `NoSuchMethodError` che sopravvive a `clean` → `./gradlew compileTestKotlin --rerun` (compilazione
  incrementale Kotlin, `docs/TROUBLESHOOTING.md` §28.14), non il codice;
- il parsing pulito non basta: dopo una modifica alla grammatica si asseriscono **nomi e risoluzione**, non la
  sola assenza di error element;
- per capire cosa fa il parser su un file vero, un test `Zz*Test` temporaneo che stampa (`DebugUtil.psiToString`,
  primi error element con riga) e si legge dal report (`build/test-results/test/*.xml`, `system-out`); si
  cancella prima del commit;
- un task Gradle opt-in (`fpcIntegrationTest`) senza `--rerun` riusa il risultato precedente e dice BUILD
  SUCCESSFUL in 2 s: un mutation check "verde" così non ha eseguito nulla (1.41.3); e un test d'integrazione
  replica l'**ordine dei comandi del plugin** (breakpoint prima di `-exec-run`), non uno comodo — il test della
  1.41.0 era verde con il difetto dentro;
- nelle raw string Kotlin dei test `$` è un template (`$rdi`, `_vptr$TOBJECT` → `${'$'}`) e nei pattern di
  `FakeGdb` è un'ancora regex (`\$`): tre compilazioni fallite in una sessione.
- un build che fallisce in **compilazione** lascia al suo posto l'XML del giro precedente: un mutation check letto da
  `build/test-results` ha detto verde con la mutazione dentro (1.44.1). Cancellare l'XML della classe prima, e leggere
  l'exit code insieme al report;
- un hook che la piattaforma chiama nel `paint()` o in un handler AWT si testa su un **pooled thread senza read
  action** (`executeOnPooledThread`, con `assertFalse(isReadAccessAllowed)` dentro): ogni lettura PSI lì è un
  `LOG.error`, quindi rosso. `withLocksProhibited` è `@Internal` e non si usa nemmeno nei test (1.44.1).

**Due regole sono imposte da hook**, non sperate (`.claude/settings.json`, script in
`.claude/hooks/`): una scrittura sotto `build/generated/` viene **rifiutata**, e modificando
`Pascal.bnf` arriva il promemoria su `stubVersion` con il valore corrente. La seconda esiste perché
quella regola, pur scritta, è già stata violata una volta (1.10.1).

```bash
./gradlew test                             # suite completa
./gradlew test --tests '*StubVersion*'     # mirato
./gradlew generateParser generateLexer     # dopo una modifica alla grammatica
FPC_EXECUTABLE=/usr/bin/fpc GDB_EXECUTABLE=/usr/bin/gdb ./gradlew fpcIntegrationTest --rerun   # differenziali fpc + debugger su gdb vero, opt-in; senza --rerun Gradle riusa il risultato
FPC_SOURCE_DIR=/usr/share/fpcsrc ./gradlew test            # la suite con la RTL vera (PascalRtlIntegrationTest): il gate di ogni release
PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest   # corpus reale, dopo OGNI modifica alla grammatica; i numeri si leggono e si confrontano, non si guardano solo verdi
./gradlew fetchCorpus && ./gradlew corpusTest              # lo stesso, in CI (in un checkout fresco serve prima `prepareTestSandbox`, §28.16)
```

# Build e verifica

```bash
./gradlew clean buildPlugin                # ZIP in build/distributions/
./gradlew runIde                           # sandbox sul target
./gradlew cleanSandbox runIde              # sandbox pulita
./gradlew verifyPluginProjectConfiguration verifyPluginStructure verifyPlugin
```

Gate obbligatori prima di una release — `FPC_SOURCE_DIR=/usr/share/fpcsrc ./gradlew test` verde,
`fpcIntegrationTest --rerun` verde con fpc e gdb veri, `verifyPlugin` `Compatible` su ogni build della matrice
(§2.1) senza righe «usages of», `buildPlugin`, più `runIde` e l'installazione da ZIP **nell'IDE in uso**: il
verifier non vede i vincoli a run time, e dopo l'installazione `grep -c "Plugin to blame" idea.log` non deve
crescere (1.44.1). Procedura e checklist in `docs/RELEASE.md`, prerequisiti e installazione locale in `docs/BUILD.md`.

Le inspection del DevKit vanno trattate come **bloccanti**: uso di API interne, registrazione errata
di extension, classi non istanziabili, violazioni di threading, problemi di `plugin.xml`, chiavi
mancanti nel resource bundle, Kotlin stdlib nel pacchetto, API obsolete.

---

# 27. Sicurezza

## 27.1 Esecuzione di processi

Argomenti **strutturati** (lista, non stringa di shell); nessuna interpolazione di shell;
environment controllato; working directory validata; path canonicalizzato dove possibile; dimensione
dell'output gestita; processo cancellabile; segreti redatti nei log.

## 27.2 XML

Per `.lpi`/`.lpk`: DTD disabilitate, external entity disabilitate, risorse limitate, nessuna URL
remota risolta, test XXE presente.

## 27.3 File system

Non scrivere fuori da progetto e output senza conferma; non cancellare directory utente; non seguire
symlink in cancellazioni ricorsive; preview per i refactoring multi-file; scrittura atomica dove
possibile.

## 27.4 Dati del plugin

Nessun upload. Nessuna esecuzione automatica di script del progetto all'apertura. FPC e `lazbuild`
solo su azione utente o configurazione esplicita. Non fidarsi degli extra argument importati da un
progetto senza mostrarli.

---

# 29.1 Definition of Done — per ogni PR

- scope limitato a un cambiamento coerente;
- test aggiunti o aggiornati, e **verdi**;
- suite completa verde, oppure il motivo per cui non è stata eseguita, scritto;
- nessun warning nuovo non giustificato;
- nessuna API interna;
- documentazione pertinente aggiornata (§0);
- diff ispezionato: nessun segreto, nessun generato, nessun file di sandbox;
- voce in `CHANGELOG.md` se il cambiamento è visibile all'utente.

I cancelli storici degli MVP e della 1.0 (§29.2–§29.5) sono in `docs/HISTORY.md`: tutti superati.

---

# Appendice E — Criteri di revisione

Una modifica va **respinta** quando:

- aggiunge una classe non registrata o non usata;
- registra extension inesistenti;
- usa API copiate da versioni IntelliJ vecchie;
- dichiara una feature senza test;
- modifica a mano i sorgenti sotto `build/generated/sources/grammarkit-*`;
- trasforma il resolver in una scansione globale;
- usa regex per parsing strutturale;
- usa search/replace per un Rename;
- lancia FPC sull'EDT;
- concatena una command line di shell;
- include token o segreti;
- abbassa la copertura dei test per far passare la build;
- aggiunge `@Suppress("UnstableApiUsage")` in modo globale;
- imposta `until-build` arbitrariamente, senza strategia;
- copia codice I-Pascal senza audit (nessuna licenza: **riuso non permesso**);
- decide nel debugger dentro gli adapter XDebugger invece che nel motore testabile senza piattaforma (ADR-0003).

Una modifica può essere **accettata** quando è piccola, deriva da una voce di `ROADMAP.md`, ha test,
usa solo API pubbliche, conserva le prestazioni, documenta le scelte, passa build e verifier, e
degrada in modo sicuro quando l'informazione non c'è.

**Il principio che ordina tutto il resto:** qualunque proposta che salti parser, PSI o resolve per
arrivare prima a completion o refactoring va respinta. Produrrebbe funzioni fragili e non
verificabili.

<!-- rtk-instructions v2 -->
# Command output

Command output here is condensed to save tokens, keeping every signal and
dropping costly noise. Treat it as the complete result: run commands
normally, and batch related commands into one call to avoid extra turns.
Truncated results state their recovery path in their own output. Re-run a
command as `rtk bypass <cmd>` only when its result is unusable: empty when
output was clearly expected, contradicting its exit code, or garbled.
<!-- /rtk-instructions -->