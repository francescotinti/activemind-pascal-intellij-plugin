# CLAUDE.md — Specifica di progetto

## Plugin Object Pascal nativo per IntelliJ IDEA 2026.2.0.1

**Stato del documento:** contratto tecnico attivo. Il bootstrap e le milestone 0–12 (ex §6–§19,
§31–§32) sono in `docs/SPEC.md`: descrivono lavoro in gran parte già consegnato.  
**Data della baseline:** 26 luglio 2026  
**Stato corrente:** **1.11.0** — milestone 0–10 consegnate, nessun debugger. Piano aperto in
`ROADMAP.md`, cronologia per release in `CHANGELOG.md`. `docs/STATUS.md` racconta come si è
arrivati qui e cosa resta non dimostrato.  
**Target IDE verificato:** IntelliJ IDEA 2026.2.0.1, build `262.8665.337`  
**Nome del repository:** `object-pascal-intellij`  
**Nome visualizzato:** `Active Mind Object Pascal` (deciso 2026-07-28)  
**Plugin ID definitivo:** `com.activemind.pascal` (deciso 2026-07-26; NON può contenere `intellij`)  
**Package radice:** `com.activemind.intellij.pascal`  
**Vendor:** `Active Mind` — `francesco.tinti@activemind.it`  
**Linguaggio del plugin:** Kotlin, con codice Java generato da Grammar-Kit/JFlex  
**Toolchain Pascal primaria:** Free Pascal Compiler 3.2.3 (baseline di sviluppo; 3.2.2 supportata)  
**IDE Pascal interoperabile:** Lazarus 4.x; baseline consigliata Lazarus 4.8  
**Licenza del nuovo repository:** Artistic License 2.0 (decisa 2026-07-26; file `LICENSE` presente).

---

# 0-bis. Errata verificata (2026-07-26)

Questa specifica è stata verificata contro fonti autorevoli prima di scrivere codice
(evidenze e URL in `docs/VERIFICATION.md`). Esito: **0 problemi critici**; ogni versione
fissata esiste ed è coerente. Le correzioni fattuali di seguito prevalgono sul testo
originale dove differiscono:

Le sezioni §6–§19 e §31–§32 citate qui vivono in `docs/SPEC.md`.

1. **§6.3.1** — `pathToParser`/`pathToPsiRoot` sono attributi **correnti**, non legacy. I veri
   legacy sono `targetOutputDir` (lexer) e `targetFile`. (Corretto anche inline in §6.3.1.)
2. **Default generatori bundle di 2.18.1**: JFlex **1.10.17**, Grammar-Kit **2023.3.4**; il lexer
   usa lo skeleton IntelliJ `idea-flex.skeleton`.
3. **Threading (integra §4.4)** — deprecazioni introdotte nel ciclo 2026.1, rilevanti per un
   plugin linguistico:
   - `ReadAction.compute()` / `ReadAction.run()` / `runReadAction()` sono **deprecati**
     (non-cancellabili) → usare `readAction {}` / `smartReadAction {}` / `ReadAction.nonBlocking()`;
   - gli handler AWT non girano più sotto write-intent lock: l'accesso PSI in
     mouse/hover/gutter handler va avvolto in una read action;
   - **`OSProcessHandler.waitFor()` su EDT o sotto read-lock ora logga `LOG.error`** → farlo
     off-EDT / in coroutine (colpisce direttamente la Milestone 8, run config FPC).
4. **Unificazione IDEA 2026**: Community/Ultimate sono stati fusi; `intellijIdea(...)` è l'helper
   di dipendenza preferito (già in uso in `build.gradle.kts`).
5. **`since-build = 262`** è corretto: la tabella docs JetBrains riporta per errore `261` — ignorarlo.
6. **Parser output FPC**: le severità reali su cui indicizzare sono **Fatal / Error / Warning /
   Note / Hint** (formato `file(riga,col) Severità: testo`).
7. **Plugin ID — correzione bloccante scoperta eseguendo il Plugin Verifier (2026-07-26).**
   Il valore originale `com.activemind.intellij.pascal` fa **fallire `verifyPlugin`**: JetBrains
   vieta i plugin ID contenenti la parola `intellij` (regola `TemplateWordInPluginId`, attiva dal
   2024-03-26). ID definitivo: **`com.activemind.pascal`**. Note:
   - la regola vale **solo per il plugin ID**: il package Kotlin `com.activemind.intellij.pascal`,
     il `pluginGroup` Maven e gli id dei `Configurable` possono conservare `intellij`;
   - **non** usare `-mute TemplateWordInPluginId` per aggirare il controllo (vietato da §0.7, e
     comunque applicabile solo a plugin già pubblicati);
   - l'ID è **permanente** dopo la pubblicazione sul Marketplace.
   Esito dopo la correzione: `com.activemind.pascal:0.1.0-SNAPSHOT against IU-262.8665.337:
   **Compatible**`.
8. **Baseline FPC allineata a `3.2.3`** (decisione 2026-07-26, §2.1 aggiornata). Contesto verificato
   sulla macchina di sviluppo:
   - `fpc -iV` riporta **3.2.3**, ma il pacchetto è **`fpc-3.2.4~rc1-3.fc44`** (Fedora): si tratta
     del branch *fixes* pre-rilascio della 3.2.4, non di una release stabile a sé;
   - **`3.2.2` resta l'ultima stable ufficiale upstream** ed è quindi la **versione minima
     supportata**: il plugin non deve richiedere feature esclusive di 3.2.3/3.2.4-rc;
   - la toolchain detection deve **accettare un intervallo di versioni** e non fare match esatto su
     una stringa; i test differenziali FPC vanno eseguiti idealmente su entrambe (3.2.2 e 3.2.3);
   - quando la 3.2.4 finale esce, rivalutare la baseline in una PR dedicata.

9. **Stub version e grammatica sono legati** (scoperto 2026-07-28, v1.10.1). Un albero di stub registra
   *quali nodi dell'AST portavano uno stub*: cambiare una regola di `Pascal.bnf` cambia la forma
   dell'albero, quindi ogni stub persistito diventa incoerente. Il sintomo non assomiglia alla causa —
   `Stub count (N) doesn't match stubbed node length (M)` lanciato dentro un contributor di
   completamento, che abbatte l'intera sessione e lascia un popup vuoto senza spiegazione. Regola:
   **`PascalStubDefinition.stubVersion` va incrementata a ogni modifica di `Pascal.bnf`**, non solo
   quando cambia il formato serializzato. `PascalStubVersionTest` confronta un'impronta della grammatica
   e fallisce altrimenti; `Pascal.bnf` è dichiarato input del task `test`, senza di che il guard
   risulterebbe UP-TO-DATE e non girerebbe mai.

10. **Il `setupProject` del wizard non è un progetto** (scoperto 2026-07-28, v1.10.3). In quella fase il
    progetto è ancora in costruzione e il workspace model non può contenere un modulo: `newModule`
    scrive `.iml` e `modules.xml`, restituisce un *bridge* senza entità dietro, e la configurazione dei
    root fallisce con `Cannot find module entity for ModuleId(...)`. I file esistono sul disco e il
    modulo non esiste — indistinguibile, dall'esterno, dal non aver fatto nulla. Regola: dal wizard si
    toccano solo **filesystem e impostazioni semplici**; tutto ciò che richiede il project model —
    moduli, root, indici — va registrato e svolto da una `ProjectActivity` a progetto aperto.

