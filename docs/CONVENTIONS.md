# Convenzioni di codice

Da `CLAUDE.md` Appendice D. In `CLAUDE.md` resta solo ciò che si sbaglia davvero: niente `!!`,
niente `object` per classi istanziate dalla piattaforma, prefisso `Pascal`, logging non per token.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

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
- `Lazarus...` per importer/tooling Lazarus;
- `Gdb...` e `Mi...` per il client GDB/MI e il protocollo (`debugger/gdb`, `debugger/mi`); ciò che sa di
  Pascal resta `Pascal...` (`PascalGdbValues`, `PascalStepPolicy`).

## D.5 Commenti

Commentare:

- motivazioni;
- regole semantiche non ovvie;
- workaround con link issue;
- invarianti;
- threading.

Non commentare ciò che il codice esprime già.
