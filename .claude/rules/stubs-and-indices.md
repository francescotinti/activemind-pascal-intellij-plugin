---
paths:
  - "src/main/grammar/**"
  - "src/main/kotlin/**/stubs/**"
  - "src/main/kotlin/**/index/**"
  - "src/main/kotlin/**/directives/**"
  - "src/main/kotlin/**/lexer/**"
  - "src/main/kotlin/**/parser/**"
  - "src/test/kotlin/**/stubs/**"
  - "src/test/kotlin/**/index/**"
  - "src/test/kotlin/**/parser/**"
---

# Stub, indici e configurazione condizionale — i vincoli pagati, con il dettaglio

Il contratto (`CLAUDE.md` §0-bis 2, 9, 11, 14) li enuncia in una riga; qui c'è il meccanismo. Le regole
della grammatica stanno in `src/main/grammar/CLAUDE.md`.

- **`stubVersion` e grammatica sono legati** (0-bis 2). Uno stub registra *quali nodi dell'AST ne portavano
  uno*: cambiare una regola di `Pascal.bnf` cambia la forma dell'albero e invalida ogni stub persistito.
  `PascalStubVersionTest` confronta un'impronta della grammatica e fallisce altrimenti; `Pascal.bnf` è input
  del task `test`, senza di che il guard sarebbe UP-TO-DATE. Si bumpa anche quando cambia *quali* nodi hanno
  stub o il contenuto di un indice (1.13.0, 1.28.0). Il sintomo non assomiglia alla causa: `Stub count (N)
  doesn't match stubbed node length (M)` dentro un contributor di completamento, popup vuoto. Un hook ricorda
  il bump a ogni modifica del `.bnf`, perché la regola scritta è già stata violata una volta (1.10.1).
- **Gli stub dipendono dalla configurazione condizionale** (0-bis 14). Una dichiarazione in un ramo
  `{$IFDEF}` provato morto non ha stub (`PascalDeclarationStubFactory.shouldCreateStub`), e la piattaforma
  confronta lo stub tree dell'indice con la spine dell'AST con **quello stesso predicato**: un
  `skipChildProcessingWhenBuildingStubs` da solo dà `Stub count doesn't match` al primo caricamento. Ogni
  scrittura di `defines`, `targetOs`, `targetCpu`, `mode`, `extraArguments`, `compilerKind` passa da
  `PascalDefinesSettings.configurationChanged()` (reindicizza e riparsifica). Nei test il progetto light è
  condiviso: chi tocca quello stato lo azzera in `setUp`/`tearDown`. Dalla 1.31.0 (ADR-0002) anche il parser
  dipende dalla configurazione: `PascalConditionalLexer` (installato da `PascalFileElementType`) collassa ogni
  ramo provatamente morto in un token di trivia con la configurazione *del file* — mai `file.text` dentro il
  parse — e una fixture `.pas` con un `{$IFDEF}` morto non ha PSI in quel ramo (indecidibile in un `.inc`, o
  simbolo definito nelle impostazioni).
- **Attributi Grammar-Kit** (0-bis 9): `pathToParser` e `pathToPsiRoot` sono correnti; i legacy sono
  `targetOutputDir` e `targetFile`; l'output si dirige con `targetRootOutputDir`. Generatori bundle di 2.18.1
  (0-bis 11): JFlex 1.10.17, Grammar-Kit 2023.3.4, skeleton `idea-flex.skeleton`.
- **Nulla scandisce il progetto.** Cross-file = lookup per chiave su uno stub index; indicizzare per la
  domanda che sarà posta (`PascalHelperIndex`, `PascalAncestorIndex`): una relazione nello stub ma non emessa
  come chiave è «scritta su disco e non interrogabile». Mai `StubIndex.getElements` dentro `processAllKeys`
  (deadlock): `getAllKeys` prima. Mai risolvere mentre si costruiscono stub: si salvano nomi e fatti *derivati*
  (visibilità, `declaresBody`, `kind`). Le scansioni di un file intero (direttive, include, range inattivi)
  girano sul testo con il lexer, non sul PSI. Un `PsiReferenceContributor` non è consultato sui nodi
  Grammar-Kit: i riferimenti vivono nei mixin.
- **Cambiare l'evaluator delle direttive è cambiare gli stub**: quali rami sono morti decide quali
  dichiarazioni hanno uno stub, e nessun test lo ricorda (l'impronta è della sola grammatica). `stubVersion`
  si incrementa a mano (32, 1.51.0: le direttive lette come Blaise).
- Canary di performance: asserire `getStub() != null` sulla unit dichiarante dopo resolve → tipo → membri,
  prima di qualunque cosa carichi l'AST; il tempo non distingue indice da scansione a poche centinaia di file.

Pipeline: `docs/RESOLUTION.md`; copertura: `docs/GRAMMAR-COVERAGE.md`; sintomi: `docs/TROUBLESHOOTING.md`.