11. **Un progetto senza modulo non indicizza nulla** (stessa sessione). Senza modulo non c'è content
    root; senza content root nessun file entra negli indici. La forma del guasto è insidiosa: tutto ciò
    che opera su un singolo file continua a funzionare, mentre ogni funzione basata sugli indici tace.
    Il wizard crea quindi sempre un modulo, e per una segnalazione del tipo "la funzione X non fa nulla
    fra file diversi" il primo controllo è `.idea/modules.xml` e il `.iml`.

Vincolo d'ambiente: la sessione remota di sviluppo non può scaricare la piattaforma
(`*.jetbrains.com` bloccato); build e validazione avvengono in locale (`docs/VERIFICATION.md` §7).

---

# 0. Istruzioni operative per Claude Code

Questo file è il contratto tecnico del progetto. Claude Code deve:

1. leggere integralmente questo documento prima di modificare il repository;
2. ispezionare lo stato effettivo del repository e non assumere che una fase sia già completata;
3. lavorare per milestone piccole e verificabili;
4. eseguire i test pertinenti prima e dopo ogni cambiamento;
5. non modificare manualmente file generati sotto `build/generated/sources/grammarkit-*`;
6. non introdurre API IntelliJ marcate `@ApiStatus.Internal`, `@IntellijInternalApi`, `@Experimental`, `@ScheduledForRemoval` o `@Deprecated(forRemoval = true)`;
7. non aggirare il Plugin Verifier con suppressioni generiche;
8. non cambiare versioni di Gradle, Kotlin, IntelliJ Platform Gradle Plugin, Grammar-Kit o IDEA senza una issue o una decisione architetturale esplicita;
9. non implementare più di una milestone sostanziale per singola pull request;
10. mantenere aggiornati:
    - `README.md`;
    - `CHANGELOG.md`, se il cambiamento è visibile all'utente;
    - `docs/STATUS.md`, in append: è un log, l'ultima sezione è lo stato corrente;
    - `ROADMAP.md`, quando una voce viene consegnata o cambia priorità;
    - i test;
    - questa specifica, solo quando una decisione approvata la rende obsoleta;
    - `docs/SPEC.md` **non** va aggiornato: è storia del bootstrap e delle milestone;
11. lasciare sempre il branch in uno stato compilabile oppure documentare con precisione il blocco e il comando che lo riproduce;
12. non dichiarare completata una funzionalità finché i criteri di accettazione della relativa fase non sono soddisfatti.

## 0.1 Regola fondamentale

Il plugin deve essere un **plugin linguistico nativo per la IntelliJ Platform**, basato su PSI, riferimenti, indici e servizi della piattaforma.

Non deve essere:

- un semplice syntax highlighter;
- un wrapper attorno a un Language Server;
- un editor Pascal separato;
- un fork diretto non controllato di I-Pascal;
- un compilatore Pascal alternativo;
- un parser che richiede codice sempre sintatticamente completo.

Free Pascal resta l'autorità finale per compilazione e diagnostica. Il plugin mantiene un modello sintattico e semantico incrementale, tollerante al codice incompleto, per offrire l'esperienza interattiva dell'IDE.

## 0.2 Protocollo di lavoro per ogni task

Per ogni task Claude Code deve seguire questa sequenza:

1. identificare la milestone e il criterio di accettazione interessato;
2. leggere le classi e i test pertinenti;
3. eseguire il test minimo che fotografa lo stato iniziale;
4. scrivere o aggiornare prima un test che fallisce quando praticabile;
5. implementare il cambiamento minimo;
6. eseguire:
   - test mirati;
   - `./gradlew test`;
   - controlli di compatibilità pertinenti, quando il cambiamento tocca API IntelliJ o packaging;
7. ispezionare il diff;
8. verificare che non siano stati inclusi:
   - segreti;
   - file della sandbox;
   - file generati non desiderati;
   - cache IDE;
   - binari FPC;
9. aggiornare la documentazione di stato;
10. riassumere:
    - cosa è cambiato;
    - quali test sono stati eseguiti;
    - cosa resta fuori scope.

## 0.3 Stop condition

Claude Code deve fermarsi e riportare evidenze, senza inventare una soluzione, quando:

- la documentazione ufficiale contraddice questa specifica;
- un'API necessaria risulta interna o rimossa;
- il target esatto `2026.2.0.1` non è risolvibile;
- un test fallisce per un problema esterno riproducibile;
- una decisione richiede una scelta di prodotto non definita;
- occorre riutilizzare codice terzo senza licenza chiara.

Il rapporto di blocco deve includere comando, output essenziale, file coinvolti e almeno due alternative tecniche.

---

# 1. Visione del prodotto

## 1.1 Obiettivo

Realizzare un supporto Object Pascal moderno e nativo dentro IntelliJ IDEA, con un'esperienza coerente con gli altri linguaggi JetBrains:

- riconoscimento dei file Pascal;
- lexer e parser robusti;
- PSI navigabile;
- evidenziazione sintattica e semantica;
- Structure View;
- ricerca di classi, routine e simboli;
- Go to Declaration/Definition;
- Find Usages;
- Rename sicuro;
- completamento;
- parameter info;
- documentazione rapida;
- formatter;
- inspections e quick fixes;
- compilazione ed esecuzione tramite FPC;
- importazione dei progetti Lazarus;
- in una fase successiva, debug tramite GDB/LLDB e XDebugger.

## 1.2 Utente primario

Sviluppatore abituato a IntelliJ IDEA, PhpStorm, PyCharm, GoLand, RustRover o altri IDE JetBrains, che vuole:

- scrivere applicazioni CLI e librerie in Free Pascal;
- lavorare su programmi composti da molte unit;
- mantenere progetti Lazarus senza rinunciare all'ecosistema JetBrains;
- usare Git, terminale, diff, AI coding, refactoring e navigazione della piattaforma IntelliJ.

## 1.3 Principi di prodotto

1. **Correttezza prima della quantità di feature.**
2. **Prestazioni incrementali:** nessuna scansione completa del progetto durante digitazione ordinaria.
3. **Tolleranza agli errori:** il parser deve restare utile mentre il file è incompleto.
4. **Case-insensitivity Pascal:** risoluzione e indici devono rispettare la semantica del linguaggio.
5. **FPC come fonte finale di verità:** non duplicare il compilatore dove non necessario.
6. **API pubbliche JetBrains soltanto.**
7. **Funzionalità progressive:** ogni release deve essere usabile senza attendere il completamento dell'intera roadmap.
8. **Compatibilità riproducibile:** versioni e build pinning espliciti.
9. **Nessun lock-in del progetto Pascal:** il codice deve continuare a compilare da terminale.
10. **Testing su codice reale:** oltre alle fixture, usare corpus open source con licenze compatibili.

---

# 2. Baseline tecnica vincolante

## 2.1 Versioni iniziali

| Componente | Versione fissata | Nota |
|---|---:|---|
| IntelliJ IDEA | `2026.2.0.1` | build `262.8665.337` |
| `since-build` | `262` | compatibilità minima iniziale |
| Java toolchain | `25` | richiesta per target IntelliJ Platform 2026.2+ |
| Gradle Wrapper | `9.5.0` | versione pinning iniziale |
| IntelliJ Platform Gradle Plugin | `2.18.1` | plugin `org.jetbrains.intellij.platform` |
| IntelliJ Platform Settings Plugin | `2.18.1` | plugin `org.jetbrains.intellij.platform.settings` |
| Kotlin Gradle Plugin | `2.4.10` | Kotlin 2.x obbligatorio per le piattaforme recenti |
| IntelliJ Platform GrammarKit subplugin | `2.18.1` | plugin `org.jetbrains.intellij.platform.grammarkit` |
| Grammar-Kit/JFlex toolchain | fornita dal subplugin `2.18.1` | non fissare dipendenze generator separate senza necessità |
| JUnit | `4.13.2` | insieme al test framework della IntelliJ Platform |
| Free Pascal Compiler | `3.2.3` | baseline di sviluppo (vedi §0-bis punto 8); **minima supportata: `3.2.2`** |
| Lazarus | `4.8` consigliato | supporto import/build successivo |

