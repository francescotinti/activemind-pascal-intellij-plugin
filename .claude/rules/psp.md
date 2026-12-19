---
paths:
  - "src/main/kotlin/**/psp/**"
  - "src/test/kotlin/**/psp/**"
  - "src/main/resources/META-INF/pascal-psp.xml"
---

# Pascal Server Pages (`.psp`) — i vincoli pagati, con il dettaglio

Il formato non è del plugin: è quello del traduttore del server (`~/IdeaProjects/pascalscript`, ramo `main`,
`motore/src/main/pascal/psptranslate.pas`). Prima di cambiare il lexer o la radice, rileggerlo. L'elenco di ciò
che il server segnala al plugin è in fondo a `doc/NEXT_SESSION.md` di quel repository.

- **Il compilatore di una pagina è l'interprete del server, non Free Pascal né Blaise** (CLAUDE.md 0-bis 20):
  `pspscript.pas`, un Pascal classico (stringhe da 1) con classi e senza insiemi, `with`, array a lunghezza
  fissa. Fino alla 1.51.0 era Pascal Script (ramo `fpc` del server): dalla 1.52.0 si segue solo `main` (owner,
  2026-12-19). Una forma si segnala o si accetta solo dopo averla **misurata** sul server:
  `<server>/pspd/target/pspd --root=<cartella> --port=<n> --dev`, una pagina per forma, `curl`; pagine e risposte
  in `~/.cache/activemind-pascal-toolchains/work/psp-probe-blaise/` (`forms-result.json`, `names-result.json`;
  la misura su Pascal Script resta in `work/psp-probe/`). Le due metà della misura sono le due tabelle di
  `PspScriptSubsetTest`: una forma nuova entra in una delle due. I messaggi del server sono in italiano:
  «identificatore sconosciuto», «tipo sconosciuto» dicono un nome che manca, ogni altro errore una forma.
- **Rifiutate dal server e non segnalate**, perché l'albero da solo non le mostra: `T(O)` come conversione, due
  routine con lo stesso nome, `class(TObject)`, `&nome`, una costante record, un'istruzione in un blocco
  `<%! %>`, e `{$IFDEF}`, che l'interprete legge come commento (compila entrambi i rami).
- **`Pascal.bnf` non sa che le pagine esistono.** La radice (`PspFileElementType`) entra nelle regole pubbliche
  `declaration` e `statementList`; tutto ciò che serve a farlo sta nel lexer «per il parser» (`PspLexer(true)`):
  delimitatori e HTML spazio bianco, il `%>` di `<%= %>` un `;`, il `%>` di `<%! %>` il token `implementation`.
  Toccare la grammatica per le pagine vuol dire bump dello stub e corpus per ogni file Pascal: non farlo.
- **I `recoverWhile` valgono anche quando una regola è chiamata da fuori.** `declarationRecover` e
  `memberRecover` mangiano token fino a un insieme fisso: senza il token di arresto alla fine di un blocco
  `<%! %>` la prima istruzione dopo spariva.
- **Gli annotator si scelgono per lingua dell'ELEMENTO**, e gli elementi di una pagina sono di «Object Pascal»:
  un annotator registrato per «Pascal Server Pages» non viene mai chiamato. Si registra per Object Pascal e
  guarda solo i `PspFile`. Le ispezioni e il completamento, invece, seguono il file e il dialetto li eredita.
- **Il builder perde il tipo dei token saltati**: nell'albero `<%`, `<%=`, `<%!`, `%>` e l'HTML sono
  `PsiWhiteSpace`. Un delimitatore si riconosce dal testo.
- **Un dialetto eredita ogni registrazione `language="Object Pascal"`**: ciò che una pagina non deve avere si
  sostituisce in `pascal-psp.xml` (il formatter è un blocco unico apposta).
- **I nomi che il server registra a run time** (`Request`, `Session`, `Write`…) non stanno in nessun sorgente
  del progetto: li dichiara `resources/psp/PspServerApi.pas`, **trascrizione** delle liste del server
  (`RequestMembers`… in `pspengine.pas`, `FreeNames`, `MethodNames`, `AddField` in `pspdate.pas`) con il commit
  del server in testa (owner, 2026-12-10; prima erano solo silenzio). I nomi sono del server, in minuscolo; le
  firme vengono dal manuale (`doc/en/MANUAL.md`) e da `DateUtils` di Blaise, e **non sono confrontate**. Non
  si aggiunge un nome a memoria: si rilegge il server, e `PSP_SERVER_SOURCE=~/IdeaProjects/pascalscript
  ./gradlew test --tests '*PspServerApi*'` confronta gli elenchi, builtin e tipi primitivi compresi (senza la
  variabile quel test non misura nulla). Dei nomi di classe solo `TPspQuery` è un tipo che una pagina può
  scrivere: gli altri (`TPspRequest`…) stanno per gli oggetti, e il completamento li offre lo stesso. «Cannot resolve» **continua a tacere** in una pagina: i bean del sito, `before.psp` e gli include
  non sono modellati.
- **Una pagina ha il suo compilatore** (`PascalFile.ownCompiler` → `PspScriptCompiler`): builtin e parole
  chiave del completamento sono quelli dell'interprete, misurati un nome per pagina su `pspd`; niente unit implicite, niente `TObject` sotto le
  classi del server (`Request.Free` è «Unknown identifier»), niente completamento che scrive `uses`. Chi
  chiede qualcosa al `PascalCompilerDriver` per un file chiede prima al file.
- **Due lexer, stessi confini**: `PspLexer(false)` per colori e albero HTML (`createLexer`), `PspLexer(true)`
  per il parser. Lo stato a un confine di token è il tipo di blocco più lo stato del lexer Pascal: l'editor
  riparte da metà pagina (`PspLexerTest.restartingInsideABlockGivesTheSameTokens`).
