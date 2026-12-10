# Grammatica — regole locali

Si applicano a `Pascal.bnf` e `Pascal.flex`. Il contratto generale è nel `CLAUDE.md` di root; questo
file esiste perché queste regole pesano solo quando si lavora qui.

## La regola che è già stata violata una volta

**Modificando `Pascal.bnf`, incrementare `PascalStubDefinition.stubVersion`.** Sempre, anche per una
modifica che sembra non toccare gli stub.

Uno stub persistito registra *quali nodi dell'AST ne portavano uno*. Cambiare una regola cambia la
forma dell'albero, quindi ogni stub già scritto su disco diventa incoerente — e l'incoerenza non si
manifesta qui. Si manifesta così:

```
Stub count (7) doesn't match stubbed node length (9)
```

lanciato dentro un contributor di completamento, in una sessione utente, con un popup vuoto e nessun
indizio sulla grammatica. È accaduto in 1.10.1 (`docs/HISTORY.md`).

`PascalStubVersionTest` confronta un'impronta della grammatica con la versione dichiarata e
fallisce se divergono. `Pascal.bnf` è dichiarato input del task `test`: senza quella dichiarazione
il guard risulterebbe UP-TO-DATE e non girerebbe mai. Non rimuoverla.

## Codice generato

- L'output va sotto `build/generated/sources/grammarkit-lexer/` e `.../grammarkit-parser/`, root
  **separate**, mai versionate.
- **Non si corregge una classe generata.** La correzione va in `Pascal.bnf`, in `Pascal.flex`, in un
  mixin Kotlin o nella configurazione Gradle.
- `generateLexer` e `generateParser` sono indipendenti: non collegarli fra loro.
- Attributi: usare `targetRootOutputDir`. `pathToParser` e `pathToPsiRoot` sono correnti; i legacy
  da evitare sono `targetOutputDir` e `targetFile`.

## Lexer

- Ogni regola deve consumare almeno un carattere o cambiare stato: una regola a lunghezza zero manda
  il lexer in loop e blocca l'IDE.
- Keyword case-insensitive; il casing originale si conserva per rendering e rename.
- Le compiler directive `{$...}` e `(*$...*)` sono token **distinti** dai commenti: il commenter non
  deve poterle trasformare in commenti ordinari.
- Stringhe e commenti non chiusi sono token recuperabili fino a EOF, non errori fatali.
- Il lexer deve poter ripartire da un offset diverso da zero.

## Parser

- **Tolleranza agli errori prima della copertura.** Una dichiarazione rotta non deve cancellare il
  PSI che la segue, e i nodi nominali devono sopravvivere anche quando manca parte della
  dichiarazione.
- `pin` e `recoverWhile` solo con un test che li giustifica, e mai un `recoverWhile` globale: nasconde
  errori reali.
- Sincronizzare su `;`, `begin`, `end`, `interface`, `implementation` e le keyword di sezione.
- Evitare la ricorsione sinistra diretta.
- Aggiungendo un costrutto, aggiungere **due** fixture: una valida e una troncata.

## Dopo ogni modifica

```bash
./gradlew generateParser generateLexer
./gradlew test
PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest   # sempre, dopo una modifica alla grammatica
# i numeri si leggono in build/reports/corpus/summary.txt e si confrontano con ROADMAP "Where … stands"
```

`PASCAL_CORPUS_DIR=/usr/share/fpcsrc ./gradlew corpusTest` è la rete che dice se una regola nuova ha fatto
regredire i numeri su codice vero: alla 1.47.0 il 67,5 % dei 7 595 file di FPC parsa senza error element, a
5,67 per 1000 righe (`docs/ROADMAP.md`, "Where … stands"). Un calo va spiegato, non accettato — e anche una
**salita** degli error element va letta: un file prima abbandonato in un errore solo e ora letto riga per riga
ne conta cento (1.29.0, 1.31.0).

## Prima di scrivere una regola

- Il fixture del test si **compila con fpc** prima: `fpc -vew fixture.pas`. Un costrutto che fpc rifiuta non entra.
- Una forma che solo Blaise accetta si verifica con `blaise --check --source f.pas`, sta dietro la guardia di
  dialetto e ha due test (root, 0-bis 19); dopo, anche il corpus Blaise: `PASCAL_CORPUS_COMPILER=blaise
  PASCAL_CORPUS_MAX_LINES=100000 PASCAL_CORPUS_DIR=<blaise> ./gradlew corpusTest`.
- Dopo `./gradlew generateParser`, `PascalStubVersionTest` fallisce e stampa la nuova `GRAMMAR_FINGERPRINT`:
  si copia nel test, insieme al bump di `stubVersion`. Due passi, sempre entrambi.
