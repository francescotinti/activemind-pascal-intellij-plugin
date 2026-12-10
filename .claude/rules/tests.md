---
paths:
  - "src/test/**"
  - "build.gradle.kts"
---

# Il ciclo dei test — le nove trappole pagate

Convenzione: fixture inline (`configureByText`, `addFileToProject`), nessun `testData/`, `BasePlatformTestCase`;
ogni bug corretto ha un test che falliva prima e torna rosso togliendo la correzione (mutation check).
Dettagli e scheletri in `docs/TESTING.md`; le ricette nella skill `activemind-pascal-workflow` (Recipe 5).

1. Un test JUnit 3 con corpo a espressione che **restituisce un valore** (`fun testX() = helper(...)`) è
   saltato in silenzio. Corpo a blocco.
2. `NoSuchMethodError` che sopravvive a `clean` → `./gradlew compileTestKotlin --rerun` (compilazione
   incrementale Kotlin, `docs/TROUBLESHOOTING.md` §28.14), non il codice.
3. Il parsing pulito non basta: dopo una modifica alla grammatica si asseriscono **nomi e risoluzione**, non
   la sola assenza di error element (`platform`, `absolute`, `cdecl` divennero nomi di variabile).
4. Per vedere cosa fa il parser su un file vero: un `Zz*Test` temporaneo che stampa (`DebugUtil.psiToString`,
   primi error element con riga), letto da `build/test-results/test/*.xml` `system-out` (la console è
   condensata); si cancella prima del commit.
5. Un task opt-in (`fpcIntegrationTest`) senza `--rerun` riusa il risultato e dice BUILD SUCCESSFUL in 2 s: un
   mutation check così non ha eseguito nulla. Un test d'integrazione replica l'**ordine dei comandi del
   plugin** e asserisce un testimone che la semantica sbagliata non può produrre (1.41.3).
6. Nelle raw string `$` è un template (`${'$'}`); nei pattern di `FakeGdb` è un'ancora regex (`\$`).
7. Un build fallito in **compilazione** lascia al suo posto l'XML del giro precedente: un mutation check letto
   da `build/test-results` ha detto verde con la mutazione dentro (1.44.1). Cancellare l'XML della classe
   prima, e leggere l'exit code insieme al report.
8. Un hook che la piattaforma chiama nel `paint()` o in un handler AWT si testa su un **pooled thread senza
   read action** (`executeOnPooledThread`, con `assertFalse(isReadAccessAllowed)` dentro): ogni lettura PSI lì
   è un `LOG.error`, quindi rosso. `withLocksProhibited` è `@Internal` e non si usa nemmeno nei test (1.44.1).
9. Un fixture di dialetto si passa al compilatore vero **anche quando il test è già verde**: `var X: T := …`
   nel corpo del programma era letto dal plugin e rifiutato da Blaise («only allowed inside a routine», 1.51.0).

Altre regole del progetto light condiviso: azzerare lo stato della toolchain in `setUp`/`tearDown` e chiamare
`PascalDefinesSettings.configurationChanged()` — anche `compilerKind`: un test di dialetto lo imposta a
`BLAISE` e lo riporta a `FPC` in `tearDown`; `targetOs = "linux"`, `targetCpu = "x86_64"`; per i popup
alimentati dall'indice asserire proprietà, non l'appartenenza esatta; i test di resolve asseriscono file e testo
del target, non un nome; le guardie di threading tacciono in headless, `check(!isDispatchThread)` da sé.
