---
paths:
  - "src/main/kotlin/**/debugger/**"
  - "src/test/kotlin/**/debugger/**"
---

# Debugger (GDB/MI) — i vincoli pagati, con il dettaglio

Il contratto (`CLAUDE.md` §0-bis 15–17) li enuncia in una riga; qui c'è il meccanismo. ADR-0003: il
motore decide ed è testabile senza piattaforma (`FakeGdb`, gdb vero con `GDB_EXECUTABLE`); gli adapter
XDebugger sono sottili e non decidono.

- **GDB in modalità `auto` è C finché il programma non si ferma** (0-bis 15). Il linguaggio iniziale è
  quello del simbolo `main`, codice di avvio della RTL senza debug info; la piattaforma registra i
  breakpoint prima di `-exec-run`, quindi ogni `-break-condition` registrata così era un assegnamento
  (`Pos = 3` sempre vera, 1.41.0–1.41.2). `GdbStartup` fissa `language pascal`; ogni parentesi `language c`
  torna a `pascal`, mai ad `auto`. Una condizione già registrata sotto `auto` non si ripara cambiando lingua dopo.
- **Niente chiamate a routine di file di libreria** (0-bis 16). Il DWARF della RTL installata descrive come
  `LONGINT` parametri `Int64` (`FileSeek`): una chiamata da GDB restituisce spazzatura e corrompe lo stato
  (1.41.2). `ProjectFileIndex.isInLibrary` → rifiuto con il motivo; le unit del progetto (`-gw3`) restano chiamabili.
- **Il frammento del debugger è un `PascalFile` con il contesto in copyable user data; il resolver non legge
  `getContext()`** (0-bis 17). Sale per `parent` e si ferma al file: ogni punto di resolve/completamento che
  legge `containingFile` o `isAncestor(…, origin)` dell'*origine* passa da `hostElement()`/`hostFile()`
  (`resolve/PascalFragmentHosts`), altrimenti il campo Evaluate non lo vede (1.43.0). Nel frammento si saltano
  i contributor il cui insert handler scrive nel file (`uses`).
- Un test d'integrazione **replica l'ordine dei comandi del plugin** (breakpoint prima di `-exec-run`) e
  asserisce un testimone che la semantica sbagliata non può produrre (`Result = 10`, non `I = 1`): il test
  della 1.41.0 era verde con il difetto dentro. `fpcIntegrationTest` senza `--rerun` riusa il risultato.
- Nelle raw string dei test `$` è un template (`${'$'}`), nei pattern di `FakeGdb` è un'ancora regex (`\$`).
- `-stack-list-variables` in un programma elenca solo i locali: i globali li porta `PascalGlobalsGroup` dal PSI.
  Mai `-var-list-children` su un array (`array[0..MaxInt]` = 134 M figli): elementi per indice, a pagine.
- `OSProcessHandler.waitFor()` su EDT o sotto read-lock è `LOG.error`: `runWithModalProgressBlocking` con
  `check(!isDispatchThread)` accanto (le guardie di threading tacciono in headless).

Sintomi e primo controllo: `docs/TROUBLESHOOTING.md` §28.22–§28.27 e l'indice nella skill.
