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
./gradlew corpusTest          # se la modifica tocca una regola usata da codice reale
```

`corpusTest` è la rete che dice se una regola nuova ha fatto regredire i numeri su codice vero: oggi
43,5 % dei 7.595 file di FPC parsa senza error element, a 6,2 error element per 1000 righe. Un calo
va spiegato, non accettato.

Copertura e profondità per costrutto: `docs/GRAMMAR-COVERAGE.md`. Decisioni fondanti (case
insensitivity, direttive, include, recovery, modello dei token): `docs/GRAMMAR-DESIGN.md`.
