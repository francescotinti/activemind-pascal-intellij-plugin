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

**Storico (fino alla 1.27.0).** Gli stub indicizzavano **entrambi** i rami di un `{$IFDEF}`, quindi una classe
dichiarata solo sotto `{$IFDEF WINDOWS}` compariva anche compilando per Linux. Dalla 1.28.0 un ramo che la
configurazione prova morto non ha stub, e dalla 1.31.0 (ADR-0002) nemmeno PSI. Se il sintomo ricompare,
il primo controllo è la **lettura** del file: strict per una unit del progetto, lenient per un file sotto le
root della RTL o un frammento (`PascalDefinesSettings.configurationFor`), e i define/target in *Settings ›
Tools › Free Pascal* — un simbolo che la configurazione non nomina è indefinito in una unit del progetto e
ignoto (entrambi i rami) altrove.

## 28.14 La suite falla con `NoSuchMethodError` dopo un cambio di firma, e `clean` non basta

Sintomo: dopo aver aggiunto un parametro con default a un metodo, un test che **non è stato toccato**
falla con

```
java.lang.NoSuchMethodError: 'void …PascalAccessorWriter.apply(Project, PascalFile, PascalAccessorPlan)'
```

e il fallimento **sopravvive a `./gradlew clean test`**.

La causa non è il codice: è la **build cache di Gradle**. Un parametro con default cambia la firma JVM
— il metodo a 3 argomenti non esiste più, Kotlin genera quello completo più `apply$default` — ma
l'output cachato di `compileTestKotlin` resta valido secondo le chiavi della cache, e `clean` svuota
`build/` per poi farselo **ripristinare dalla cache** con la classe vecchia dentro. Il test compilato
chiama ancora il metodo a 3 argomenti che non c'è più.

Diagnosi in un colpo, senza indovinare:

```bash
javap -c -p -cp build/classes/kotlin/test:build/classes/kotlin/main <ClasseDiTest> \
  | grep -oE "<Oggetto>\.<metodo>[^ ]*" | sort -u
javap -p -cp build/classes/kotlin/main <Oggetto> | grep <metodo>
```

Se la chiamata nel test e i metodi reali non combaciano, è la cache.

Rimedio:

```bash
./gradlew test --no-build-cache
```

**Conseguenza da ricordare: dopo un cambio di firma, `clean test` verde non è una prova.** Il gate
prima di una release va eseguito almeno una volta con `--no-build-cache`, oppure su una macchina che
non ha quella cache — che è quello che fa la CI, ed è il motivo per cui la CI non vede questo guasto.

Altri due posti dove una classe vecchia sopravvive a `clean`, da escludere nell'ordine:

- `build/instrumented/instrumentTestCode/` — l'instrumentation non si riattiva per un file di test
  invariato;
- `.intellijPlatform/sandbox/` — **fuori da `build/`**, quindi `clean` non lo tocca; si svuota con
  `./gradlew cleanSandbox`.

**Aggiornamento 2026-11-01 (1.28.1).** Un secondo caso, con una variante: `clean` **e** `--no-build-cache` non sono
bastati, perché il bytecode stantio veniva dalla compilazione incrementale di Kotlin, non dalla build cache —
l'aggiunta di un parametro con default a una funzione di un `object` (`directIncludes(PsiFile)` →
`directIncludes(PsiFile, Int?)` + `$default`) non è stata vista come cambiamento d'ABI. La cura che ha funzionato:
`./gradlew compileTestKotlin --rerun`, poi la suite. Il controllo resta lo stesso: `javap -c` sulla classe di test
e `javap -p` sulla classe chiamata; se la firma invocata non esiste più, è il compilatore, non il codice.

### 28.14-bis Il caso dei task opt-in: non era la compilazione incrementale

Trovato alla 1.38.0, e vale anche per il caso del 1.37.0: `fpcIntegrationTest` e `corpusTest` prendono il
classpath di `test` *a configurazione*, e quello elenca `build/instrumented/instrumentCode` e il jar
strumentato **prima** di `build/classes`; `test` lo riceve riscritto dal plugin della piattaforma durante la
build, i task opt-in no. Una classe ricompilata era quindi invisibile a quei task — `NoSuchMethodError`
sul costruttore, un `-gdb-set` che non arrivava mai a gdb — finché il jar non veniva ricostruito, cosa
che `compileTestKotlin --rerun` faceva per caso. Correzione: le classi del progetto vengono per prime
(`sourceSets.main.output + sourceSets.test.output + configuredTest.classpath`). Se un test opt-in si
comporta come se il codice fosse vecchio, controllare che l'ordine sia ancora quello.

