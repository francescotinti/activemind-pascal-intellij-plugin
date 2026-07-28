# CLAUDE.md — Specifica di progetto

## Plugin Object Pascal nativo per IntelliJ IDEA 2026.2.0.1

**Stato del documento:** specifica iniziale vincolante  
**Data della baseline:** 26 luglio 2026  
**Target IDE verificato:** IntelliJ IDEA 2026.2.0.1, build `262.8665.337`  
**Nome provvisorio del progetto:** `object-pascal-intellij`  
**Nome visualizzato provvisorio:** `Object Pascal`  
**Plugin ID definitivo:** `com.activemind.pascal` (deciso 2026-07-26; NON può contenere `intellij`)  
**Package radice provvisorio:** `com.activemind.intellij.pascal`  
**Vendor provvisorio:** `Active Mind`  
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
   di dipendenza preferito (già usato in §6.3).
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
   - se la 3.2.4 finale esce prima della Milestone 8, rivalutare la baseline in una PR dedicata.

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
    - `CHANGELOG.md`;
    - `docs/STATUS.md`;
    - i test;
    - questa specifica, solo quando una decisione approvata la rende obsoleta;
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

La struttura seguente rappresenta il layout obiettivo. La directory `src/main/grammar/` e i relativi file vengono introdotti soltanto nei Task 4 e 5; non creare grammatiche fittizie nella milestone 0.

```text
object-pascal-intellij/
├── .github/
│   └── workflows/
│       ├── build.yml
│       └── compatibility.yml
├── .idea/
│   └── icon.svg
├── docs/
│   ├── ARCHITECTURE.md
│   ├── GRAMMAR-COVERAGE.md
│   ├── RESOLUTION.md
│   ├── STATUS.md
│   ├── TESTING.md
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
│   │       │   └── plugin.xml
│   │       ├── messages/
│   │       │   └── PascalBundle.properties
│   │       └── icons/
│   │           ├── pascal.svg
│   │           └── pascal_dark.svg
│   └── test/
│       ├── kotlin/
│       │   └── com/activemind/intellij/pascal/
│       └── testData/
│           ├── lexer/
│           ├── parser/
│           ├── parserErrors/
│           ├── formatter/
│           ├── resolve/
│           ├── completion/
│           ├── findUsages/
│           ├── rename/
│           ├── inspections/
│           ├── compilerOutput/
│           ├── projects/
│           └── lazarus/
├── .editorconfig
├── .gitignore
├── CHANGELOG.md
├── CLAUDE.md
├── LICENSE                         # solo dopo decisione esplicita
├── README.md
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

# 6. Bootstrap esatto del progetto

Questa sezione descrive la configurazione iniziale. Se una firma DSL è cambiata, Claude Code deve verificare la documentazione ufficiale del target e fare il minimo adattamento, annotandolo in `docs/STATUS.md`.

## 6.1 `settings.gradle.kts`

```kotlin
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.jetbrains.intellij.platform.gradle.extensions.intellijPlatform

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }

    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.4.10"
        id("org.jetbrains.intellij.platform") version "2.18.1"
        id("org.jetbrains.intellij.platform.grammarkit") version "2.18.1"
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("org.jetbrains.intellij.platform.settings") version "2.18.1"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        mavenCentral()

        intellijPlatform {
            defaultRepositories()
        }
    }
}

rootProject.name = "object-pascal-intellij"
```

## 6.2 `gradle.properties`

```properties
pluginGroup=com.activemind.intellij.pascal
pluginVersion=0.1.0-SNAPSHOT
pluginId=com.activemind.pascal
pluginName=Object Pascal
pluginVendor=Active Mind

platformVersion=2026.2.0.1
pluginSinceBuild=262

kotlin.stdlib.default.dependency=false

org.gradle.caching=true
org.gradle.configuration-cache=true
org.gradle.parallel=true
org.gradle.jvmargs=-Xmx3g -Dfile.encoding=UTF-8
```

Se un task del plugin JetBrains non è ancora configuration-cache compatible, non disabilitare globalmente il controllo senza prima:

1. riprodurre l'errore;
2. verificare l'issue upstream;
3. annotare l'eccezione;
4. limitare l'eventuale workaround al task interessato.

## 6.3 `build.gradle.kts`

```kotlin
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.intellij.platform.grammarkit")
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

val platformVersion = providers.gradleProperty("platformVersion")
val pluginId = providers.gradleProperty("pluginId")
val pluginName = providers.gradleProperty("pluginName")
val pluginVendor = providers.gradleProperty("pluginVendor")
val pluginSinceBuild = providers.gradleProperty("pluginSinceBuild")

