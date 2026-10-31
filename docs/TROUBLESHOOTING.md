# Troubleshooting

Guasti ricorrenti e cosa controllare, da `CLAUDE.md` §28. Per i guasti **già accaduti** in questo
progetto — con sintomo, causa e correzione — la fonte è `docs/HISTORY.md`: quattro di essi avevano un
sintomo che indicava il sottosistema sbagliato.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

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

## 28.11 Il diagramma delle classi non c'è

La voce *Diagrams* / `Ctrl+Alt+Shift+U` non compare, oppure compare e non offre Object Pascal.

Nell'ordine:

1. **Il plugin Diagrams è installato e abilitato?** *Settings → Plugins → Installed → Diagrams.* È
   bundled ma disattivabile, e incorpora un verificatore commerciale: su una licenza che non lo copre
   la funzione non c'è. **Questo è atteso, non un difetto**: la dipendenza è dichiarata
   `optional`, quindi tutto il resto del plugin funziona identico (`CLAUDE.md` §0-bis 12).
2. **`Ctrl+H` funziona?** Se sì, il modello delle gerarchie è a posto e il problema è solo la
   superficie Diagrams. Se no, il problema è a monte: passare al punto 3.
3. **La versione installata è almeno 1.13.0?** Prima non esisteva. Da verificare *sempre per primo*:
   più di una segnalazione in questo progetto si è dissolta così.

## 28.12 `Ctrl+H` non mostra niente, o mostra solo la classe di partenza

Il sintomo è una gerarchia, la causa è quasi sempre l'indicizzazione.

1. **Il progetto ha un modulo?** Controllare `.idea/modules.xml` e il `.iml`. Senza modulo non c'è
   content root, senza content root nulla entra negli indici, e **ogni** funzione cross-file tace
   mentre tutto ciò che opera su un singolo file continua a funzionare (`CLAUDE.md` §0-bis 3 e 4).
2. **L'indicizzazione è finita?** In dumb mode il grafo restituisce liste vuote per contratto,
   invece di lanciare (§11.6).
3. **Il primo avvio dopo l'aggiornamento a 1.13.0 reindicizza**, perché `stubVersion` è passata a 8.
   Durante quella reindicizzazione la gerarchia è vuota. È una volta sola.
4. **La classe padre sta in un'altra unit senza `uses`?** Allora l'antenato *non si risolve*, e non
   risolversi è la risposta corretta: FPC rifiuterebbe lo stesso file. Nell'albero il genitore non
   compare come riga; nel diagramma compare come nodo-foglia con una freccia di dipendenza, non di
   eredità. Il rimedio è aggiungere il `uses`, non il plugin.
5. **`TObject` e le classi RTL non compaiono mai come nodi**, ed è voluto: le sorgenti FPC sono una
   `SyntheticLibrary` fuori da `projectScope`. Compaiono come foglie nominate.

## 28.13 Una classe compare nella gerarchia ma non dovrebbe esistere su questa piattaforma

Gli stub indicizzano **entrambi** i rami di un `{$IFDEF}`, quindi una classe dichiarata solo sotto
`{$IFDEF WINDOWS}` compare anche compilando per Linux. Il difetto è noto, precede questa funzione ed è
in `ROADMAP.md` fra il debito di correttezza da pagare: la gerarchia non lo introduce, lo rende
visibile per la prima volta.