## 28.15 Nel diagramma non si capisce la gerarchia: le classi derivate non stanno sotto

Il diagramma non impone una disposizione: la scelgono le impostazioni del grafo della piattaforma, ed è
una scelta **dell'utente**, persistita fra le sessioni. Dal clic destro nel diagramma:

1. **Layout → Hierarchic** (oppure *Hierarchic Compact*). Senza questo il layout predefinito può essere
   ortogonale, che dispone i nodi per compattezza e non per livello: nessun significato verticale, che è
   esattamente il sintomo.
2. **Layout Orientation → Bottom to Top.**

Il secondo punto sorprende, e il motivo è una convenzione della piattaforma che vale la pena conoscere:
`DiagramRelationships.GENERALIZATION` è costruita con `setTargetArrow(DELTA)`, cioè il triangolo vuoto
dell'eredità è disegnato sul **bersaglio** dell'arco. Poiché in UML quel triangolo sta sulla
superclasse, un arco va da **sottoclasse → superclasse** — ed è così che
`PascalDiagramDataModel` li costruisce. Un layout gerarchico mette la sorgente *sopra* il bersaglio,
quindi `Top to Bottom` metterebbe le derivate **sopra** i genitori. `Bottom to Top` dà la forma che si
aspetta un lettore: genitori in alto, derivate sotto.

Se l'orientamento risultasse invertito rispetto a questa spiegazione, provare `Top to Bottom`: è un
clic, e la direzione effettiva dipende da come il layouter della piattaforma interpreta la direzione
degli archi.

**Perché il plugin non lo imposta da sé.** Le due leve disponibili sono entrambe sbagliate per un
plugin linguistico:

- `DiagramConfiguration.setDefaultLayout` è **globale all'IDE**: cambierebbe il layout anche ai
  diagrammi Java, Maven e Gradle dell'utente;
- `DiagramExtras.getCustomLayouter` con `useDefaultLayouter() = false` **forzerebbe** la nostra
  disposizione a ogni apertura, annullando la scelta fatta dal menu — peggio del problema.

La scelta dal menu si fa una volta e resta. Se un giorno la piattaforma esponesse un default
per-provider, questo è il punto da rivedere.

## 28.16 `corpusTest` da solo fallisce con `ClassNotFoundException: …PascalFileType`

**Sintomo.** In un checkout fresco (o in un worktree) `PASCAL_CORPUS_DIR=… ./gradlew corpusTest` fallisce prima
di parsare un solo file: `TestLoggerAssertionError … ClassNotFoundException: com.activemind.intellij.pascal.lang.
PascalFileType [Plugin: com.intellij]`. Le classi esistono in `build/classes`; è il plugin a non essere caricato
nel test.

**Causa.** `corpusTest` (e `fpcIntegrationTest`) copiano da `test` classpath, `jvmArgs`, `systemProperties` e
`jvmArgumentProviders`, ma non ne ereditano la dipendenza da `prepareTestSandbox`: la sandbox di test con il
descriptor del plugin non c'è, e la piattaforma carica solo il core. Nel progetto principale non si vede mai,
perché `test` è sempre già girato almeno una volta.

**Cosa fare.** `./gradlew prepareTestSandbox corpusTest`, oppure un `test` qualunque prima. Osservato il
2026-11-01 misurando il corpus sulla grammatica precedente in un worktree (HISTORY, 1.29.0).

## 28.17 Debug: "GDB was not found"

Il runner cerca prima il campo *GDB executable* in Settings | Tools | Free Pascal, poi `gdb` sul PATH
dell'IDE (`PascalExecutables.findOnPath`, che legge l'ambiente della login shell come lo vede la piattaforma).
Un campo che punta a un file non eseguibile vale come vuoto. Installare `gdb` oppure impostare il percorso;
il commento sotto il campo dice quale gdb verrebbe usato con il campo vuoto.

## 28.18 Debug: la sessione non parte, "GDB could not be started: …"