dependencies {
    intellijPlatform {
        intellijIdea(platformVersion)
        testFramework(TestFrameworkType.Platform)
    }

    testImplementation("junit:junit:4.13.2")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

kotlin {
    jvmToolchain(25)

    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

intellijPlatform {
    pluginConfiguration {
        id = pluginId
        name = pluginName
        version = providers.gradleProperty("pluginVersion")

        ideaVersion {
            sinceBuild = pluginSinceBuild
            untilBuild = provider { null }
        }

        vendor {
            name = pluginVendor
        }
    }

    pluginVerification {
        ides {
            create(IntelliJPlatformType.IntellijIdea, platformVersion)
        }
    }
}

tasks {
    test {
        useJUnit()
    }
}
```

Questa è intenzionalmente la configurazione della **milestone 0**: il subplugin GrammarKit è disponibile, ma i task di generazione non sono ancora collegati alla compilazione. In questo modo il plugin vuoto può essere costruito prima che esistano `Pascal.flex` e `Pascal.bnf` validi.

### 6.3.1 Attivazione dei generatori nelle milestone lexer/parser

Quando Task 4 crea un file `Pascal.flex` valido e Task 5 crea un file `Pascal.bnf` valido, aggiungere al medesimo `build.gradle.kts`:

```kotlin
sourceSets {
    main {
        java {
            srcDir(tasks.generateLexer.flatMap { it.targetRootOutputDir })
            srcDir(tasks.generateParser.flatMap { it.targetRootOutputDir })
        }
    }
}

tasks {
    generateLexer {
        sourceFile.set(file("src/main/grammar/Pascal.flex"))
        packageName.set("com.activemind.intellij.pascal.lexer")
    }

    generateParser {
        sourceFile.set(file("src/main/grammar/Pascal.bnf"))
    }

    compileJava {
        dependsOn(generateLexer, generateParser)
    }

    compileKotlin {
        dependsOn(generateLexer, generateParser)
    }
}
```

Regole:

- usare `targetRootOutputDir`, non il legacy `targetOutputDir`;
- per dirigere l'output usare `targetRootOutputDir`; i veri attributi legacy da evitare sono `targetOutputDir` (lexer) e `targetFile`. NOTA (correzione verificata, `docs/VERIFICATION.md` §3): `pathToParser` e `pathToPsiRoot` NON sono legacy, sono attributi correnti;
- lasciare le root predefinite e separate sotto `build/generated/sources/`;
- dichiarare esplicitamente le dipendenze di `compileJava` e `compileKotlin` dai generatori;
- definire package, parser class e package PSI nel file `.flex` e negli attributi radice del `.bnf`;
- non collegare `generateLexer` a `generateParser`: i due task sono indipendenti;
- dopo l'attivazione, `./gradlew clean test buildPlugin` deve rigenerare tutto partendo da zero.

### Nota sulla DSL

Le proprietà `Provider<String>` sono preferite per configurazione lazy. Qualora una specifica overload del plugin `2.18.1` non accetti il provider in un punto, usare `.get()` solo in quel punto e documentare la ragione. Non convertire indiscriminatamente tutta la configurazione in valori eager.

## 6.4 Gradle Wrapper

Generare il wrapper con Gradle 9.5.0 e fissare il checksum ufficiale della distribuzione binaria:

```bash
gradle wrapper \
  --gradle-version 9.5.0 \
  --distribution-type bin \
  --gradle-distribution-sha256-sum 553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746
```

Il file `gradle/wrapper/gradle-wrapper.properties` deve contenere almeno valori equivalenti a:

```properties
distributionUrl=https\://services.gradle.org/distributions/gradle-9.5.0-bin.zip
distributionSha256Sum=553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746
```

Verificare inoltre che `gradle/wrapper/gradle-wrapper.jar` corrisponda al wrapper ufficiale Gradle 9.5.0. SHA-256 atteso:

```text
497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7
```

Linux/macOS:

```bash
sha256sum gradle/wrapper/gradle-wrapper.jar
```

PowerShell:

```powershell
(Get-FileHash gradle/wrapper/gradle-wrapper.jar -Algorithm SHA256).Hash.ToLower()
```

Se si aggiorna un wrapper esistente, eseguire di nuovo il task `wrapper` con il nuovo wrapper per aggiornare in modo coerente script e JAR, poi ricontrollare entrambi i checksum.

Versionare:

- `gradlew`;
- `gradlew.bat`;
- `gradle-wrapper.jar`;
- `gradle-wrapper.properties`.

## 6.5 `plugin.xml` minimo della milestone 0

```xml
<idea-plugin>
    <id>com.activemind.pascal</id>
    <name>Object Pascal</name>
    <vendor>Active Mind</vendor>

    <description><![CDATA[
        Native Object Pascal and Free Pascal language support
        for IntelliJ IDEA.
    ]]></description>

    <depends>com.intellij.modules.platform</depends>

    <resource-bundle>messages.PascalBundle</resource-bundle>
</idea-plugin>
```

Registrare le extension soltanto quando le classi esistono e sono testate. Non inserire nel file XML classi segnaposto.

## 6.6 Bundle messaggi

`src/main/resources/messages/PascalBundle.properties`:

```properties
plugin.name=Object Pascal
filetype.description=Object Pascal source file
settings.toolchain.title=Free Pascal
run.configuration.name=Free Pascal
```

`PascalBundle.kt`:

```kotlin
package com.activemind.intellij.pascal

import com.intellij.DynamicBundle
import org.jetbrains.annotations.PropertyKey

private const val BUNDLE = "messages.PascalBundle"

object PascalBundle : DynamicBundle(BUNDLE) {
    @JvmStatic
    fun message(
        @PropertyKey(resourceBundle = BUNDLE) key: String,
        vararg params: Any
    ): String = getMessage(key, *params)
}
```

Non usare `object` per classi istanziate dalla piattaforma tramite `plugin.xml`. `object` è ammesso per utility come il resource bundle.

## 6.7 `.gitignore`

```gitignore
.gradle/
.kotlin/
build/
out/
.idea/
!.idea/icon.svg
*.iml

sandbox/
run/
.intellijPlatform/

# FPC/Lazarus output
*.o
*.ppu
*.a
*.so
*.dll
*.dylib
*.exe
*.compiled
lib/
units/

# Local configuration
local.properties
.env
.env.*
```

Verificare prima di ignorare genericamente `lib/` o `units/`: se il repository usa queste directory per sorgenti o fixture, sostituire le regole con path più specifici.

## 6.8 Prima build attesa

Linux/macOS:

```bash
./gradlew --version
./gradlew clean
./gradlew tasks
./gradlew test
./gradlew verifyPluginProjectConfiguration
./gradlew verifyPluginStructure
./gradlew buildPlugin
```

Windows PowerShell:

```powershell
.\gradlew.bat --version
.\gradlew.bat clean
.\gradlew.bat tasks
.\gradlew.bat test
.\gradlew.bat verifyPluginProjectConfiguration
.\gradlew.bat verifyPluginStructure
.\gradlew.bat buildPlugin
```

Criterio di accettazione milestone 0:

- Gradle usa Java 25;
- la dipendenza IDEA `2026.2.0.1` viene risolta;
- `test` passa;
- `verifyPluginProjectConfiguration` passa senza errori bloccanti;
- `verifyPluginStructure` passa;
- `buildPlugin` produce uno ZIP sotto `build/distributions`;
- `runIde` apre una sandbox 2026.2.0.1 senza eccezioni del plugin.


# 7. Milestone 0 — Ricognizione e fondazioni

## 7.1 Obiettivo

Creare un repository riproducibile e dimostrare che un plugin vuoto può essere compilato, verificato, eseguito in sandbox e installato localmente su IntelliJ IDEA 2026.2.0.1.

## 7.2 Attività, nell'ordine

1. creare il repository;
2. aggiungere `CLAUDE.md`;
3. scegliere e documentare il nome provvisorio;
4. inserire la configurazione Gradle della sezione 6;
5. generare il wrapper 9.5.0;
6. creare il `plugin.xml` minimo;
7. creare un test smoke che carica il plugin;
8. eseguire `runIde`;
9. eseguire `buildPlugin`;
10. installare lo ZIP in una seconda istanza IDEA non usata come sandbox;
11. redigere:
    - `README.md`;
    - `docs/STATUS.md`;
    - `docs/ARCHITECTURE.md`;
    - ADR sulla scelta PSI nativa;
12. impostare la CI;
13. aggiungere controlli contro API interne.

## 7.3 Ricognizione I-Pascal

Il vecchio progetto I-Pascal può essere studiato per:

- inventario delle feature;
- corpus di casi sintattici;
- comprensione dei problemi storici;
- elenco delle estensioni Pascal;
- idea dei flussi utente.

Non copiare sorgenti, grammatica, test o asset fino a quando:

1. non è stata individuata una licenza applicabile;
2. non è stata registrata la provenienza;
3. non è stata approvata una strategia di riuso;
4. non sono stati preservati copyright e notice richiesti.

In assenza di una licenza esplicita, trattare il codice come **all rights reserved** e realizzare una nuova implementazione. È permesso osservare il comportamento pubblico, non copiare espressioni creative o codice.

## 7.4 Test milestone 0

Creare almeno:

- un `BasePlatformTestCase` che accerti che l'application service del plugin sia caricabile, se presente;
- un test che legga il plugin descriptor;
- una prova manuale documentata di avvio sandbox.

## 7.5 Deliverable

- repository compilabile;
- ZIP installabile;
- CI verde;
- nessuna feature linguistica ancora promessa;
- istruzioni di sviluppo eseguite da almeno una macchina pulita.

---

# 8. Milestone 1 — Linguaggio, tipo file, lexer e highlighting

## 8.1 Obiettivo

IDEA riconosce i sorgenti Object Pascal, assegna icona e linguaggio, tokenizza correttamente un sottoinsieme rappresentativo e applica highlighting senza crash.

## 8.2 Classi minime

Creare:

```text
lang/PascalLanguage.kt
lang/PascalFileType.kt
lang/PascalIcons.kt
lang/PascalTokenTypes.kt              # solo se necessario
lexer/PascalLexerAdapter.kt
editor/highlighting/PascalSyntaxHighlighter.kt
editor/highlighting/PascalSyntaxHighlighterFactory.kt
editor/colors/PascalColorSettingsPage.kt
editor/colors/PascalTextAttributes.kt
```

Esempio:

```kotlin
object PascalLanguage : Language("Object Pascal", true)

object PascalFileType : LanguageFileType(PascalLanguage) {
    override fun getName() = "Object Pascal"
    override fun getDescription() =
        PascalBundle.message("filetype.description")
    override fun getDefaultExtension() = "pas"
    override fun getIcon() = PascalIcons.FILE
}
```

Verificare la firma effettiva delle API 2026.2. Non usare costruttori deprecati.

## 8.3 File type registration

Registrare nel `plugin.xml` l'estensione pubblica appropriata:

```xml
<extensions defaultExtensionNs="com.intellij">
    <fileType
        name="Object Pascal"
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.lang.PascalFileType"
        fieldName="INSTANCE"
        extensions="pas;pp;p;lpr;dpr;dpk;inc"/>
</extensions>
```

La sintassi esatta dell'extension point deve essere verificata contro la documentazione 2026.2 e il Plugin DevKit. Se l'uso di `fieldName` non è appropriato per l'implementazione Kotlin scelta, registrare la factory/class nella forma pubblica supportata.

## 8.4 Lexer JFlex

Il lexer deve:

- essere deterministico;
- non lanciare eccezioni su input arbitrario;
- garantire avanzamento, evitando loop a lunghezza zero;
- trattare keyword case-insensitively;
- preservare offset esatti;
- separare compiler directives dai commenti;
- riconoscere stringhe non chiuse come token recuperabile;
- riconoscere commenti non chiusi fino a EOF;
- non interpretare la semantica delle direttive in questa fase.

Intestazione minima indicativa di `Pascal.flex`:

```jflex
package com.activemind.intellij.pascal.lexer;

import com.intellij.lexer.FlexLexer;
import com.intellij.psi.tree.IElementType;
import static com.activemind.intellij.pascal.psi.PascalTypes.*;

%%

%public
%class PascalLexer
%implements FlexLexer
%unicode
%function advance
%type IElementType
%eof{ return;
%eof}
```

I nomi dei token importati devono provenire dal modello condiviso con Grammar-Kit. Non creare due insiemi divergenti di token. Se durante Task 4 il parser non esiste ancora, usare una soluzione transitoria documentata che venga eliminata nel Task 5, senza duplicare permanentemente `PascalTypes`.

Categorie token iniziali:

- whitespace;
- identifier;
- keyword;
- integer/real literal;
- string literal;
- comment;
- compiler directive;
- operator;
- punctuation;
- bad character.

## 8.5 Keyword iniziali

Il test set deve includere almeno:

```text
and array as asm begin case class const constructor destructor
dispinterface div do downto else end except exports file finalization
finally for function generic goto if implementation in inherited
initialization inline interface is label library mod nil not object
of on operator or out packed procedure program property raise record
repeat resourcestring set shl shr specialize string then threadvar
to try type unit until uses var while with xor
```

La lista va poi completata per dialetto e modalità. Non trattare ogni parola possibile come keyword se FPC la consente come identificatore contestuale.

## 8.6 Highlighting

Definire attributi separati almeno per:

- keyword;
- identifier;
- number;
- string;
- line comment;
- block comment;
- compiler directive;
- operator;
- punctuation;
- bad character.

Non usare colori hard-coded. Mappare a `DefaultLanguageHighlighterColors` e rendere configurabili gli attributi.

## 8.7 Test

Creare:

1. lexer golden tests:
   - keyword con casing misto;
   - commenti;
   - direttive;
   - stringhe;
   - numeri;
   - input incompleto;
   - caratteri invalidi;
2. test di restart del lexer da offset non zero;
3. test file type per ogni estensione;
4. test highlighting su una unit e un program;
5. fuzz test limitato, deterministico, con seed fisso:
   - nessuna eccezione;
   - nessun loop;
   - offset monotoni.

## 8.8 Criteri di accettazione

- aprendo un `.pas`, IDEA riconosce “Object Pascal”;
- file icon visibile;
- tutte le fixture vengono tokenizzate;
- nessuna eccezione su stringhe/commenti incompleti;
- keyword riconosciute indipendentemente dal case;
- highlighting configurabile;
- `test`, `verifyPluginStructure` e `runIde` passano.

---

# 9. Milestone 2 — Parser Grammar-Kit e PSI di base

## 9.1 Obiettivo

Costruire un parser tollerante agli errori per program, unit e include, con PSI stabile e navigabile.

## 9.2 Strategia della grammatica

Non tentare subito la grammatica Object Pascal completa. Procedere a strati:

1. file root;
2. header program/unit/library/package;
3. sections;
4. declarations;
5. routine headers;
6. types;
7. statements;
8. expressions;
9. extensions FPC;
10. error recovery.

Ogni incremento deve aggiungere fixture positive e incomplete.

## 9.2.1 Attributi radice iniziali di `Pascal.bnf`

Il file BNF deve dichiarare esplicitamente almeno questi attributi, adattando soltanto i nomi se il package definitivo cambia:

```bnf
{
  parserClass="com.activemind.intellij.pascal.parser.PascalParser"
  parserUtilClass="com.intellij.lang.parser.GeneratedParserUtilBase"

  psiClassPrefix="Pascal"
  psiImplClassSuffix="Impl"
  psiPackage="com.activemind.intellij.pascal.psi"
  psiImplPackage="com.activemind.intellij.pascal.psi.impl"

  elementTypeHolderClass="com.activemind.intellij.pascal.psi.PascalTypes"
  elementTypeClass="com.activemind.intellij.pascal.psi.PascalElementType"
  tokenTypeClass="com.activemind.intellij.pascal.psi.PascalTokenType"
}
```

Il nome della regola root e l'attributo `extends` per mixin PSI devono essere aggiunti solo quando esistono le relative classi Kotlin. Dopo ogni modifica alla testata BNF eseguire una generazione pulita e compilare, perché errori nei package generati emergono spesso soltanto in `compileJava`.

## 9.3 File root

Il parser deve distinguere:

- `program`;
- `unit`;
- `library`;
- `package`;
- frammento include;
- file non ancora classificabile.

Esempi minimi:

```pascal
program Hello;

begin
  WriteLn('Hello');
end.
```

```pascal
unit MathUtils;

interface

function Add(A, B: Integer): Integer;

implementation

function Add(A, B: Integer): Integer;
begin
  Result := A + B;
end;

end.
```

## 9.4 PSI minimo

Generare o fornire interfacce PSI per:

```text
PascalFile
PascalProgramDecl
PascalUnitDecl
PascalLibraryDecl
PascalPackageDecl
PascalInterfaceSection
PascalImplementationSection
PascalInitializationSection
PascalFinalizationSection
PascalUsesClause
PascalUsesItem
PascalDeclarationSection
PascalConstDecl
PascalTypeDecl
PascalVarDecl
PascalRoutineDecl
PascalRoutineHeading
PascalParameterList
PascalParameter
PascalCompoundStatement
PascalStatement
PascalExpression
PascalReferenceExpression
PascalIdentifier
PascalTypeReference
PascalCompilerDirective
```

Non creare classi manuali duplicate di quelle generate. Usare mixin per comportamento aggiuntivo.

## 9.5 `PascalParserDefinition`

Implementare e registrare:

- lexer;
- parser;
- file node type;
- whitespace token set;
- comment token set;
- string literal token set;
- `createElement`;
- `createFile`;
- spacing requirement se necessario.

Registrazione indicativa:

```xml
<lang.parserDefinition
    language="Object Pascal"
    implementationClass="com.activemind.intellij.pascal.parser.PascalParserDefinition"/>
```

## 9.6 `PascalFile`

Deve:

- estendere `PsiFileBase`;
- usare `PascalLanguage`;
- restituire `PascalFileType`;
- fornire un nome descrittivo;
- non effettuare scansioni del progetto;
- non memorizzare dati derivabili dal PSI senza invalidazione.

## 9.7 Espressioni

Usare una strategia Grammar-Kit compatibile con precedenza e associatività. La tabella iniziale deve essere verificata con FPC, includendo:

- unary;
- multiplicative;
- additive;
- shifts;
- relational;
- boolean/logical;
- range dove applicabile;
- assignment come statement, non come espressione generale, salvo dialetto verificato;
- member access;
- indexing;
- call;
- dereference;
- address;
- typecast.

Evitare ricorsione sinistra diretta.

## 9.8 Error recovery

Requisiti:

- una dichiarazione rotta non deve cancellare tutto il PSI successivo;
- sincronizzare su:
  - `;`;
  - `begin`;
  - `end`;
  - `interface`;
  - `implementation`;
  - nuove section keyword;
- inserire pin/recoverWhile soltanto con test;
- evitare errori duplicati sullo stesso token;
- conservare nodi nominali anche quando manca parte della dichiarazione.

Fixture obbligatorie:

```pascal
function Add(A, B: Integer):
```

```pascal
type
  TPerson = class
    Name: string;
```

```pascal
begin
  Result :=
end;
```

```pascal
uses
  SysUtils,
  Classes
```

## 9.9 Test parser

Usare test PSI/golden con output ad albero. Coprire:

- program minimo;
- unit completa;
- unit senza implementation;
- routine annidata;
- class;
- record;
- uses;
- type aliases;
- statements;
- expressions;
- file troncato a ogni token significativo;
- direttive fra token;
- casing misto.

## 9.10 Criteri di accettazione

- tutte le fixture valide iniziali hanno zero error elements inattesi;
- ogni fixture incompleta produce PSI utile e un numero limitato di error elements;
- il parser non crasha su file vuoto o casuale;
- gli offset PSI corrispondono al testo;
- `PsiViewer` mostra una struttura coerente nella sandbox;
- rigenerare parser/lexer non produce diff inattesi.

---

# 10. Milestone 3 — Esperienza editoriale di base

## 10.1 Obiettivo

Rendere il plugin già usabile come editor Pascal moderno, anche prima della semantica completa.

## 10.2 Funzionalità

Implementare, in quest'ordine:

1. comment/uncomment;
2. brace matcher;
3. quote handler;
4. typed handler soltanto se necessario;
5. folding;
6. breadcrumbs;
7. Structure View;
8. formatter minimo;
9. code style settings;
10. commenter per line/block comments;
11. word selection;
12. spell checking exclusions per identificatori, se utile.

## 10.3 Commenter

Supportare:

- line comment: `//`;
- block comment preferito: `{ ... }`;
- block comment alternativo: `(* ... *)`.

Non trasformare compiler directives in commenti normali.

## 10.4 Brace matcher

Coppie:

- `(` / `)`;
- `[` / `]`;
- `begin` / `end`;
- `case` / `end`;
- `class` / `end`;
- `record` / `end`;
- `object` / `end`;
- `try` / `end`;
- `asm` / `end`;
- `repeat` / `until`.

Le coppie keyword richiedono parsing contestuale; non evidenziare ogni `end` contro il primo `begin`.

## 10.5 Folding

Piegare:

- interface/implementation;
- routine bodies;
- class/record/object declarations;
- compound statements sufficientemente lunghi;
- commenti multilinea;
- region directives, se riconosciute;
- uses list multilinea;
- initialization/finalization.

Non collassare automaticamente tutto all'apertura.

## 10.6 Structure View

Mostrare:

- program/unit/library/package;
- const;
- types;
- classes/records/interfaces;
- fields;
- properties;
- routines;
- routine annidate, opzionalmente;
- initialization/finalization.

Ordinamenti/filtri:

- ordine sorgente;
- alfabetico;
- per visibilità;
- nascondi membri inherited, quando la semantica sarà disponibile.

## 10.7 Formatter iniziale

Prima versione:

- whitespace attorno agli operatori;
- spazi dopo virgole;
- indentazione di declaration sections;
- indentazione `begin/end`;
- indentazione class/record;
- allineamento non aggressivo;
- preservazione di commenti e direttive.

Regola essenziale: il formatter non deve cambiare semantica, spostare direttive attraverso nodi o alterare contenuto delle stringhe.

## 10.8 Test formatter

Usare `doTest()` con file `.pas` before/after. Includere:

- nested begin/end;
- class;
- case;
- try/except/finally;
- direttive condizionali;
- commenti inline;
- generics;
- routine annidate.

Eseguire anche test di idempotenza:

```text
format(format(source)) == format(source)
```

## 10.9 Criteri di accettazione

- comment toggle corretto;
- pairing/folding non produce eccezioni;
- Structure View rispecchia le dichiarazioni;
- formatter idempotente sulle fixture;
- le direttive restano nella posizione logica originaria;
- nessuna feature richiede una build FPC.

---

# 11. Milestone 4 — Named PSI, stubs e indici

## 11.1 Obiettivo

Creare una base scalabile per navigazione e risoluzione senza scansionare tutti i file PSI.

## 11.2 Elementi nominali

Definire un contratto comune, per esempio:

```kotlin
interface PascalNamedElement : PsiNamedElement
```

Mixin e manipolatori devono implementare:

- `getName`;
- `setName`;
- `getNameIdentifier`;
- presentazione;
- icona;
- use scope quando necessario.

Elementi nominali minimi:

- unit/program/library/package;
- type;
- class/record/interface/object;
- routine;
- parameter;
- variable;
- constant;
- property;
- field;
- enum member;
- generic parameter;
- label.

## 11.3 Case-insensitivity

Creare una sola utility canonica:

```kotlin
fun String.toPascalKey(): String = lowercase(Locale.ROOT)
```

Vincoli:

- usare `Locale.ROOT`;
- non usare locale di sistema;
- conservare il casing originale per rendering e rename;
- usare la chiave normalizzata negli indici;
- i test devono includere Turkish locale e casing misto.

## 11.4 Stubs

Introdurre stubs quando il PSI base è stabile.

Candidati iniziali:

- unit;
- top-level type;
- top-level routine;
- class/interface/record;
- membri di tipo necessari alla completion/navigation;
- constant/variable pubblica;
- property.

Non creare stub per ogni statement/espressione.

Ogni stub type deve avere:

- external ID stabile;
- versione esplicita;
- serializzazione/deserializzazione;
- index contribution;
- test di round-trip.

Incrementare la stub version quando cambia il formato serializzato.

## 11.5 Indici

Indici iniziali:

```text
PascalUnitIndex
PascalTypeIndex
PascalRoutineIndex
PascalMemberIndex
PascalConstantIndex
```

Requisiti:

- chiavi case-insensitive;
- nessun accesso PSI non consentito durante indexing;
- nessuna risoluzione ricorsiva durante stub building;
- nessun dato dipendente da configurazione volatile dentro uno stub senza versioning;
- query limitate allo scope appropriato.

## 11.6 Dumb mode

Tutte le feature devono:

- funzionare in modo ridotto oppure disabilitarsi correttamente durante indicizzazione;
- non usare indici non disponibili in dumb mode;
- marcare i contributor `DumbAware` solo se davvero sicuri;
- evitare freeze o `IndexNotReadyException`.

## 11.7 Test

- serializzazione stub;
- rebuild index;
- due simboli con stesso nome e casing diverso;
- scope di modulo/progetto;
- file rinominato;
- file eliminato;
- indice invalidato dopo modifica;
- query durante dumb mode;
- performance su corpus sintetico di migliaia di unit.

## 11.8 Criteri di accettazione

- Go to Symbol può elencare almeno unit, tipi e routine;
- casing misto risolve nella stessa chiave;
- nessuna scansione completa di progetto nelle query ordinarie;
- indici ricostruibili da zero;
- Plugin Verifier senza uso di API interne.

---

# 12. Milestone 5 — Scope, riferimenti e risoluzione

## 12.1 Obiettivo

Implementare la semantica necessaria a Ctrl/Cmd+Click, Go to Declaration e base per completion, find usages e rename.

## 12.2 Regola di visibilità delle unit

Per una unit:

- le dichiarazioni nell'`interface` sono pubbliche;
- le dichiarazioni nell'`implementation` sono private alla unit;
- l'`implementation uses` non espone simboli ai consumer;
- l'`interface uses` contribuisce alle dipendenze pubbliche secondo le regole del linguaggio;
- initialization/finalization vedono la unit corrente e le dipendenze ammesse.

## 12.3 Ordine di risoluzione iniziale

Definire e testare una pipeline esplicita. Indicativamente:

1. simboli introdotti dal nodo più interno;
2. parametri e generic parameters;
3. variabili/const locali;
4. routine annidate;
5. membri del tipo corrente e inherited;
6. dichiarazioni della unit corrente;
7. aliases/import visibili;
8. unit in `uses`, rispettando interface/implementation;
9. builtins e `System`;
10. simboli esterni indicizzati nel project model.

L'ordine reale deve essere verificato con piccoli programmi FPC compilabili. Ogni comportamento ambiguo deve avere un test differenziale contro FPC.

## 12.4 Riferimenti da implementare

- nome di unit in `uses`;
- type reference;
- routine call;
- variable/constant reference;
- field/property/method access;
- inherited member;
- enum member;
- label/goto;
- generic specialization;
- helper member;
- ancestor type;
- interface implementation;
- getter/setter di property;
- `forward`/implementation pair;
- `external` reference soltanto come metadata, non risoluzione binaria iniziale.

## 12.5 Unit resolution

Supportare:

- filename case differences sulle piattaforme case-sensitive;
- unit names con punti;
- `UnitName in 'relative/path.pas'`;
- source roots;
- unit search paths;
- include paths separati;
- priorità dei path coerente con FPC;
- duplicati con diagnostica o scelta deterministica;
- esclusione di output/build directories.

Non scandire ricorsivamente ogni path a ogni richiesta. Creare snapshot/index del project model con invalidazione.

## 12.6 Overload resolution

Fase iniziale:

- raccogliere candidati con stesso nome;
- filtrare per arity;
- considerare default parameters;
- gestire named? Solo se il dialetto li supporta e viene verificato;
- distinguere procedure/function;
- considerare receiver/member;
- dare navigation multi-target quando non è possibile scegliere in sicurezza.

Fase avanzata:

- conversioni di tipo;
- generic inference;
- operator overload;
- helper;
- `var/out/const` compatibility;
- calling conventions.

Non scegliere arbitrariamente un overload quando la semantica è incerta.

## 12.7 Builtin symbols

Creare un provider esplicito e versionabile per:

- tipi primitivi;
- routine intrinseche;
- `System`;
- simboli dipendenti da target/mode.

Preferire dati derivati da una toolchain FPC configurata quando affidabili. In assenza di toolchain, fornire un set minimale documentato.

## 12.8 Tests

Fixture multi-file:

```text
main.lpr
mathutils.pas
models/person.pas
```

Casi:

- unit import;
- dichiarazione interface;
- simbolo solo implementation non accessibile;
- locale che oscura globale;
- parametro che oscura field;
- overload;
- inheritance;
- forward routine;
- class helper;
- generics;
- unit duplicata in due path;
- path `in`;
- casing misto;
- reference unresolved.

Usare marker `<caret>` e expected target.

## 12.9 Criteri di accettazione

- Ctrl/Cmd+Click funziona tra almeno program e unit;
- routine/variabili locali risolvono;
- membri base risolvono;
- simboli implementation privati non trapelano;
- riferimenti unresolved sono evidenziabili senza falso target;
- test differenziali essenziali compilano con FPC;
- nessuna risoluzione fa I/O sincrono sull'EDT.

---

# 13. Milestone 6 — Completion, parameter info, documentazione e highlighting semantico

## 13.1 Completion a livelli

### Livello 1 — Keyword e template

Suggerire keyword contestuali e live templates:

- unit skeleton;
- program skeleton;
- procedure/function;
- class;
- record;
- try/finally;
- try/except;
- case;
- for;
- property.

### Livello 2 — Scope locale

Suggerire:

- parametri;
- locali;
- routine annidate;
- simboli top-level della unit.

### Livello 3 — Imported symbols

Suggerire simboli pubblici delle unit in `uses`.

### Livello 4 — Member completion

Dopo `.` suggerire:

- fields;
- properties;
- methods;
- inherited members;
- helper members applicabili;
- enum/scoped enum members.

### Livello 5 — Type-aware completion

Usare expected type, receiver type, overload e generic context.

## 13.2 Requisiti completion

- ordinamento deterministico;
- preferenza per simboli locali;
- icona e tail text con unit/tipo;
- type text;
- insert handler corretto per `()` e parametri;
- non inserire parentesi in contesti dove FPC non le richiede o dove cambiano semantica;
- auto-import/aggiunta a `uses` soltanto in fase successiva e con preview;
- funzionamento ridotto durante dumb mode;
- response time misurabile.

## 13.3 Parameter Info

Mostrare:

- overload;
- nomi parametri;
- modalità `const/var/out`;
- tipo;
- default value;
- return type;
- generic parameters;
- parametro attivo.

Aggiornare mentre l'utente digita e gestire chiamate annidate.

## 13.4 Quick Documentation

Usare la Documentation Target API pubblica, non il vecchio provider deprecato.

Contenuto:

- firma;
- unit;
- visibilità;
- tipo/return type;
- overload;
- commento doc;
- percorso sorgente;
- link navigabili a tipi e dichiarazioni.

Supportare commenti documentali inizialmente come convenzione:

- `///`;
- blocchi riconosciuti dal progetto;
- eventuale PasDoc, in fase successiva.

Non eseguire FPC per ogni hover.

## 13.5 Semantic highlighting

Distinguere:

- unit;
- type/class/interface/record;
- routine;
- method;
- property;
- field;
- parameter;
- local variable;
- constant;
- enum member;
- generic parameter;
- unresolved symbol;
- deprecated symbol, se metadata disponibile.

Usare API pubbliche di semantic highlighting/annotator. Evitare lavoro costoso per ogni token.

## 13.6 Test

- completion basic e smart;
- no duplicate items;
- insertion result;
- member inheritance;
- parameter info overload;
- documentation HTML;
- semantic attributes;
- completion in file incompleto;
- completion con indici non pronti;
- benchmark su file grande.

## 13.7 Criteri di accettazione

- `TStringList.` o un tipo fixture mostra membri noti;
- scope locale prioritario;
- parameter info indica parametro attivo;
- Quick Documentation non blocca l'UI;
- highlighting semantico non cambia il testo;
- test completion deterministici.

---

# 14. Milestone 7 — Find Usages, Rename e refactoring sicuri

## 14.1 Obiettivo

Sfruttare riferimenti e indici per refactoring affidabili.

## 14.2 Find Usages

Configurare:

- `FindUsagesProvider`;
- type/name/descriptive name;
- scanner words;
- search scope;
- riferimenti case-insensitive.

Casi:

- type;
- routine;
- method;
- field/property;
- local/parameter;
- unit;
- enum member.

Non contare commenti/stringhe come usages semantici. “Find in comments and strings” deve essere un'opzione separata della piattaforma.

## 14.3 Rename

Implementare gradualmente:

1. local variable;
2. parameter;
3. top-level routine;
4. type;
5. field/property/method;
6. unit e file coordinati;
7. property accessor;
8. overload set, solo con scelta esplicita.

Requisiti:

- preservare o applicare il casing del nuovo nome in modo coerente;
- validare identificatore Pascal;
- rilevare collisioni;
- mostrare conflitti;
- aggiornare riferimenti semantici, non semplice search/replace;
- per rename unit, coordinare declaration, uses e filename in una sola command;
- supportare undo.

## 14.4 Refactoring successivi

Dopo Rename stabile:

- Safe Delete;
- Optimize Uses;
- Add missing unit to uses;
- Move declaration;
- Change Signature;
- Introduce Variable;
- Extract Routine;
- Implement Methods;
- Override Methods;
- Generate property/accessors.

Ognuno richiede specifica e test separati. Non implementarli incidentalmente.

## 14.5 Test

- rename con casing misto;
- collisione locale;
- collisione inherited;
- unit rename;
- forward declaration + body;
- overload;
- commenti non modificati di default;
- undo;
- read-only file;
- invalid identifier;
- usages in include.

## 14.6 Criteri di accettazione

- Rename locale e cross-unit è semantico;
- conflitti bloccano o avvisano;
- undo ripristina tutto;
- Find Usages non include omonimi non risolti;
- nessun file estraneo al project scope viene modificato.

---

# 15. Milestone 8 — Configurazione Free Pascal, build ed esecuzione

## 15.1 Obiettivo

Configurare una toolchain FPC, compilare un programma principale, visualizzare errori cliccabili ed eseguire il binario in console.

## 15.2 Modello di configurazione

Prima implementazione: settings di progetto persistenti.

Campi:

- path eseguibile `fpc`;
- versione rilevata;
- target OS;
- target CPU;
- path `fpc.cfg` opzionale;
- main source;
- working directory;
- mode;
- defines;
- unit paths;
- include paths;
- library paths;
- output unit directory;
- output executable directory;
- extra arguments;
- environment variables;
- inherit parent environment;
- charset output, se necessario;
- selected build profile.

Persistenza suggerita:

```text
.idea/pascal.xml
```

Non salvare:

- password;
- token;
- variabili segrete;
- path temporanei della sandbox;
- output rilevabile che diventa stale.

## 15.3 Toolchain detection

Ricerca esplicita e controllata:

- path impostato dall'utente;
- `PATH`;
- directory tipiche OS;
- installazione Lazarus selezionata;
- Homebrew/MacPorts, se rilevabile senza scansioni invasive.

Comandi di probing da verificare con FPC 3.2.3 (e con 3.2.2, versione minima supportata):

```bash
fpc -iV
fpc -iTP
fpc -iTO
```

Acquisire:

- exit code;
- stdout;
- stderr;
- timeout;
- versione;
- CPU;
- OS.

Non accettare una toolchain se:

- il file non è eseguibile;
- il processo va in timeout;
- la versione non è parsabile;
- l'utente cancella il test.

## 15.4 UI settings

Usare:

- `Configurable`;
- UI DSL v2;
- file chooser;
- pulsante “Test toolchain”;
- messaggi non modali;
- validazione asincrona per processi esterni.

La schermata deve mostrare:

```text
Free Pascal executable: [...]
Detected version: 3.2.3
Target CPU: x86_64
Target OS: darwin/linux/win64
Status: Valid
```

## 15.5 Costruzione comando

Mappatura iniziale:

- `-Fu<path>` unit search path;
- `-Fi<path>` include path;
- `-Fl<path>` library path;
- `-FU<path>` unit output directory;
- `-FE<path>` executable output directory;
- define secondo sintassi FPC verificata;
- mode secondo opzione/directive verificata;
- target OS/CPU secondo toolchain installata;
- extra arguments in coda, con escaping sicuro.

Requisiti:

- usare `GeneralCommandLine` o API pubblica equivalente;
- passare argomenti come lista, non concatenare una shell string;
- normalizzare path;
- evitare command injection;
- non invocare shell salvo necessità esplicita;
- loggare il comando con secret redaction;
- lavorare correttamente con spazi nei path;
- salvare tutti i documenti rilevanti prima della build;
- non assumere che l'ordine dei path sia irrilevante.

## 15.6 Main source

Strategie:

1. selezione manuale nella Run Configuration;
2. rilevazione di `.lpr`, `.dpr` o `program`;
3. importazione da `.lpi`;
4. più configurazioni per più entry point.

Non compilare automaticamente una unit come eseguibile.

## 15.7 Run Configuration

Classi indicative:

```text
run/PascalRunConfigurationType.kt
run/PascalRunConfigurationFactory.kt
run/PascalRunConfiguration.kt
run/PascalRunConfigurationOptions.kt
run/PascalRunSettingsEditor.kt
run/PascalCommandLineState.kt
run/PascalProgramRunner.kt              # solo se necessario
```

Campi per configurazione:

- name;
- main source;
- build before run;
- executable override;
- program arguments;
- working directory;
- environment;
- build profile;
- terminal emulation, se supportata.

Flusso:

```text
Save documents
→ validate settings
→ create output directories
→ run FPC
→ parse diagnostics
→ if exit 0, locate executable
→ execute with args/environment
→ attach console/process handler
```

## 15.8 Diagnostica FPC

Creare un parser testabile per output come:

```text
path/file.pas(18,12) Error: Identifier not found "Somma"
path/file.pas(22,4) Warning: ...
path/file.pas(30,1) Fatal: ...
```

Non assumere un solo locale o un solo formato senza test.

Modello interno:

```kotlin
data class PascalCompilerMessage(
    val severity: Severity,
    val file: Path?,
    val line: Int?,
    val column: Int?,
    val message: String,
    val rawLine: String
)
```

Severità:

- hint;
- note;
- warning;
- error;
- fatal;
- info;
- unknown.

Integrare con console filter e/o build view per navigazione cliccabile.

## 15.9 Cancellazione e timeout

- Stop IDE deve terminare il processo;
- distruggere process tree quando supportato;
- non lasciare processi `fpc` orfani;
- probing con timeout breve configurabile;
- build ordinaria senza timeout arbitrario, ma cancellabile.

## 15.10 Test

Unit test senza FPC:

- command builder;
- escaping/path;
- output parser;
- severity;
- settings serialization;
- validation;
- executable path derivation.

Integration test con FPC, opt-in:

```text
FPC_EXECUTABLE=/path/to/fpc
```

Casi:

- hello world;
- program + due unit;
- errore compilazione;
- warning;
- path con spazi;
- `-Fu`, `-FU`, `-FE`;
- args runtime;
- cancellation.

## 15.11 Criteri di accettazione

- toolchain validabile;
- main program + unit compilabili;
- errore FPC cliccabile;
- eseguibile avviabile nella console IDEA;
- Stop termina il processo;
- build non blocca EDT;
- comando riproducibile da terminale.

---

# 16. Milestone 9 — Importazione e interoperabilità Lazarus

## 16.1 Obiettivo

Aprire un progetto Lazarus senza distruggerne i file, ricavando configurazioni utili a parsing, risoluzione e build.

## 16.2 File iniziali

- `.lpi`: progetto;
- `.lpk`: package;
- `.lpr`: main source;
- eventuali config XML collegate.

`.lfm` resta fuori dal supporto semantico iniziale, ma deve essere preservato e mostrato come file di testo/XML appropriato senza corruzione.

## 16.3 Importatore read-only

Prima release:

- parser XML sicuro;
- nessuna external entity;
- nessuna scrittura;
- lettura di:
  - title;
  - main unit;
  - unit/include/library paths;
  - defines;
  - build modes;
  - target file;
  - target OS/CPU;
  - custom compiler options;
  - package dependencies;
  - working directory dove presente.

Non affidarsi agli indici numerici delle unit senza validazione.

## 16.4 Path macros

Gestire macro note Lazarus soltanto dopo averle inventariate e testate. Per macro sconosciute:

- conservarle;
- mostrare un warning;
- non espanderle in modo inventato;
- permettere override.

## 16.5 Build con `lazbuild`

Run configuration alternativa:

```bash
lazbuild project.lpi --build-mode=Release
```

La sintassi deve essere verificata sulla versione Lazarus configurata.

Campi:

- path `lazbuild`;
- `.lpi`;
- build mode;
- target;
- extra args;
- environment.

## 16.6 Sincronizzazione

Eventi che invalidano il project model:

- modifica `.lpi/.lpk`;
- cambio toolchain;
- cambio build mode;
- cambio macro/environment;
- aggiunta/rimozione source root.

La sincronizzazione deve:

- essere cancellabile;
- non modificare file;
- mostrare errori chiari;
- non cancellare configurazioni manuali senza conferma.

## 16.7 Scrittura futura

La modifica dei file Lazarus è proibita finché non esistono:

- schema/version compatibility;
- round-trip tests;
- backup;
- preview diff;
- gestione commenti/ordine/unknown fields;
- approvazione esplicita della milestone.

## 16.8 Test

Fixture `.lpi/.lpk` di versioni rappresentative:

- un program;
- più build mode;
- package dependencies;
- path macro;
- path con spazi;
- XML incompleto;
- campo sconosciuto;
- XXE payload da rifiutare;
- progetto spostato di directory.

## 16.9 Criteri di accettazione

- import read-only;
- main source individuato;
- unit path influenza resolution;
- build mode selezionabile;
- `lazbuild` avviabile;
- nessuna modifica ai file Lazarus;
- parser XML sicuro.

---

# 17. Milestone 10 — Inspections e quick fixes

## 17.1 Ordine di implementazione

Iniziare da controlli ad alta confidenza:

1. riferimento non risolto;
2. unit in `uses` duplicata;
3. unit/file name mismatch;
4. dichiarazione `forward` senza implementation;
5. implementation senza declaration corrispondente quando richiesta;
6. simbolo locale inutilizzato;
7. parametro inutilizzato;
8. unit importata ma inutilizzata;
9. codice irraggiungibile semplice;
10. result potenzialmente non assegnato, soltanto con analisi affidabile.

## 17.2 Regole

- ogni inspection deve avere falsi positivi bassi;
- inspection disabilitabile;
- severity ragionevole;
- quick fix soltanto se semantica preservata;
- supportare preview del quick fix;
- non eseguire FPC per ogni inspection;
- non duplicare inutilmente un errore già mostrato dal parser;
- considerare direttive condizionali e target.

## 17.3 Quick fixes iniziali

- remove duplicate uses item;
- add missing semicolon, quando non ambiguo;
- create local variable, solo in contesti chiari;
- import unit/add to uses, dopo resolver stabile;
- implement routine body;
- remove unused uses;
- rename unit/file per allineamento, con preview.

## 17.4 Test

Per ogni inspection:

- caso positivo;
- caso negativo;
- direttiva condizionale;
- file incompleto;
- quick-fix preview;
- risultato dopo fix;
- idempotenza;
- undo.

## 17.5 Criteri di accettazione

- niente inspection “sempre accesa” con rumore elevato;
- quick fix modificano solo il minimo necessario;
- test negativi rappresentativi;
- analisi reattiva senza freeze.

---

# 18. Milestone 11 — Prestazioni, robustezza e grandi progetti

## 18.1 Obiettivo

Rendere il plugin sostenibile su codebase reali, incluse Lazarus/FPC o progetti con migliaia di unit.

## 18.2 Budget prestazionali iniziali

Da misurare, non da presumere:

- digitazione ordinaria senza pause visibili;
- lexer/parser lineari rispetto alla dimensione del file;
- completion locale tipica sotto 200 ms su macchina di riferimento;
- navigation da indice sotto 100 ms dopo indexing;
- nessuna read action lunga oltre i limiti segnalati dalla piattaforma;
- memoria senza crescita non limitata dopo modifiche ripetute.

I numeri sono target iniziali e devono essere accompagnati da hardware/corpus.

## 18.3 Profiler e strumenti

Usare:

- IntelliJ internal performance tools disponibili pubblicamente;
- YourKit/JFR quando appropriato;
- coroutine/thread dump;
- indexing diagnostics;
- Plugin Verifier;
- test con `runIde` e corpus grande.

## 18.4 Cache

Regole:

- preferire `CachedValuesManager`;
- dipendenze di invalidazione corrette;
- non conservare PSI in service application/project a lungo termine;
- usare smart pointers quando necessario;
- nessuna cache globale di `VirtualFile` senza invalidazione;
- limitare cache per toolchain/path.

## 18.5 Corpus

Creare una suite separata, non necessariamente inclusa integralmente nel repository, con:

- FPC RTL/FCL, rispettando licenza;
- Lazarus/LCL, rispettando licenza;
- piccoli progetti Free Pascal;
- corpus sintetico;
- casi da issue, ridotti e anonimizzati.

Ogni corpus esterno deve avere manifest con:

- URL;
- commit;
- licenza;
- checksum;
- scopo del test.

## 18.6 Criteri di accettazione

- nessun freeze riproducibile nei flussi principali;
- nessun memory leak noto nei test di apertura/chiusura progetto;
- indexing cancellabile;
- completion degrada in modo controllato;
- benchmark registrati in `docs/STATUS.md`.

---

# 19. Milestone 12 — Debugger, post-MVP

## 19.1 Obiettivo

Integrare eseguibili FPC compilati con simboli di debug nell'XDebugger di IntelliJ tramite GDB o LLDB.

## 19.2 Vincolo

Non iniziare questa milestone prima che:

- build/run siano stabili;
- source mapping sia affidabile;
- toolchain config sia consolidata;
- API XDebugger pubbliche siano state studiate sul target;
- sia definita una matrice OS/debugger.

## 19.3 Scope progressivo

1. launch debugger;
2. breakpoint su file/riga;
3. continue/stop;
4. step over;
5. step into/out;
6. call stack;
7. locals;
8. watches;
9. expression evaluator;
10. pretty printers per tipi Pascal.

## 19.4 Matrice iniziale suggerita

- Linux x86_64 + GDB;
- macOS ARM64/x86_64 + LLDB, solo dopo verifica FPC;
- Windows x86_64 + GDB distribuito con Lazarus, dopo Linux.

## 19.5 Rischi

- nomi mangled FPC;
- debug info DWARF;
- mapping tipi;
- property/getter;
- stringhe Pascal;
- managed types;
- target architecture;
- differenze GDB/LLDB;
- sandbox e permissions macOS.

## 19.6 Criteri di accettazione iniziali

- breakpoint raggiunto in hello world;
- step e stack corretti;
- variabile locale scalare visibile;
- stop pulito;
- nessun processo orfano.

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

Questi comandi diventano obbligatori da Task 5, quando entrambi i file di grammatica sono validi e il wiring della sezione 6.3.1 è attivo. Nella milestone 0 non vanno eseguiti.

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

# 31. Prima sequenza di lavoro da assegnare a Claude Code

Claude Code deve iniziare con questi task, senza saltare avanti.

## Task 1 — Bootstrap

1. creare struttura minima;
2. aggiungere Gradle files;
3. generare wrapper;
4. aggiungere plugin descriptor;
5. aggiungere bundle;
6. eseguire build;
7. correggere solo incompatibilità reali;
8. documentare output.

Comandi finali:

```bash
./gradlew --version
./gradlew clean test
./gradlew verifyPluginProjectConfiguration
./gradlew verifyPluginStructure
./gradlew buildPlugin
```

## Task 2 — Sandbox

1. `./gradlew runIde`;
2. verificare target 2026.2.0.1;
3. controllare plugin installed;
4. chiudere sandbox;
5. allegare log essenziale in `docs/STATUS.md`.

## Task 3 — File type

1. `PascalLanguage`;
2. `PascalFileType`;
3. icona;
4. extensions;
5. test;
6. smoke in sandbox.

## Task 4 — Lexer minimo

1. creare `.flex` valido e configurare `generateLexer` come nella sezione 6.3.1;
2. keyword/identifier/whitespace/comment/string/number/operator;
3. adapter;
4. golden tests;
5. malformed input tests.

## Task 5 — Parser minimo

1. creare `.bnf` valido, configurare `generateParser` e completare il wiring della sezione 6.3.1;
2. program/unit;
3. uses;
4. declarations base;
5. begin/end;
6. parser definition;
7. PSI tests;
8. error recovery.

Non iniziare resolver, completion o FPC integration prima che Task 5 sia stabile.

---

# 32. Prompt operativo iniziale per Claude Code

Usare questo prompt nel repository:

> Leggi integralmente `CLAUDE.md`. Esegui soltanto il Task 1 della sezione 31. Prima ispeziona il repository e riporta eventuali conflitti con la specifica. Configura il progetto per IntelliJ IDEA 2026.2.0.1, Java 25, Gradle Wrapper 9.5.0, Kotlin 2.4.10, IntelliJ Platform Gradle Plugin 2.18.1 e IntelliJ Platform GrammarKit subplugin 2.18.1. Non implementare ancora supporto Pascal. Non usare API interne. Esegui tutti i comandi di accettazione del Task 1, correggi gli errori riproducibili e aggiorna `docs/STATUS.md` con comandi, risultati e scostamenti. Non dichiarare successo senza uno ZIP prodotto in `build/distributions`.

Prompt per Task 2:

> Leggi `CLAUDE.md` e `docs/STATUS.md`. Esegui soltanto il Task 2 della sezione 31. Avvia `runIde` sul target esatto 2026.2.0.1, verifica che il plugin venga caricato senza eccezioni e documenta il risultato. Non aggiungere feature linguistiche.

Prompt per Task 3:

> Leggi `CLAUDE.md` e implementa soltanto il Task 3 della sezione 31. Aggiungi linguaggio, file type, icona, registrazione e test per `.pas`, `.pp`, `.p`, `.lpr`, `.dpr`, `.dpk`, `.inc`. Usa soltanto API pubbliche 2026.2 e fai passare test, verifiche e sandbox smoke test.

---

# 33. Decisioni da prendere prima della pubblicazione

Queste scelte non devono essere inventate da Claude Code:

1. nome definitivo;
2. plugin ID definitivo;
3. dominio/package definitivo;
4. licenza;
5. repository pubblico o privato;
6. riuso o meno di materiali I-Pascal;
7. supporto Community/Ultimate dichiarato;
8. sistema operativo primario;
9. compatibilità minima oltre 2026.2;
10. strategia Marketplace;
11. governance e maintainer;
12. telemetria, presumibilmente nessuna;
13. politica security disclosure.

Fino a decisione, usare i valori provvisori di questo documento.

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

# Appendice B — Scheletro iniziale di test

## B.1 Test parser

```kotlin
package com.activemind.intellij.pascal.parser

import com.intellij.testFramework.ParsingTestCase

class PascalParserTest : ParsingTestCase(
    "parser",
    "pas",
    PascalParserDefinition()
) {
    override fun getTestDataPath(): String =
        "src/test/testData"

    fun testMinimalProgram() {
        doTest(true)
    }

    fun testMinimalUnit() {
        doTest(true)
    }
}
```

Adattare superclass e path al framework 2026.2. Il test deve essere eseguito realmente; non mantenere esempi che non compilano.

## B.2 Test completion

```kotlin
class PascalCompletionTest : BasePlatformTestCase() {
    override fun getTestDataPath(): String =
        "src/test/testData/completion"

    fun testLocalVariable() {
        myFixture.configureByFile("localVariable.pas")
        val items = myFixture.completeBasic()
        assertNotNull(items)
        assertTrue(items.map { it.lookupString }.contains("Total"))
    }
}
```

## B.3 Test resolve

Una utility di test deve:

1. caricare tutti i file della fixture;
2. trovare `<caret>`;
3. ottenere il riferimento PSI;
4. risolverlo;
5. confrontare file e offset con target atteso.

Non verificare soltanto il testo del nome.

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

## FPC integration, quando disponibile

```bash
FPC_EXECUTABLE=/usr/bin/fpc ./gradlew fpcIntegrationTest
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