## 2.2 Regole sulle versioni

- Non usare range dinamici come `+`, `latest.release` o `LATEST`.
- Non aggiornare automaticamente le versioni durante le milestone funzionali.
- Gradle `9.5.0` è fissato intenzionalmente: Kotlin Gradle Plugin `2.4.10` lo dichiara come versione Gradle massima pienamente supportata. Non passare a Gradle `9.6+` finché la matrice Kotlin non lo supporta e la suite completa non è verde.
- Gli aggiornamenti toolchain devono avvenire in una PR dedicata.
- Prima di ogni aggiornamento:
  1. leggere le API changes JetBrains;
  2. eseguire tutti i test;
  3. eseguire Plugin Verifier;
  4. eseguire smoke test in una sandbox pulita.
- `until-build` deve restare non specificato inizialmente. La compatibilità futura deve comunque essere verificata esplicitamente prima della pubblicazione.
- Il target di compilazione Kotlin/JVM e Java è 25.
- Non includere Kotlin stdlib nel plugin: la piattaforma la fornisce.
- Non aggiungere esplicitamente `kotlinx-coroutines` senza una necessità documentata: usare la versione fornita dalla piattaforma.

## 2.3 Edizione di IDEA

Il progetto deve funzionare su IntelliJ IDEA 2026.2.0.1 senza dipendere dal plugin Java, salvo decisione successiva.

Nel `plugin.xml` la dipendenza minima è:

```xml
<depends>com.intellij.modules.platform</depends>
```

Aggiungere dipendenze da plugin bundled soltanto quando il codice le usa davvero. Una dipendenza non necessaria riduce la portabilità del plugin.

---

# 3. Ambito funzionale

## 3.1 Dialetti supportati inizialmente

Priorità:

1. Free Pascal in `{$mode objfpc}`;
2. Free Pascal in `{$mode delphi}`;
3. sintassi comune Object Pascal;
4. estensioni FPC più diffuse;
5. compatibilità Delphi sorgente dove non richiede SDK o form designer proprietari.

Da non promettere nella prima release:

- piena compatibilità con tutte le versioni Delphi;
- risoluzione completa di DCU proprietarie;
- compilazione con `dcc32`, `dcc64` o toolchain Embarcadero;
- supporto visuale DFM/LFM;
- designer GUI;
- debugger completo;
- cross-compilation guidata per ogni target;
- parser binario di PPU;
- compatibilità ISO Pascal completa e indipendente da FPC.

## 3.2 Tipi di file

Prima release:

- `.pas`
- `.pp`
- `.p`
- `.lpr`
- `.dpr`
- `.dpk`
- `.inc`

Fasi successive:

- `.lpi`
- `.lpk`
- `.lfm`
- `.dfm`
- `.cfg`
- eventuali manifest/package metadata FPC.

Gli include `.inc` sono frammenti contestuali. In assenza del contesto includente, il parser deve fornire highlighting e un PSI parziale senza produrre una cascata incontrollata di errori.

## 3.3 Costrutti linguistici minimi

Il lexer/parser deve evolvere per coprire:

- `program`, `unit`, `library`, `package`;
- `interface`, `implementation`, `initialization`, `finalization`;
- clausole `uses`, incluso `UnitName in 'path.pas'`;
- `label`, `const`, `resourcestring`, `type`, `var`, `threadvar`;
- procedure e funzioni globali, metodi, routine annidate;
- parametri `const`, `var`, `out`, `constref`;
- calling conventions e direttive di routine;
- overload, override, virtual, dynamic, abstract, static, inline, external, forward;
- classi, object, record, object record, class record;
- interfacce;
- ereditarietà e implementazione di interfacce;
- visibilità `strict private`, `private`, `strict protected`, `protected`, `public`, `published`, `automated`;
- campi, metodi, proprietà e indici;
- enumerazioni, set, array statici e dinamici;
- puntatori e riferimenti a routine;
- alias e tipi distinti;
- generics FPC (`generic`/`specialize`) e sintassi Delphi;
- class/record/type helpers;
- operator overloading;
- eccezioni;
- `begin/end`, `if/then/else`, `case`, `for`, `while`, `repeat/until`, `with`, `try/except/finally`, `raise`, `goto`;
- espressioni, accesso ai membri, chiamate, cast, dereferenziazione, indirizzi;
- `asm ... end`;
- attributi e direttive del compilatore;
- include e compilazione condizionale;
- nomi di unit con punti;
- identificatori escaped, ove previsti dal dialetto.

## 3.4 Commenti, stringhe e letterali

Supportare almeno:

- commenti `{ ... }`;
- commenti `(* ... *)`;
- commenti `// ...`;
- compiler directives `{$...}` e `(*$...*)` come token distinti dai commenti ordinari;
- stringhe delimitate da apostrofo;
- apostrofi raddoppiati nelle stringhe;
- concatenazione di stringhe e codici carattere;
- numeri decimali, esadecimali, binari e ottali secondo FPC;
- reali ed esponenti;
- separatori e suffissi specifici del dialetto, solo quando verificati con FPC.

## 3.5 Non-obiettivi dell'MVP

L'MVP non deve includere:

- designer visuale;
- debugger;
- refactoring strutturali complessi;
- piena inferenza di tipo su ogni feature del linguaggio;
- importazione mutabile dei file Lazarus;
- Marketplace publishing;
- supporto Delphi binario;
- analisi di PPU;
- AI proprietaria integrata nel plugin.

---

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
└── GDB/LLDB, soltanto nella fase debugger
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
- output console.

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
- refactoring.

## 4.3 Scelte architetturali iniziali

1. **Single-module Gradle project** finché non emerge una necessità concreta di multi-modulo.
2. **Kotlin per il codice manuale.**
3. **Java generato da Grammar-Kit/JFlex** sotto `build/generated/sources/grammarkit-lexer/java/main` e `build/generated/sources/grammarkit-parser/java/main`.
4. **PSI nativo IntelliJ**, non LSP.
5. **PersistentStateComponent di progetto** per la configurazione Pascal iniziale, non un custom `Sdk` nella prima fase.
6. **FPC eseguito come processo esterno** tramite API pubbliche IntelliJ.
7. **Stub indices** per dichiarazioni top-level e membri rilevanti.
8. **Case-insensitive key normalization** centralizzata.
9. **Read actions brevi** e nessuna I/O esterna sull'EDT.
10. **UI DSL v2** per tutte le schermate di configurazione.

## 4.4 Vincoli di threading

- Non eseguire FPC, `lazbuild`, scansioni del filesystem o parsing XML pesante sull'Event Dispatch Thread.
- Usare background tasks/coroutine supportata dalla piattaforma, con cancellazione.
- Le letture PSI devono rispettare read actions.
- Le modifiche PSI/documenti devono rispettare write actions e command processor.
- Prima di lanciare una build, salvare i documenti tramite API della piattaforma e non assumere che il salvataggio VFS sia immediatamente sincrono su disco.
- Non chiamare `runBlocking` sull'EDT.
- Ogni operazione lunga deve mostrare progress e accettare cancellazione.

