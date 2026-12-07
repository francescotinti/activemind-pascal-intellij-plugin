# Struttura del repository (ex `CLAUDE.md` §5)

Orientamento, non regola: dove sta cosa. Le regole che toccano questi percorsi restano in `CLAUDE.md`
(§5 in una riga) e nelle rules sotto `.claude/rules/`. Il contenuto storico di §5 e §5.1 vive qui perché
circa 170 commenti del codice citano le sezioni per numero e la numerazione non cambia.

Un punto non ovvio: **non esiste `src/test/testData/`**. Nessun test usa file di fixture su disco —
le fixture sono inline (`myFixture.configureByText`) e nessun test estende `ParsingTestCase`.

```text
activemind-pascal-intellij-plugin/
├── .github/workflows/              # build.yml, compatibility.yml
├── corpus/                         # popolato da ./gradlew fetchCorpus, non versionato
├── docs/                           # tutta la documentazione (indice in docs/GUIDE.md)
│   ├── GUIDE.md                    # la guida estesa: la home page fino al 2026-11-29, ora raggiunta da README.md
│   ├── ROADMAP.md                  # cosa resta da fare (dal 2026-11-07 qui, non più alla radice)
│   └── decisions/                  # ADR
├── gradle/wrapper/
├── src/
│   ├── main/
│   │   ├── grammar/                # Pascal.bnf, Pascal.flex  ← ha un CLAUDE.md proprio
│   │   ├── java/                   # PascalParserUtil.java
│   │   ├── kotlin/com/activemind/intellij/pascal/
│   │   │   ├── lang/ lexer/ parser/ psi/                   # layer A — sintassi; lang/PascalDialect: il dialetto è del compilatore del progetto (ADR-0005)
│   │   │   ├── resolve/ types/ stubs/ index/ directives/   # layer B — simboli e tipi
│   │   │   ├── project/                                    # layer C — project model
│   │   │   ├── toolchain/ run/                             # layer D — il compilatore dietro PascalCompilerDriver: FPC e Blaise (ADR-0004)
│   │   │   ├── debugger/ (mi/, gdb/ = layer D; radice = E)  # GDB/MI, dalla 1.37.0 (ADR-0003); eccezioni (gdb/GdbExceptions,
│   │   │   │                                               #   PascalExceptionBreakpointType/Handler), frammenti (PascalExpressionFragments;
│   │   │   │                                               #   il salto all'host in resolve/PascalFragmentHosts)
│   │   │   ├── editor/ completion/ navigation/ documentation/
│   │   │   ├── refactoring/ inspections/ formatter/        # layer E — funzioni IDE
│   │   │   ├── generate/ hierarchy/                        # layer E — scrive codice, legge gerarchie
│   │   │   ├── diagram/                                    # layer E — solo con il plugin Diagrams; PascalDiagramPresentation è la cache del paint (1.44.1)
│   │   │   ├── lazarus/ util/                              # util/PascalSafeXml: il parse irrobustito dei file di progetto
│   │   │   ├── psp/                                        # layer A+B — pagine Pascal Server Pages: lexer, radice, due alberi (Pascal + HTML), `pascal-psp.xml`
│   │   │   ├── pasbuild/                                   # layer C+D — project.xml, reattore, import, goal, build per Run/Debug (ADR-0004)
│   │   │   └── PascalBundle.kt
│   │   └── resources/
│   │       ├── META-INF/
│   │       │   ├── plugin.xml
│   │       │   ├── pascal-diagram.xml  # modulo OPZIONALE: caricato solo con com.intellij.diagram
│   │       │   ├── pluginIcon.svg      # icona del PLUGIN (Marketplace, lista plugin)
│   │       │   └── pluginIcon_dark.svg
│   │       ├── messages/PascalBundle.properties
│   │       ├── colorSchemes/ fileTemplates/ liveTemplates/ inspectionDescriptions/ intentionDescriptions/
│   │       └── icons/pascal{,_dark}.svg   # icona del TIPO DI FILE, non del plugin
│   └── test/kotlin/com/activemind/intellij/pascal/   # fixture inline: nessun testData/
├── .claude/
│   ├── settings.json               # hook di progetto (versionato)
│   ├── hooks/                      # gli script che gli hook eseguono
│   ├── rules/                      # vincoli caricati solo lavorando sui percorsi che dichiarano (paths:)
│   └── skills/activemind-pascal-workflow/   # il metodo del progetto (versionato)
├── CHANGELOG.md  CLAUDE.md  LICENSE  README.md
└── build.gradle.kts  gradle.properties  settings.gradle.kts
```

**Le due icone si confondono facilmente:** `META-INF/pluginIcon.svg` è quella del plugin sul
Marketplace, `icons/pascal.svg` quella del tipo di file. Cambiare la seconda non cambia la listing.

## 5.1 File generati

- `generateLexer` e `generateParser` scrivono sotto
  `build/generated/sources/grammarkit-{lexer,parser}/java/main`. Le due root restano **separate**:
  così la pulizia di un task non cancella l'output dell'altro.
- I generati **non sono versionati**: appartengono a `build/` e devono essere riproducibili dalla
  grammatica. La CI parte da checkout pulito e li rigenera.
- **Non correggere a mano una classe generata.** Ogni correzione va in `Pascal.bnf`, `Pascal.flex`,
  nei mixin Kotlin o nella configurazione Gradle. Un hook (`.claude/hooks/block-generated-sources.sh`)
  rifiuta ogni scrittura sotto `build/generated/`.

## Dove vive il metodo

`.claude/skills/activemind-pascal-workflow/SKILL.md` ha le ricette (segnalazione, grammatica, resolve,
completamento, test, gate e release, API, decisioni) e l'indice dei sintomi; `docs/ARCHITECTURE.md` la
forma del codice layer per layer; `docs/TESTING.md` fixture e harness.