Il messaggio porta la risposta `^error` di gdb al comando di avvio fallito, oppure "timeout" se gdb non ha
stampato il prompt entro 15 secondi. Le cause viste: un `gdb` che non è gdb (un wrapper che chiede
qualcosa), un eseguibile compilato senza `-g` perché *Build before run* è spento e il binario è vecchio
(accendere la build, o ricompilare), un gdb senza `debuginfod` — quel comando è facoltativo e il suo
errore viene ignorato, ma un gdb più vecchio di 10 può rifiutare `mi-async`. Riprodurre a mano:
`gdb --interpreter=mi -nx -q ./programma`, poi i comandi di `GdbStartup.commands` uno per riga.

## 28.19 Debug: il breakpoint si sposta da solo di qualche riga

Non è un errore: la riga scelta non ha codice (una dichiarazione, un `type`, una riga vuota prima del
`begin`) e gdb ha messo il breakpoint alla prima riga con codice; dalla 1.40.0 il marker la segue (rimozione e
aggiunta sotto write action, con stato e suspend policy conservati; se lì c'è già un breakpoint, quello
assorbe lo spostamento). Un breakpoint "No code at this line" invece
non ha trovato nulla nemmeno per nome di file: il file non è nel programma compilato (una unit non usata,
un `.inc` mai incluso) o il binario è stato compilato senza `-g`.

## 28.20 Debug: Step Into mostra un frame della RTL, o sembra fare Step Over

Per decisione dell'owner lo step entra solo nel codice del progetto: un frame il cui file non esiste su
disco o non sta sotto il progetto, la cartella del programma, le unit path o le include path viene
abbandonato con `-exec-finish`, fino a otto volte. Se dopo otto finish si è ancora fuori (una catena di
chiamate della RTL più profonda), il frame viene mostrato in grigio e senza sorgente. Una unit del
progetto che sta *fuori* da tutte quelle cartelle viene trattata come RTL: aggiungere la sua cartella alle
unit path è la correzione.

## 28.21 Debug: la Console del tab di debug è vuota, l'output arriva tutto alla fine, o `ReadLn` non riceve

Console **vuota** senza avvisi: fino alla 1.40.0 era il plugin — sulla 2026.2 la piattaforma crea la
`ConsoleView` del tab ma non la attacca al process handler del debug process (`XDebugProcess.createConsole`
crea e basta; gli unici `attachToProcess` nei jar del debugger sono nel dialogo *Attach to Process*), quindi
l'holder della pty emetteva e nessuno ascoltava. Dalla 1.40.1 `PascalDebugProcess.createConsole` attacca la
console (`PascalDebugConsole`); `PascalDebugConsoleTest` lo pinna. Se ricompare: il test, poi il bytecode.

La prima riga è `&"warning: GDB: Failed to set controlling terminal …"`: la pty era il terminale di controllo
dell'holder e il figlio di gdb, non potendo prenderla, lo scrive sul terminale del programma in formato MI.
Dalla 1.40.2 l'holder apre la pty in modalità console (`PtyCommandLine.withConsoleMode(true)`) e gdb la prende;
il test del launcher fallisce se l'avviso ricompare.

Compare l'avviso "No pseudo-terminal available": l'holder della pty (`/bin/sh -c 'tty; exec sleep …'` sotto
`PtyCommandLine`) non è partito o non ha stampato un device. Senza pty il programma condivide le pipe di
gdb: lo stdout è bufferizzato a blocchi e lo stdin è il canale MI. Controllare che `/dev/ptmx` esista e che
`/bin/sh` e `tty` ci siano; in un container minimale è normale. L'eco doppia di ciò che si digita è invece
`withConsoleMode`: segnalarlo, è un flag da invertire.


## 28.22 Debug: Evaluate dice "has no component named …" oppure "cannot call it"

