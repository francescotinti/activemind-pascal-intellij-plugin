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
