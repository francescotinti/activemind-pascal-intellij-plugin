# Verifica, CI e pubblicazione

Da `CLAUDE.md` §24, §25, §26 e Appendice C. I gate obbligatori prima di una release sono riassunti in
`CLAUDE.md`; qui c'è la procedura, la configurazione della CI e la checklist manuale per ogni build
candidata.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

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

Con la RTL vera e i tool installati (il gate reale di ogni release dalla 1.37.0):

```bash
FPC_SOURCE_DIR=/usr/share/fpcsrc ./gradlew test --no-build-cache
FPC_EXECUTABLE="$(command -v fpc)" GDB_EXECUTABLE="$(command -v gdb)" \
  PASBUILD_EXECUTABLE=<pasbuild> BLAISE_EXECUTABLE=<blaise> ./gradlew fpcIntegrationTest --rerun   # 37/37: 9 fpc + 6 gdb + 12 PasBuild + 10 Blaise
```

Dalla 1.47.0 il gate vuole tutte e quattro le variabili: senza `PASBUILD_EXECUTABLE` o `BLAISE_EXECUTABLE` i
loro test sono **saltati, non falliti**, e il task resta verde con 13 test su 32 — si conta il totale nei
risultati. Dopo una modifica alla grammatica si misurano anche i due corpus (`PASCAL_CORPUS_DIR=/usr/share/fpcsrc`,
e `PASCAL_CORPUS_COMPILER=blaise PASCAL_CORPUS_MAX_LINES=100000 PASCAL_CORPUS_DIR=<blaise>` per il dialetto,
ADR-0005). I log del gate si salvano fuori da `build/`: `clean` li cancella, con gli ZIP precedenti.

La release GitHub segue il tag: `gh release create vX.Y.Z build/distributions/<zip> --verify-tag`, titolo
`X.Y.Z — descrizione`, note = riga d'installazione + la voce di `CHANGELOG.md`.

Senza `--rerun` Gradle può riportare il risultato precedente in pochi secondi. Con `FPC_EXECUTABLE` e
`GDB_EXECUTABLE` nell'ambiente, `test` esegue anche `PascalDebugLauncherTest` contro fpc e gdb veri. Eseguire
inoltre `runIde` (con la checklist del debugger, C.7) e installazione from disk.

## 24.2 Plugin Verifier

Target di build `2026.2.0.1`; Plugin Verifier su `2026.2.0.1`, `2026.2.4`, `2026.3` e `2026.3.2` (`platformVerifyVersions`, lista a
virgole, CLAUDE.md §2.2). La prima esecuzione scarica ogni IDE della matrice: serve rete verso `*.jetbrains.com`.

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

Aggiungere un job Linux che installa FPC e GDB da fonte affidabile o usa un'immagine controllata, poi:

```bash
FPC_EXECUTABLE="$(command -v fpc)" GDB_EXECUTABLE="$(command -v gdb)" ./gradlew fpcIntegrationTest
```

(PasBuild e Blaise non sono pacchetti di distribuzione: in CI i loro test restano saltati finché un job non
scarica i binari di release e imposta `PASBUILD_EXECUTABLE` / `BLAISE_EXECUTABLE`.)

Il job deve stampare `fpc -iV` e `gdb --version`. Oggi `build.yml` installa solo fpc: i 5 test gdb in CI
sono saltati e girano solo in locale (`docs/ROADMAP.md`).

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

## C.7 Debugger (Linux, dalla 1.37.0)

- [ ] Settings | Tools | Free Pascal mostra il campo *GDB executable* e il gdb rilevato.
- [ ] Debug compila con `-g -gw3 -O-` e si ferma sul breakpoint; un breakpoint su una riga senza codice si sposta.
- [ ] Step Into resta nel codice del progetto; Step Over/Out, Run to Cursor.
- [ ] Frames; Variables con locali, Globals, valori strutturati; Set Value.
- [ ] Console: output live, `ReadLn` riceve l'input.
- [ ] Evaluate e watch con completamento; condizione, log, breakpoint temporaneo.
- [ ] *Pascal Exceptions* ferma sul `raise` con classe e messaggio.
- [ ] Stop termina gdb e il programma.