## 4.5 Compatibilità API

Sono proibiti:

- reflection per accedere a API interne;
- classi in package `impl` senza documentazione pubblica che ne consenta l'uso;
- `@ApiStatus.Internal`;
- dipendenze da K1 Kotlin frontend;
- Kotlin UI DSL v1;
- override o implementazioni di interfacce non estendibili;
- copia di API da vecchie versioni di I-Pascal.

---

# 5. Struttura del repository

La struttura seguente è il layout **reale** del repository.

Un punto non ovvio: **non esiste `src/test/testData/`**. Nessun test usa file di fixture su disco —
tutte le fixture sono inline nel codice di test (`myFixture.configureByText`), e nessun test estende
`ParsingTestCase`. Vedi Appendice B prima di scrivere un test nuovo.

```text
object-pascal-intellij/
├── .github/
│   └── workflows/
│       ├── build.yml
│       └── compatibility.yml
├── corpus/                         # popolato da ./gradlew fetchCorpus, non versionato
├── docs/
│   ├── ARCHITECTURE.md
│   ├── GRAMMAR-COVERAGE.md
│   ├── GRAMMAR-DESIGN.md
│   ├── RESOLUTION.md
│   ├── SPEC.md                     # bootstrap e milestone 0–12 (ex §6–§19, §31–§32)
│   ├── STATUS.md
│   ├── TESTING.md
│   ├── VERIFICATION.md
│   └── decisions/
│       └── ADR-0001-native-psi-plugin.md
├── gradle/
│   └── wrapper/
│       ├── gradle-wrapper.jar
│       └── gradle-wrapper.properties
├── src/
│   ├── main/
│   │   ├── grammar/
│   │   │   ├── Pascal.bnf
│   │   │   └── Pascal.flex
│   │   ├── kotlin/
│   │   │   └── com/activemind/intellij/pascal/
│   │   │       ├── PascalBundle.kt
│   │   │       ├── lang/
│   │   │       ├── lexer/
│   │   │       ├── parser/
│   │   │       ├── psi/
│   │   │       ├── resolve/
│   │   │       ├── types/
│   │   │       ├── directives/
│   │   │       ├── stubs/
│   │   │       ├── index/
│   │   │       ├── editor/
│   │   │       ├── completion/
│   │   │       ├── documentation/
│   │   │       ├── navigation/
│   │   │       ├── refactoring/
│   │   │       ├── inspections/
│   │   │       ├── formatter/
│   │   │       ├── project/
│   │   │       ├── toolchain/
│   │   │       ├── run/
│   │   │       ├── lazarus/
│   │   │       └── util/
│   │   └── resources/
│   │       ├── META-INF/
│   │       │   ├── plugin.xml
│   │       │   ├── pluginIcon.svg          # icona del PLUGIN (Marketplace, lista plugin)
│   │       │   └── pluginIcon_dark.svg
│   │       ├── messages/
│   │       │   └── PascalBundle.properties
│   │       └── icons/
│   │           ├── pascal.svg              # icona del TIPO DI FILE, non del plugin
│   │           └── pascal_dark.svg
│   └── test/
│       └── kotlin/
│           └── com/activemind/intellij/pascal/   # fixture inline: nessun testData/
├── .editorconfig
├── .gitattributes
├── .gitignore
├── CHANGELOG.md
├── CLAUDE.md
├── LICENSE                         # Artistic License 2.0
├── README.md
├── ROADMAP.md
├── build.gradle.kts
├── gradle.properties
├── gradlew
├── gradlew.bat
└── settings.gradle.kts
```

## 5.1 Regole sui file generati

- `generateLexer` scrive per default sotto `build/generated/sources/grammarkit-lexer/java/main`.
- `generateParser` scrive per default sotto `build/generated/sources/grammarkit-parser/java/main`.
- I sorgenti generati **non devono essere versionati**: appartengono a `build/` e devono essere riproducibili dalla grammatica.
- Non correggere a mano classi generate.
- Ogni correzione va fatta in:
  - `Pascal.bnf`;
  - `Pascal.flex`;
  - mixin/utility Kotlin;
  - configurazione Gradle.
- La CI deve partire da checkout pulito, generare lexer/parser e compilare i risultati. Non usare un `git diff` sui file generati, perché non sono artefatti versionati.
- Le directory dei due generatori restano separate: non configurare un'unica root condivisa, così la pulizia di un task non può cancellare l'output dell'altro.
- Non inserire `build/`, `.gradle/`, `.intellijPlatform/`, sandbox IDE o cache FPC nel repository.

---

# 6–19. Bootstrap e milestone 0–12 → `docs/SPEC.md`

La configurazione iniziale del progetto e le dodici milestone, con i rispettivi criteri di
accettazione, sono in **`docs/SPEC.md`**. Sono state spostate perché descrivono in gran parte
lavoro già consegnato: tenerle qui costava circa 20k token in ogni sessione senza guidare alcuna
decisione corrente. Nessun contenuto è stato perso.

Resta in questo file ciò che vincola il lavoro di oggi: §0 protocollo, §0-bis errata, §2 baseline,
§4 architettura e threading, §5 struttura, §20–§30, appendici.

| In `docs/SPEC.md` | Contenuto | Stato |
|---|---|---|
| §6 | Bootstrap: Gradle, wrapper, descriptor, bundle | consegnato |
| §7 | Milestone 0 — ricognizione e fondazioni | consegnato |
| §8 | Milestone 1 — linguaggio, file type, lexer, highlighting | consegnato |
| §9 | Milestone 2 — parser Grammar-Kit e PSI | consegnato |
| §10 | Milestone 3 — esperienza editoriale | consegnato |
| §11 | Milestone 4 — named PSI, stub, indici | consegnato |
| §12 | Milestone 5 — scope, riferimenti, risoluzione | consegnato |
| §13 | Milestone 6 — completion, parameter info, documentazione | consegnato |
| §14 | Milestone 7 — Find Usages, Rename | consegnato |
| §15 | Milestone 8 — toolchain FPC, build, run | consegnato |
| §16 | Milestone 9 — import Lazarus read-only | consegnato |
| §17 | Milestone 10 — inspections e quick fix | consegnato |
| §18 | Milestone 11 — prestazioni e corpus | in corso |
| §19 | Milestone 12 — debugger | **non iniziata**; scope e rischi in `ROADMAP.md` |

**Riferimenti nel codice.** Circa 150 commenti Kotlin e righe di `build.gradle.kts` citano
`CLAUDE.md §6`–`§19`: quelle citazioni vanno lette come `docs/SPEC.md §6`–`§19`. La numerazione è
invariata, quindi non sono stati riscritti; non "correggerli" uno a uno.

Prima di riaprire una di queste sezioni: `CHANGELOG.md` dice cosa è stato rilasciato,
`ROADMAP.md` cosa resta.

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

- espressioni condizionali FPC;
- include;
- mode/target-dependent defines;
- cache per configuration.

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

---

# 21. Grammar coverage plan

Tenere `docs/GRAMMAR-COVERAGE.md` come matrice:

| Costrutto | Lexer | Parser | PSI | Resolve | Completion | Tests | Stato |
|---|---|---|---|---|---|---|---|
| program | sì | sì | sì | n/a | n/a | sì | done |
| unit | sì | sì | sì | sì | sì | sì | in progress |
| class helper | sì | sì | sì | no | no | parziale | planned |

## 21.1 Sequenza raccomandata

### Tranche A