GDB legge il DWARF, che ha i campi e non le proprietà lette da un getter. Dalla 1.38.0 il plugin riscrive
l'espressione prima di mandarla (`debugger/PascalDebugExpressions`): se il messaggio compare ancora, o la
proprietà ha un indice, o il getter ha logica e restituisce una stringa o un record — chiamarlo da GDB fa
crashare il programma, quindi viene rifiutato con il motivo — oppure la PSI non risolve il ricevitore (una
unit fuori dalle unit path, l'RTL non indicizzata): in quel caso l'espressione passa invariata e GDB dice la
sua. Provare con il campo (`Obj.FCampo`) per distinguere i casi. Un messaggio con codici colore di
terminale è un gdb su cui `style enabled off` non ha effetto: segnalarlo.

## 28.23 Debug: Variables vuota nel programma principale, un array mostra cento elementi, un oggetto dice `nil`

Nel corpo di un `program` le variabili sono **globali** e GDB non le elenca fra i locali: dalla 1.39.0 stanno
nel gruppo *Globals*, letto dalla PSI del file del frame; se il gruppo manca, il file non è stato trovato dal
suo `fullname` (sorgente spostato dopo la compilazione) o le sue `var` sono in un ramo morto. Un array mostra
cento elementi per pagina con "N more" per scelta: un `array[0..MaxInt]` elencato per intero blocca gdb. Un
oggetto `nil` è una foglia che dice `nil` — gdb dichiarerebbe cinque figli vuoti. Le proprietà non compaiono
fra i campi: il DWARF ha i campi (`FNome`), non le proprietà; in Evaluate la riscrittura della 1.38.0 le
risolve. Un valore `<unavailable: …>` porta il messaggio di gdb (tipicamente memoria non accessibile su un
puntatore pendente).

## 28.24 Debug: una condizione sul breakpoint ferma lo stesso, o il breakpoint diventa invalido

Una condizione o un'espressione con una **proprietà con getter o una routine di un'altra unit**
(`Stream.Position = 3`, `T.Doubled`, `Twice(N)`): gdb non risolve per nome una routine di un'altra
compilation unit dal frame corrente ("No symbol … in current context", anche se `info functions` la elenca).
Dalla 1.41.1 il plugin la valuta per scope di file in modalità C (`'classes.pp'::GetPosition(Stream)`, nome
della unit che la *dichiara*, mai di un include — `'classesh.inc'::` fallisce) in un batch atomico fra
`language c` e `language pascal` (dalla 1.41.3; prima `auto`, vedi 28.25), e sostituisce il valore nel testo Pascal; una condizione così è decisa dal
plugin a ogni hit. Se compare ancora "No symbol", la routine è in un file che la PSI non vede come unit
(`PascalIncludes.declaringUnit`), o `case-sensitive off` non è attivo (gdb molto vecchio).

"… is a routine of the library unit classes.pp: the debugger does not call library routines": dalla 1.41.2 le
routine della RTL (file di libreria, `ProjectFileIndex.isInLibrary`) non vengono chiamate — su un
`TFileStream` `GetPosition` dava un numero casuale e **spostava** la posizione del file, perché il DWARF
della RTL installata descrive i parametri `Int64` di `FileSeek` come `LONGINT`. Le routine delle unit del
progetto, compilate con `-gw3`, restano chiamabili. Per uno stream in memoria i campi `FPosition`/`FSize`
si leggono direttamente.

Dalla 1.41.0 la condizione va a gdb (`-break-condition`) quando non contiene stringhe; con un letterale
stringa (`Nome = 'Rossi'`) è il plugin a deciderla a ogni hit, perché gdb non sa confrontare le stringhe di
fpc — una condizione così è più lenta di una numerica, ma funziona. "Condition not evaluable: …" come motivo
di un breakpoint invalido è il rifiuto del riscrittore (una chiamata non eseguibile) o di gdb (un nome
sconosciuto a quella riga). "The condition … could not be evaluated (…); stopping anyway" compare una volta
per breakpoint: la condizione si riferisce a qualcosa che gdb non valuta in quel frame (`Length`, una
proprietà con indice) e il breakpoint si comporta come incondizionato.

## 28.25 Debug: una condizione numerica ferma a ogni passaggio, o non ferma mai, e la variabile "resta" al valore confrontato

`Pos = 3` ferma a ogni iterazione e `Pos` legge sempre 3; `Pos <> 3` non ferma mai: gdb ha eseguito la
condizione con semantica C, dove `=` assegna e `<>` non esiste. Succede quando il linguaggio di gdb è `auto` al
momento in cui la condizione viene registrata prima del run: finché il programma non si ferma la prima volta
`show language` dice `auto; currently c` (il simbolo `main` di un eseguibile fpc è il codice di avvio della
RTL), e il plugin registra i breakpoint prima di `-exec-run`. Dalla 1.41.3 `GdbStartup` fissa `language pascal`
(modo manuale) e la parentesi C di `GdbEvaluation` torna a `pascal`, mai ad `auto`. Se ricompare: `GdbStartupTest`
e il test d'integrazione (`Result = 10` allo stop su `I = 1`) sono il primo controllo; `show language` prima del
run, nel log a debug (`gdb:` righe `~`), il secondo. Una condizione già registrata sotto `auto` non si ripara
cambiando lingua dopo: si rimuove e si rimette.

## 28.26 Debug: il programma non si ferma su un'eccezione, o si ferma su eccezioni che non interessano

Dalla 1.42.0 il debugger si ferma dove un'eccezione viene sollevata, gestita o no, grazie a un breakpoint su
`fpc_raiseexception`: l'elemento *Pascal Exceptions* del dialogo Breakpoints (Ctrl+Shift+F8), creato abilitato. Se non
si ferma: controllare che l'elemento sia abilitato (è per progetto); l'avviso "links no exception support" dice che
gdb non ha trovato `FPC_RAISEEXCEPTION` nell'eseguibile (nessuna unit con eccezioni linkata: non c'è nulla su cui
fermarsi). Se si ferma troppo — un ciclo che usa le eccezioni come controllo di flusso — disabilitare l'elemento o
impostarlo su *Suspend: none* per averne solo il log; un filtro per classe non c'è ancora (ROADMAP). Allo stop i frame
della RTL sopra il `raise` non sono elencati, è voluto; il frame mostrato è il primo che è un file del progetto su
disco (`PascalStepPolicy`), altrimenti il frame 1. Il nome della classe viene dalla VMT e il messaggio da
`^EXCEPTION(addr)^.FMESSAGE`: un oggetto che non discende da `Exception` ha il nome e nessun messaggio.