- Una fixture `.pas` con un ramo `{$IFDEF}` che la configurazione prova morto **non ha PSI in quel ramo**
  (ADR-0002): per parsare entrambi i rami si usa un simbolo indecidibile in una fixture `.inc`, o si definisce
  il simbolo nelle impostazioni (`PascalDeadBranchParsingTest`).
- Una radice diversa dal file (il frammento del debugger, 1.43.0) **non si aggiunge al `.bnf`**: la grammatica
  non usa `extraRoot`, e `parseLight` analizza sempre `pascalFile`. Si chiama la regola pubblica generata
  (`PascalParser.expr(builder, 0)`) da `doParseContents`, replicando i passi di `parseLight`
  (`adapt_builder_` con `EXTENDS_SETS_`, sezione radice `_COLLAPSE_`): niente bump di `stubVersion`, niente corpus.

## Trappole di Grammar-Kit, pagate

- **Una regola `private` lascia i suoi token come figli diretti del nodo padre.** `Time: Int64 platform;` si
  chiamava `platform`, `Hook: procedure; cdecl;` si chiamava `cdecl`: `nameIdentifierOf` leggeva il primo
  IDENTIFIER diretto. Ora guarda prima l'`identifierList`; ma una parola che può confondersi con il nome o
  il tipo di una dichiarazione va comunque in una regola **pubblica** (`hintDirective`, `callingConvention`).
- **`recoverWhile` gira anche dopo una regola riuscita.** Una `uses` corretta ha mangiato `initialization`
  perché il predicato non lo elencava. Ogni keyword che può seguire legittimamente la regola va nel predicato.
  Una parola chiave che apre un corpo o una sezione va aggiunta a **tutti** i predicati che la precedono
  (`declarationRecover`, `memberRecover`): `asm` come corpo di routine mancava in entrambi (1.47.0).
- **Vale anche per chi chiama una regola da fuori.** La radice di una pagina `.psp` chiama `declaration` e
  `statementList` senza passare da `programFile`: il recupero di `declaration` mangiava la prima istruzione
  dopo le dichiarazioni, finché il lexer della pagina non ha messo lì un token dell'insieme di arresto (1.48.0).
  Le pagine non sono un motivo per toccare questa grammatica (`.claude/rules/psp.md`).
- **Un corpo opzionale che tollera `;` vaganti non deve poter cominciare da un `;`** (`classBody ::= !';' …`):
  altrimenti `E = class(TObject);` inghiotte le routine fino all'`end.` dell'unità (1.47.0).
- **Una guardia che deve solo segnalare riesce sempre e chiama `builder.error`** (`<<callParensCheck>>`):
  nessun recupero da gestire. I nomi dei token si leggono in `PascalTypes.java` (`SEMI`, non `SEMICOLON`).
- **Una regola di dialetto non cambia la forma della regola Free Pascal, nemmeno dietro una guardia chiusa.**
  `varSection ::= VAR (&attributeStart sectionAttribute | varDecl)*` non poteva riuscire in un file Free Pascal
  eppure spostava 36 error element di fpcsrc: l'alternativa cambia dove arriva l'errore più lontano. La variante
  Blaise sta in una regola sua, provata prima (`blaiseVarSection`, 1.51.0). «Identico» si misura, non si deduce.
- **Un rifiuto si segna, non si fa fallire** (ADR-0005 punto 8): `<<refusedByBlaise "motivo">>` dopo la parola,
  larghezza zero, riesce sempre. E si misura due volte: sulla forma rifiutata **e** sul corpus dei sorgenti che
  il compilatore accetta — il primo giro segnava `class operator`, valido in Blaise (165 → 163 puliti).
- **Un controllo messo prima di un token sposta i `pin`**: `<<declaredNameCheck>> IDENTIFIER …` con `pin=1`
  impegnerebbe la regola sul controllo, che riesce sempre. Si rinumera (`constDecl` 1→2, `typeDecl` 2→3).
- **L'errore riportato è il più lontano, non la causa.** Quando un corpo opzionale fallisce per intero,
  l'error element sta dove l'alternativa più ambiziosa è arrivata più in là, anche trenta righe dopo il
  costrutto mancante. Si bisecano i costrutti con fixture da una riga, compilate con fpc.

Copertura e profondità per costrutto: `docs/GRAMMAR-COVERAGE.md`. Decisioni fondanti (case
insensitivity, direttive, include, recovery, modello dei token): `docs/GRAMMAR-DESIGN.md`.