- program/unit;
- uses;
- const/type/var;
- routines;
- begin/end;
- chiamate e riferimenti semplici.

### Tranche B

- class/record/interface;
- fields/methods/properties;
- inheritance;
- visibility.

### Tranche C

- control flow;
- exceptions;
- with;
- nested routines.

### Tranche D

- generics;
- helpers;
- operator overload;
- advanced directives.

### Tranche E

- asm;
- packages;
- exports;
- rare dialect extensions.

## 21.2 Criterio di “supportato”

Un costrutto è supportato soltanto se:

- tokenizza;
- parsa codice valido;
- recupera codice incompleto;
- produce PSI utile;
- ha test positivo e negativo;
- non rompe formatter;
- è indicato correttamente nella matrice.

---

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
src/test/testData/fpcDifferential/<case>/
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

Parsing su corpus reale (opt-in, scarica sorgenti esterni):

```bash
./gradlew fetchCorpus    # scarica il corpus secondo il manifest (URL, commit, licenza, checksum)
./gradlew corpusTest     # misura error element per 1000 righe; non fa parte di `test`
```

Su Windows eseguire task equivalenti con `gradlew.bat`.

---

# 23. Build, avvio sandbox, installazione e aggiornamento locale

## 23.1 Prerequisiti

Installare:

1. IntelliJ IDEA 2026.2.0.1;
2. JDK/JBR 25 per Gradle;
3. Plugin DevKit dall'IDE Marketplace;
4. opzionalmente Grammar-Kit nell'IDE per editing `.bnf/.flex`;
5. FPC 3.2.3 per test toolchain (3.2.2 accettabile: è la minima supportata);
6. Lazarus 4.8 per milestone Lazarus.

Verifica terminale:

```bash
java -version
./gradlew --version
fpc -iV
```

`./gradlew --version` deve indicare JVM 25 per il daemon/build.

## 23.2 Configurare IDEA

In IDEA:

```text
Settings
→ Build, Execution, Deployment
→ Build Tools
→ Gradle
→ Gradle JVM
→ JDK/JBR 25
```

Abilitare download dei sorgenti Gradle/IntelliJ quando disponibile, così Quick Documentation e navigazione sulle API della piattaforma funzionano.

## 23.3 Importare il progetto

```text
File → Open → selezionare la directory del repository
```

Attendere sync Gradle. Non creare un progetto Java separato.

Controllare:

- Gradle 9.5.0 wrapper;
- JVM 25;
- target IDEA risolto;
- sorgenti generati sotto `build/generated/sources/grammarkit-*` riconosciuti come source root dopo l'attivazione dei generatori nelle milestone lexer/parser.

## 23.4 Generare parser e lexer

Il wiring dei generatori è attivo: `compileKotlin` e `compileJava` dipendono da `generateLexer` e `generateParser`, quindi una build normale li esegue già. Lanciarli a mano serve solo per vedere subito il codice generato dopo una modifica a `Pascal.bnf`/`Pascal.flex`.

Linux/macOS:

```bash
./gradlew generateParser generateLexer
```

Windows:

```powershell
.\gradlew.bat generateParser generateLexer
```

Poi ricaricare Gradle se IDEA non vede subito i sorgenti generati.

## 23.5 Avviare la sandbox

```bash
./gradlew runIde
```

Questo apre una nuova istanza isolata dell'IDE target con il plugin installato.

La sandbox non è l'IDE principale. Con IntelliJ Platform Gradle Plugin 2.18.1 il contenitore predefinito è `.intellijPlatform/sandbox/`, con sottodirectory per progetto/modulo e versione IDE; non hardcodare il layout interno nel codice o nei test.

Per una sandbox pulita:

```bash
./gradlew cleanSandbox runIde
```

`cleanSandbox` è un task pubblico del plugin 2.18.1. Non cancellare manualmente directory della sandbox mentre l'IDE di sviluppo è in esecuzione.

## 23.6 Debug del plugin

Da IntelliJ IDEA:

1. aprire Gradle tool window;
2. individuare `runIde`;
3. eseguire in Debug;
4. impostare breakpoint nel codice Kotlin del plugin;
5. riprodurre nella sandbox.

Non fare debug del plugin dentro la stessa istanza che ospita il progetto senza sandbox.

## 23.7 Creare il pacchetto

```bash
./gradlew clean buildPlugin
```

Output atteso:

```text
build/distributions/object-pascal-intellij-0.1.0-SNAPSHOT.zip
```

Il nome esatto può derivare da project/plugin name e version. Non rinominare manualmente il contenuto dello ZIP.

## 23.8 Installare localmente in IDEA 2026.2.0.1

Nell'IDE di destinazione:

```text
Settings/Preferences
→ Plugins
→ icona a ingranaggio
→ Install Plugin from Disk…
→ selezionare lo ZIP in build/distributions
→ confermare
→ riavviare IDEA
```

Selezionare lo **ZIP**, non estrarlo.

Dopo il riavvio:

- verificare in `Settings → Plugins → Installed`;
- aprire un `.pas`;
- controllare log IDE per errori;
- eseguire smoke checklist della release.

## 23.9 Aggiornare una build locale

1. incrementare almeno la versione snapshot se IDEA non rileva correttamente il nuovo artifact;
2. eseguire `clean buildPlugin`;
3. usare di nuovo “Install Plugin from Disk…”;
4. accettare aggiornamento/reinstallazione;
5. riavviare;
6. verificare la versione installata.

## 23.10 Disinstallare

```text
Settings/Preferences
→ Plugins
→ Installed
→ Object Pascal
→ Uninstall
→ Restart
```

Le settings di progetto possono restare nei file `.idea`. La disinstallazione non deve cancellare sorgenti o configurazioni Lazarus.

## 23.11 Log

Nella sandbox o IDE:

```text
Help → Show Log in Explorer/Finder/Files
```

Cercare:

- plugin ID;
- exception;
- `PluginException`;
- `IndexNotReadyException`;
- slow operations;
- API violations.

Non chiedere agli utenti di condividere log con segreti senza redazione.

---

# 24. Verifica compatibilità e qualità

## 24.1 Task obbligatori prima di una release

```bash
./gradlew clean
./gradlew test
./gradlew verifyPluginProjectConfiguration
./gradlew verifyPluginStructure
./gradlew verifyPlugin
./gradlew buildPlugin
```

Eseguire inoltre `runIde` e installazione from disk.

## 24.2 Plugin Verifier

Configurare target primario `2026.2.0.1`.

Quando si decide di supportare una versione successiva:

- aggiungerla alla matrice;
- non abbassare `since-build` senza una build/test dedicati;
- non dichiarare compatibilità sulla sola base della compilazione;
- eseguire test manuale.

## 24.3 Inspections DevKit

Abilitare e trattare come bloccanti:

- uso internal API;
- extension registration errata;
- service/extension class non istanziabile;
- threading violations;
- plugin.xml problems;
- missing resource bundle keys;
- Kotlin stdlib packaging;
- obsolete API.

## 24.4 Source compatibility

Non importare classi di plugin non dichiarati come dependency. Se il codice usa una API Java-specifica, aggiungere e giustificare `com.intellij.java` oppure rimuovere la dipendenza.

## 24.5 UI

- UI DSL v2;
- testi in resource bundle;
- mnemonic/accessibilità;
- dark/light theme;
- niente colori hard-coded;
- niente finestre modali per operazioni lunghe;
- validazione chiara.

---

# 25. Continuous Integration

## 25.1 Workflow build suggerito

`.github/workflows/build.yml`:

```yaml
name: Build

on:
  push:
    branches: [main]
  pull_request:

permissions:
  contents: read

jobs:
  build:
    runs-on: ubuntu-latest

    steps:
      - name: Check out
        uses: actions/checkout@v7

      - name: Set up Java 25
        uses: actions/setup-java@v5
        with:
          distribution: temurin
          java-version: "25"

      - name: Set up Gradle
        uses: gradle/actions/setup-gradle@v6
        with:
          cache-provider: basic

      - name: Generate parser and lexer when both grammars exist
        shell: bash
        run: |
          if [[ -f src/main/grammar/Pascal.flex && -f src/main/grammar/Pascal.bnf ]]; then
            ./gradlew generateParser generateLexer
          else
            echo "Grammar generation not active in this milestone"
          fi

      # I file generati vivono sotto build/ e non sono versionati.
      # La compilazione/test successiva è la verifica di riproducibilità.
      - name: Test
        run: ./gradlew test

      - name: Verify configuration and structure
        run: >
          ./gradlew
          verifyPluginProjectConfiguration
          verifyPluginStructure
          verifyPlugin

      - name: Build plugin
        run: ./gradlew buildPlugin

      - name: Upload plugin ZIP
        uses: actions/upload-artifact@v7
        with:
          name: object-pascal-intellij
          path: build/distributions/*.zip
          if-no-files-found: error
```

Prima di usare action/tag, verificare che le major indicate siano correnti e consentite dalla policy del repository. Per supply-chain più rigorosa, pinning a commit SHA.

## 25.2 Job FPC opzionale

Aggiungere un job Linux che installa FPC da fonte affidabile o usa un'immagine controllata, poi:

```bash
FPC_EXECUTABLE="$(command -v fpc)" ./gradlew fpcIntegrationTest
```

Il job deve stampare `fpc -iV`.

## 25.3 Compatibility workflow

Programmare un workflow settimanale o manuale che:

- esegue Plugin Verifier;
- prova l'ultima patch 2026.2;
- eventualmente prova EAP successiva senza cambiare automaticamente metadata;
- apre issue, non commit automatici, in caso di incompatibilità.

## 25.4 Sicurezza CI

- permissions minime;
- nessun token in PR non fidate;
- niente publish su `pull_request`;
- artifact retention limitata;
- dependency review;
- secret scanning;
- firma/publishing soltanto in workflow separato protetto.

---

# 26. Packaging e pubblicazione futura

## 26.1 Prima della pubblicazione

Completare:

- nome definitivo;
- plugin ID definitivo;
- vendor/legal entity;
- licenza;
- privacy policy, se raccoglie dati;
- icone;
- descrizione Marketplace;
- screenshots;
- changelog;
- support URL;
- issue tracker;
- source URL;
- compatibility matrix;
- firma.

## 26.2 Telemetria

Default: **nessuna telemetria proprietaria**.

Qualunque telemetria futura richiede:

- opt-in chiaro;
- dati minimizzati;
- documentazione;
- privacy review;
- disattivazione;
- nessun codice sorgente o path sensibile inviato.

## 26.3 Signing

Non inserire certificati o password nel repository. Usare secret CI e task ufficiali.

## 26.4 Canali

Sequenza consigliata:

1. local;
2. internal;
3. alpha;
4. beta;
5. stable.

Non pubblicare stable finché parser/resolver possono corrompere refactoring.

---

# 27. Sicurezza

## 27.1 Process execution

- argomenti strutturati;
- nessuna shell interpolation;
- environment controllato;
- working directory validata;
- path canonicalizzato quando possibile;
- output size gestito;
- process cancellation;
- secret redaction.

## 27.2 XML

Per `.lpi/.lpk`:

- disabilitare DTD;
- disabilitare external entities;
- limitare risorse;
- non risolvere URL remoti;
- test XXE.

## 27.3 File system

- non scrivere fuori project/output senza conferma;
- non cancellare directory utente;
- non seguire symlink per cancellazioni ricorsive non sicure;
- preview per refactoring multi-file;
- atomic write dove possibile.

## 27.4 Plugin data

- nessun upload;
- nessuna esecuzione automatica di script del progetto all'apertura;
- FPC/lazbuild soltanto su azione utente o configurazione esplicita;
- non fidarsi di extra arguments importati da progetto senza mostrarli.

---

# 28. Troubleshooting operativo

## 28.1 “Java version unsupported”

Controllare:

```bash
./gradlew --version
```

Deve usare Java 25. Correggere Gradle JVM in IDEA o `JAVA_HOME`.

## 28.2 IDEA target non risolvibile

Eseguire:

```bash
./gradlew --refresh-dependencies help
```

Controllare:

- connettività;
- `defaultRepositories()`;
- versione `2026.2.0.1`;
- proxy;
- certificati;
- cache Gradle.

Non cambiare target a una versione diversa per “far passare” senza decisione.

## 28.3 Classi parser mancanti

Eseguire:

```bash
./gradlew generateParser generateLexer
```

Controllare:

- path `Pascal.bnf`;
- path `Pascal.flex`;
- le due directory generate `build/generated/sources/grammarkit-lexer/java/main` e `build/generated/sources/grammarkit-parser/java/main` sono registrate come source root;
- dipendenze task compile.

## 28.4 Plugin non caricato

Controllare:

- `idea.log`;
- plugin ID;
- `since-build=262`;
- `plugin.xml`;
- eccezioni static initializer;
- dependency missing;
- ZIP corretto.

## 28.5 “Internal API usage”

Sostituire con API pubblica. Non sopprimere globalmente. Se non esiste API pubblica:

- aprire ADR/issue;
- rimandare la feature;
- considerare un approccio diverso.

## 28.6 Lexer loop/crash

Ridurre input, aggiungere regression test e garantire che ogni regola consumi almeno un carattere o cambi stato.

## 28.7 Parser produce cascata errori

Aggiungere recovery soltanto attorno al costrutto minimo, con test validi e incompleti. Non usare un `recoverWhile` globale che nasconde errori reali.

## 28.8 Completion lenta

Profilare:

- scansioni PSI;
- query globali;
- caricamento stubs;
- I/O;
- inferenza ricorsiva;
- cache invalidation.

Non risolvere nascondendo tutti i risultati.

## 28.9 FPC non trova unit

Mostrare comando completo redatto e ordine dei `-Fu`. Verificare:

- working directory;
- unit path;
- case filename/unit;
- `fpc.cfg`;
- mode;
- build output stale.

## 28.10 Installazione ZIP rifiutata

Eseguire:

```bash
./gradlew verifyPluginStructure verifyPlugin buildPlugin
```

Controllare:

- ZIP non estratto;
- build target;
- plugin descriptor;
- firma, se richiesta dal contesto;
- versione duplicata.

---

# 29. Definition of Done

## 29.1 Per ogni PR

- scope limitato;
- test aggiunti/aggiornati;
- test mirati verdi;
- test suite verde;
- nessun warning nuovo non giustificato;
- nessuna API interna;
- docs aggiornate;
- diff generati revisionato;
- nessun secret;
- changelog se user-visible.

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
- project templates.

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

# 31–32. Sequenza di lavoro iniziale → `docs/SPEC.md`

I Task 1–5 (bootstrap, sandbox, file type, lexer, parser) e i prompt che li assegnavano sono in
`docs/SPEC.md` §31–§32, come riferimento storico. **Sono tutti consegnati: non sono istruzioni
correnti**, e in particolare il vincolo "non iniziare resolver, completion o FPC integration prima
che Task 5 sia stabile" è soddisfatto da tempo.

