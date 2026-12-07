---
paths:
  - "src/main/kotlin/**/psp/**"
  - "src/test/kotlin/**/psp/**"
  - "src/main/resources/META-INF/pascal-psp.xml"
---

# Pascal Server Pages (`.psp`) — i vincoli pagati, con il dettaglio

Il formato non è del plugin: è quello del traduttore del server (`~/IdeaProjects/pascalscript`,
`src/psptranslate.pas`). Prima di cambiare il lexer o la radice, rileggerlo.

- **Il compilatore di una pagina è Pascal Script, non Free Pascal** (CLAUDE.md 0-bis 20). Una forma si segnala
  o si accetta solo dopo averla **misurata** sul server: `pspd --root=<cartella> --port=<n> --dev`, una pagina
  per forma, `curl`; generatore e pagine in `~/.cache/activemind-pascal-toolchains/work/psp-probe/`. Le due
  metà della misura sono le due tabelle di `PspScriptSubsetTest`: una forma nuova entra in una delle due.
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
- **I nomi che il server registra a run time** (`Request`, `Session`, `Write`…) non stanno in nessun sorgente:
  in una pagina «Cannot resolve» tace (decisione dell'owner, 2026-12-07). Non inventare un elenco.
- **Due lexer, stessi confini**: `PspLexer(false)` per colori e albero HTML (`createLexer`), `PspLexer(true)`
  per il parser. Lo stato a un confine di token è il tipo di blocco più lo stato del lexer Pascal: l'editor
  riparte da metà pagina (`PspLexerTest.restartingInsideABlockGivesTheSameTokens`).
