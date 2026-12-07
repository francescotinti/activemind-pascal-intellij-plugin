# Build, sandbox e installazione locale

Procedura completa, da `CLAUDE.md` §23 e Appendice F. I comandi essenziali sono anche in `CLAUDE.md`;
qui c'è il resto: prerequisiti, configurazione dell'IDE, debug del plugin, installazione da ZIP,
aggiornamento, disinstallazione e dove guardare i log.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

# 23. Build, avvio sandbox, installazione e aggiornamento locale

## 23.1 Prerequisiti

Installare:

1. IntelliJ IDEA 2026.2.0.1;
2. JDK/JBR 25 per Gradle;
3. Plugin DevKit dall'IDE Marketplace;
4. opzionalmente Grammar-Kit nell'IDE per editing `.bnf/.flex`;
5. FPC 3.2.3 per test toolchain (3.2.2 accettabile: è la minima supportata);
6. Lazarus 4.8 per milestone Lazarus;
7. GDB (18.1 in sviluppo; qualunque gdb con MI 3 e supporto Pascal), dalla 1.37.0: prerequisito del debugger
   (solo Linux x86_64) — `gdb` sul PATH oppure il campo *GDB executable* in Settings | Tools | Free Pascal — e
   dei test opt-in (`GDB_EXECUTABLE`);
8. opzionali, dalla 1.47.0 (ADR-0004): PasBuild (1.11.1 in sviluppo, **minima 1.10.0**) e Blaise (0.16.2 in
   sviluppo, **minima 0.16.0**) — binari di release dai rispettivi repository, non pacchetti di distribuzione;
   servono solo a chi li usa e ai test opt-in (`PASBUILD_EXECUTABLE`, `BLAISE_EXECUTABLE`).

Verifica terminale:

```bash
java -version
./gradlew --version
fpc -iV
gdb --version   # solo per il debugger e i test gdb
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
build/distributions/Active Mind Object Pascal-<pluginVersion>.zip   # nome da pluginName e pluginVersion in gradle.properties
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

## FPC, GDB, PasBuild e Blaise integration (opt-in)

```bash
FPC_EXECUTABLE=/usr/bin/fpc GDB_EXECUTABLE=/usr/bin/gdb PASBUILD_EXECUTABLE=<pasbuild> BLAISE_EXECUTABLE=<blaise> ./gradlew fpcIntegrationTest --rerun
# 32 test: 7 fpc + 6 gdb + 10 PasBuild + 9 Blaise; senza una variabile i suoi test vengono saltati, non falliscono
```

## Corpus esterno (opt-in)

```bash
./gradlew fetchCorpus
./gradlew corpusTest
PASCAL_CORPUS_COMPILER=blaise PASCAL_CORPUS_MAX_LINES=100000 PASCAL_CORPUS_DIR=<blaise> ./gradlew corpusTest   # dialetto Blaise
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

Il debugger e i test gdb sono solo Linux x86_64 (ADR-0003): su Windows `fpcIntegrationTest` esegue i soli
test fpc.