Per il lavoro di oggi: `ROADMAP.md` per cosa viene dopo, §0.2 per il protocollo da seguire su ogni
task, §22 per i comandi.

---

# 33. Decisioni da prendere prima della pubblicazione

Queste scelte non devono essere inventate da Claude Code.

**Decise** (2026-07-26 / 07-28, valori nell'intestazione):

1. nome definitivo → `Active Mind Object Pascal`;
2. plugin ID definitivo → `com.activemind.pascal`, **permanente dopo la pubblicazione**;
3. dominio/package definitivo → `com.activemind.intellij.pascal`;
4. licenza → Artistic License 2.0;
6. riuso materiali I-Pascal → **nessun riuso**, implementazione indipendente (§7.3 di `docs/SPEC.md`).

**Ancora aperte:**

5. repository pubblico o privato;
7. supporto Community/Ultimate dichiarato (dal 2026 le edizioni sono unificate: §0-bis punto 4);
8. sistema operativo primario;
9. compatibilità minima oltre 2026.2 — `until-build` è ancora non specificato e la matrice del
   Plugin Verifier contiene solo il target: decidere l'una o allargare l'altra prima di dichiarare
   compatibilità futura;
10. strategia Marketplace (upload iniziale, screenshot, categoria e tag restano manuali);
11. governance e maintainer;
12. telemetria, presumibilmente nessuna;
13. politica security disclosure.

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
| Debugger | enorme complessità | post-MVP |
| Refactoring corrompe codice | danno utente | preview, tests, rollout progressivo |
| Scope creep Delphi/Lazarus GUI | ritardi | non-obiettivi chiari |

---

# 35. Fonti ufficiali e documentazione tecnica

La baseline va verificata periodicamente sulle fonti ufficiali:

## IntelliJ Platform

- IntelliJ IDEA, versioni precedenti e build:
  - https://www.jetbrains.com/idea/download/other/
- IntelliJ Platform Plugin SDK:
  - https://plugins.jetbrains.com/docs/intellij/welcome.html
- Creazione progetto plugin:
  - https://plugins.jetbrains.com/docs/intellij/creating-plugin-project.html
- IntelliJ Platform Gradle Plugin 2.x:
  - https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
- Extension Gradle/plugin configuration:
  - https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-extension.html
- Tasks Gradle:
  - https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-tasks.html
- Grammar-Kit Gradle Plugin:
  - https://plugins.jetbrains.com/docs/intellij/tools-gradle-grammar-kit-plugin.html
- Custom language support:
  - https://plugins.jetbrains.com/docs/intellij/custom-language-support.html
- Lexer e parser:
  - https://plugins.jetbrains.com/docs/intellij/lexer-and-parser-definition.html
- PSI:
  - https://plugins.jetbrains.com/docs/intellij/psi.html
- References and Resolve:
  - https://plugins.jetbrains.com/docs/intellij/psi-references.html
- Code completion:
  - https://plugins.jetbrains.com/docs/intellij/code-completion.html
- Find Usages:
  - https://plugins.jetbrains.com/docs/intellij/find-usages.html
- Rename refactoring:
  - https://plugins.jetbrains.com/docs/intellij/rename-refactoring.html
- Testing:
  - https://plugins.jetbrains.com/docs/intellij/testing-plugins.html
- Kotlin support:
  - https://plugins.jetbrains.com/docs/intellij/using-kotlin.html
- UI DSL:
  - https://plugins.jetbrains.com/docs/intellij/kotlin-ui-dsl-version-2.html
- API changes 2026:
  - https://plugins.jetbrains.com/docs/intellij/api-changes-list-2026.html
- Notable API changes 2026:
  - https://plugins.jetbrains.com/docs/intellij/api-notable-list-2026.html
- Compatibility verification:
  - https://plugins.jetbrains.com/docs/intellij/verifying-plugin-compatibility.html
- Publishing:
  - https://plugins.jetbrains.com/docs/intellij/publishing-plugin.html
- Template ufficiale:
  - https://github.com/JetBrains/intellij-platform-plugin-template
- Grammar-Kit:
  - https://github.com/JetBrains/Grammar-Kit

## Kotlin e Gradle

- Kotlin releases:
  - https://kotlinlang.org/docs/releases.html
- Gradle releases:
  - https://gradle.org/releases/
- Gradle compatibility:
  - https://docs.gradle.org/current/userguide/compatibility.html

## Free Pascal e Lazarus

- Free Pascal:
  - https://www.freepascal.org/
- FPC documentation:
  - https://www.freepascal.org/docs.html
- FPC command-line options:
  - https://www.freepascal.org/docs-html/user/user.html
- Lazarus:
  - https://www.lazarus-ide.org/
- Lazarus documentation/wiki:
  - https://wiki.freepascal.org/Lazarus_Documentation

## Regola sulle fonti

Per decisioni sulle API IntelliJ usare prima documentazione JetBrains e sorgenti ufficiali. Per semantica Pascal usare prima documentazione FPC e test compilati con la toolchain target. Blog, forum e vecchi plugin possono suggerire casi, ma non sono autorità definitive.

---

# 36. Chiusura della specifica

Il risultato desiderato non è semplicemente “Pascal colorato dentro IDEA”. È un vero supporto linguistico nativo che trasformi IntelliJ IDEA in un ambiente Object Pascal moderno, mantenendo FPC e Lazarus interoperabili e indipendenti dall'IDE.

La strategia obbligatoria è:

```text
bootstrap riproducibile
→ lexer
→ parser tollerante
→ PSI
→ stubs/indices
→ resolve
→ navigation/completion
→ find usages/rename
→ FPC build/run
→ Lazarus import
→ inspections/performance
→ debugger, soltanto dopo
```

Qualunque proposta che salti parser/PSI/resolve per arrivare subito a completion o refactoring deve essere respinta, perché produrrebbe feature fragili e non verificabili.


# Appendice A — Registrazioni `plugin.xml` per milestone

Le registrazioni seguenti sono una mappa progettuale. Aggiungerle una alla volta soltanto quando la relativa classe esiste e ha test. Verificare sempre nomi e attributi dell'extension point sul target 2026.2.

## A.1 Milestone 1

```xml
<extensions defaultExtensionNs="com.intellij">
    <fileType
        name="Object Pascal"
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.lang.PascalFileType"
        fieldName="INSTANCE"
        extensions="pas;pp;p;lpr;dpr;dpk;inc"/>

    <lang.syntaxHighlighterFactory
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.editor.highlighting.PascalSyntaxHighlighterFactory"/>

    <colorSettingsPage
        implementation="com.activemind.intellij.pascal.editor.colors.PascalColorSettingsPage"/>
</extensions>
```

## A.2 Milestone 2

```xml
<extensions defaultExtensionNs="com.intellij">
    <lang.parserDefinition
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.parser.PascalParserDefinition"/>
</extensions>
```

## A.3 Milestone 3

```xml
<extensions defaultExtensionNs="com.intellij">
    <lang.commenter
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.editor.PascalCommenter"/>

    <lang.braceMatcher
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.editor.PascalBraceMatcher"/>

    <lang.foldingBuilder
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.editor.PascalFoldingBuilder"/>

    <lang.formatter
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.formatter.PascalFormattingModelBuilder"/>

    <langCodeStyleSettingsProvider
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.formatter.PascalLanguageCodeStyleSettingsProvider"/>

    <codeStyleSettingsProvider
        implementationClass="com.activemind.intellij.pascal.formatter.PascalCodeStyleSettingsProvider"/>

    <lang.structureViewFactory
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.navigation.PascalStructureViewFactory"/>
</extensions>
```

## A.4 Milestone 5–7

Le extension esatte per references spesso nascono direttamente da `PsiReference`/`PsiReferenceContributor`, mentre navigation e usages richiedono provider specifici.

```xml
<extensions defaultExtensionNs="com.intellij">
    <psi.referenceContributor
        language="Object Pascal"
        implementation="com.activemind.intellij.pascal.resolve.PascalReferenceContributor"/>

    <gotoSymbolContributor
        implementation="com.activemind.intellij.pascal.navigation.PascalGotoSymbolContributor"/>

    <lang.findUsagesProvider
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.refactoring.PascalFindUsagesProvider"/>

    <completion.contributor
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.completion.PascalCompletionContributor"/>

    <codeInsight.parameterInfo
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.completion.PascalParameterInfoHandler"/>
</extensions>
```

Per Quick Documentation usare l'extension/API moderna indicata dalla Documentation Target API 2026.2. Non registrare il vecchio `documentationProvider` senza prima verificarne lo stato.

## A.5 Milestone 8

```xml
<extensions defaultExtensionNs="com.intellij">
    <projectConfigurable
        id="com.activemind.intellij.pascal.toolchain"
        displayName="Free Pascal"
        parentId="tools"
        instance="com.activemind.intellij.pascal.toolchain.PascalToolchainConfigurable"/>

    <configurationType
        implementation="com.activemind.intellij.pascal.run.PascalRunConfigurationType"/>
</extensions>
```

Verificare il parent settings appropriato. Non scegliere `parentId` inesistente.

## A.6 Services

Preferire annotazioni/service API moderne quando documentate. Se si registra in XML:

```xml
<projectService
    serviceImplementation="com.activemind.intellij.pascal.project.PascalProjectService"/>
```

Un service:

- non deve fare lavoro pesante nel costruttore;
- non deve trattenere PSI;
- deve implementare `Disposable` solo quando necessario;
- deve usare coroutine scope del service secondo API pubblica;
- non deve essere un Kotlin `object`.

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

---

# Appendice C — Checklist manuale per ogni build candidata

## C.1 Installazione

- [ ] `buildPlugin` crea uno ZIP.
- [ ] Lo ZIP si installa da disk.
- [ ] IDEA richiede restart quando previsto.
- [ ] Il plugin appare fra gli installati.
- [ ] Versione e vendor sono corretti.
- [ ] Nessun errore di caricamento in `idea.log`.

## C.2 Editing

- [ ] `.pas`, `.pp`, `.lpr` riconosciuti.
- [ ] Highlighting su file valido.
- [ ] Nessun crash su file vuoto.
- [ ] Nessun crash su commento/stringa non chiusi.
- [ ] Structure View visibile.
- [ ] Formatter non altera semantica.
- [ ] Undo funziona.

## C.3 Semantica

- [ ] Go to Declaration locale.
- [ ] Go to Declaration cross-unit.
- [ ] Completion locale.
- [ ] Completion membro.
- [ ] Find Usages non include omonimi estranei.
- [ ] Rename con preview e undo.

## C.4 FPC

- [ ] Toolchain test positivo.
- [ ] Hello world compila.
- [ ] Programma con più unit compila.
- [ ] Errore è cliccabile.
- [ ] Run mostra output.
- [ ] Program args funzionano.
- [ ] Stop termina processo.
- [ ] Path con spazi funziona.

## C.5 Lazarus

- [ ] `.lpi` importato read-only.
- [ ] Main source corretto.
- [ ] Build mode corretto.
- [ ] Nessuna modifica XML.
- [ ] `lazbuild` eseguibile quando configurato.

## C.6 Compatibilità

- [ ] Plugin Verifier pulito sul target.
- [ ] Nessuna internal API.
- [ ] Nessun warning thread/EDT.
- [ ] Nessuna Kotlin stdlib duplicata.
- [ ] Nessun dato segreto nel pacchetto.

---

# Appendice D — Convenzioni di codice

## D.1 Kotlin

- stile ufficiale Kotlin;
- classi piccole;
- immutable data per default;
- no `!!` salvo invarianti dimostrate;
- sealed types per risultati semantici quando utile;
- `when` esaustivi;
- logging lazy;
- errori user-facing localizzati;
- exceptions per condizioni eccezionali, non normale resolve miss.

## D.2 Logging

```kotlin
private val LOG = logger<PascalProjectService>()
```

Livelli:

- debug: dettaglio diagnostico;
- info: lifecycle raro e utile;
- warn: degradazione recuperabile;
- error: bug/eccezione inattesa.

Non loggare ogni completion, token o resolve in produzione.

## D.3 Error handling

- parser: recuperare;
- resolver: `unresolved`/multi-result espliciti;
- toolchain: risultato con exit code e messaggio;
- UI: messaggio utile;
- test: non inghiottire exception.

## D.4 Nomi

- prefisso classi pubbliche: `Pascal`;
- package per responsabilità;
- niente abbreviazioni criptiche;
- evitare `Util` generici;
- `Fpc...` per componenti specifici del compilatore;
- `Lazarus...` per importer/tooling Lazarus.

## D.5 Commenti

Commentare:

- motivazioni;
- regole semantiche non ovvie;
- workaround con link issue;
- invarianti;
- threading.

Non commentare ciò che il codice esprime già.

---

# Appendice E — Criteri di revisione dell'AI

Una modifica prodotta dall'AI va respinta quando:

- aggiunge una classe non registrata/non usata;
- registra extension inesistenti;
- usa API copiate da versioni IntelliJ vecchie;
- dichiara una feature senza test;
- modifica manualmente i sorgenti sotto `build/generated/sources/grammarkit-*`;
- trasforma il resolver in scansione globale;
- usa regex per parsing strutturale;
- usa search/replace per Rename;
- lancia FPC sull'EDT;
- concatena una command line shell;
- include token/secret;
- abbassa test coverage per far passare;
- aggiunge `@Suppress("UnstableApiUsage")` in modo globale;
- imposta `until-build` arbitrario senza strategia;
- copia I-Pascal senza audit;
- aggiunge debugger prima del build/run stabile.

Una modifica può essere accettata quando:

- è piccola;
- deriva da una milestone;
- ha test;
- usa API pubbliche;
- conserva performance;
- documenta scelte;
- passa build e verifier;
- ha comportamento degradabile e sicuro.

---

# Appendice F — Comandi di riferimento rapidi

## Setup

```bash
./gradlew --version
./gradlew tasks
```

## Generazione

```bash
./gradlew generateParser generateLexer
```

## Test

```bash
./gradlew test
```

## Sandbox

```bash
./gradlew runIde
```

## Verifica

```bash
./gradlew \
  verifyPluginProjectConfiguration \
  verifyPluginStructure \
  verifyPlugin
```

## Pacchetto

```bash
./gradlew clean buildPlugin
```

## Suite completa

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

## FPC integration (opt-in)

```bash
FPC_EXECUTABLE=/usr/bin/fpc ./gradlew fpcIntegrationTest
```

## Corpus esterno (opt-in)

```bash
./gradlew fetchCorpus
./gradlew corpusTest
```

## Windows

Sostituire `./gradlew` con:

```powershell
.\gradlew.bat
```

e impostare le environment variables secondo PowerShell:

```powershell
$env:FPC_EXECUTABLE = "C:\lazarus\fpc\3.2.3\bin\x86_64-win64\fpc.exe"
.\gradlew.bat fpcIntegrationTest
```