## 28.27 Debug: una lista mostra i campi invece degli elementi, o una data è un numero

Dalla 1.44.0 `TStringList`, `TList`, `TObjectList`, `TFPList`, `TFPObjectList` (e una `TStrings` che a run time è
una `TStringList`) si presentano come "TSTRINGLIST (3 items)" ed espandono gli elementi; i campi grezzi stanno nel
gruppo *Fields*. Se vedi ancora i campi: il tipo dichiarato non è fra questi (una `TList` che contiene una
`TObjectList` mostra puntatori; `TFPGList<T>`, `TDictionary`, `TCollection` non sono letti), oppure il conteggio
non è leggibile (lista non ancora creata: `nil` è mostrato come tale). Una data che resta un numero ha un tipo
che non si chiama `TDateTime`/`TDate`/`TTime` nel DWARF (un alias dell'utente, un `Double`): è il nome del tipo a
decidere, letto da `-var-create`. Un elemento di una object list che si mostra come puntatore ha una VMT
illeggibile (oggetto liberato) o un nome di classe non identificatore.

## 28.28 Diagramma: «Plugin to blame … The Read/Write lock is disallowed during paint», hover che lancia, canvas vuoto (2026.3)

Dalla 2026.3 il R/W lock è vietato dentro `paint()` e il Diagrams plugin costruisce i nodi proprio lì (CLAUDE.md
0-bis 18). Il sintomo nel log è una raffica di `SEVERE` «This thread requested read access, but it does not have
permission to use locks» con frame del plugin in `getIcon`, `isInCategory`, `getItemIcon`, `getName`, e due
«Unhandled exception in ExecutionInitiator(USER)» da `getNodeTooltip` nel `mouseMoved`. Dalla 1.44.1 tutto ciò che
il paint legge viene da `PascalDiagramPresentation`, riempita in `rebuild()`, e il tooltip prende la sua read
action. Se ricompare: cercare nel trace il metodo nostro più in alto — è un hook del paint che calcola invece di
leggere la cache — e il test da estendere è `PascalDiagramPaintPathTest` (pooled thread senza read action). Un
«Attempt to take read lock was reported» loggato da `EditorTabbedContainer` con un nostro frame sotto dice che
qualcuno ha chiamato `getIdentifyingElement()` (è una `ReadAction`) nel paint.

Non c'entra con il plugin, ma arriva nello stesso momento: all'avvio della 2026.3 l'IDE chiede «Cannot upload
plugin. Unable to identify where Active Mind Object Pascal was installed from. Choose where it came from to
receive updates» (log: `PluginUpdateSourceInitializer … not found in custom repositories and is not in the safe
list`). È la richiesta di una sorgente di aggiornamento per un plugin fuori Marketplace: rispondere *installed
from disk*. La soluzione definitiva è in ROADMAP (custom plugin repository o Marketplace).


## 28.29 Blaise: `Integer` «Cannot resolve», `with` errore di sintassi, «Blaise requires () for a call» — o il contrario in un progetto Free Pascal

**Sintomo.** Un file che compila è pieno di errori nell'editor: tipi come `Integer` o `Int32` non risolti,
`with`/`goto`/helper segnalati, oppure ogni chiamata senza parentesi marcata.

**Causa.** Dalla 1.47.0 l'editor legge il dialetto del **compilatore del progetto** (ADR-0005). Non è il file a
essere sbagliato: è *Settings → Tools → Free Pascal → Compiler* che dice Blaise per un progetto Free Pascal, o
viceversa. Un import PasBuild imposta il compilatore dal `<compilers>` di `project.xml` (lo mostra nel
riepilogo).

**Cosa fare.** Controllare quel campo prima di qualunque altra cosa. Se è giusto e il compilatore accetta la
forma, è un difetto della grammatica: riprodurlo con `blaise --check --source f.pas` (o `fpc -vew`) e una
fixture.

## 28.30 `fpcIntegrationTest` verde con meno test del previsto

**Sintomo.** BUILD SUCCESSFUL, ma i risultati contano 13 test e non 32.

**Causa.** Ogni classe è dietro la sua variabile (`FPC_EXECUTABLE`, `GDB_EXECUTABLE`, `PASBUILD_EXECUTABLE`,
`BLAISE_EXECUTABLE`) e senza di essa i test sono saltati con `assumeTrue`, non falliti.

**Cosa fare.** Impostarle tutte e quattro e contare il totale in `build/test-results/fpcIntegrationTest/*.xml`.

## 28.31 Pagina `.psp`: «A Pascal Server Page does not accept …», un nome sbagliato non segnalato, o tutto di un colore

**Sintomo.** In una pagina `with`, un insieme, un array a lunghezza fissa, un puntatore, `raise`, `for … in`
sono errori benché Free Pascal li compili; oppure un nome inesistente non è segnalato; oppure il file si apre come testo semplice.

**Causa.** (1) Una pagina la compila **l'interprete del server** (ramo `main`, scritto in Blaise), che legge un
sottoinsieme: l'editor segnala ciò che è stato misurato come rifiutato (elenco in `docs/HISTORY.md`, 2026-12-19).
Fino alla 1.51.0 il metro era Pascal Script (ramo `fpc` del server): un sito rimasto su quel ramo vede segnate
dalla 1.52.0 forme che lì compilano (`with`, insiemi, `array[0..3]`, `goto`, `Now`) e non segnate le classi,
che lì non compilano — per decisione (owner, 2026-12-19), non per difetto. (2) I nomi che il server dà alla pagina
(`Request`, `Response`, `Session`, `Server`, `Application`, `DB`, `Write`…) sono completati dalla 1.49.0, da una
copia della registrazione del server inclusa nel plugin; gli oggetti propri del sito e ciò che dichiara
`before.psp` no, quindi in una pagina un nome non risolto non viene mai segnalato — anche quando è un errore di
battitura. Se un membro che il server ha non compare nel popup, la copia è indietro rispetto al server
(`.claude/rules/psp.md` dice come confrontarle). (3) Il supporto alle pagine è
un modulo opzionale che richiede il supporto HTML dell'IDE; oppure un altro plugin ha preso l'estensione `psp`.

**Cosa fare.** (1) Riscrivere la forma come l'interprete la vuole (un `except` semplice al posto di `on E: T
do`, `array of` e `SetLength` al posto di un array a lunghezza fissa, `Result` al posto di `Exit(valore)`…); se il server compila una forma che l'editor segnala, è un difetto
della misura: rimisurare (`.claude/rules/psp.md`). (3) *Settings → Editor → File Types*: `*.psp` deve stare
sotto «Pascal Server Page».
