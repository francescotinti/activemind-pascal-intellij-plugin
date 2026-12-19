# Visione e ambito funzionale

Da `CLAUDE.md` §1 e §3: a chi serve il plugin, quali dialetti e tipi di file copre, quali costrutti
deve coprire il parser e cosa è stato deliberatamente escluso.

Questo documento descrive l'**ambito**, non lo stato: cosa è implementato sta in
`docs/GRAMMAR-COVERAGE.md`, cosa resta in `docs/ROADMAP.md`.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

# 1. Visione del prodotto

## 1.1 Obiettivo

Realizzare un supporto Object Pascal moderno e nativo dentro IntelliJ IDEA, con un'esperienza coerente con gli altri linguaggi JetBrains:

- riconoscimento dei file Pascal;
- lexer e parser robusti;
- PSI navigabile;
- evidenziazione sintattica e semantica;
- Structure View;
- ricerca di classi, routine e simboli;
- Go to Declaration/Definition;
- Find Usages;
- Rename sicuro;
- completamento;
- parameter info;
- documentazione rapida;
- formatter;
- inspections e quick fixes;
- compilazione ed esecuzione tramite FPC;
- importazione dei progetti Lazarus;
- progetti PasBuild (`project.xml`) e compilazione con Blaise — consegnati nella 1.47.0 (ADR-0004): PasBuild
  con FPC, Blaise come toolchain, il dialetto Blaise letto nei progetti che lo usano (ADR-0005);
- debug tramite GDB/MI e XDebugger — consegnato dalla 1.37.0 su Linux x86_64 (ADR-0003); LLDB/macOS e
  Windows in fasi successive.

## 1.2 Utente primario

Sviluppatore abituato a IntelliJ IDEA, PhpStorm, PyCharm, GoLand, RustRover o altri IDE JetBrains, che vuole:

- scrivere applicazioni CLI e librerie in Free Pascal;
- lavorare su programmi composti da molte unit;
- mantenere progetti Lazarus senza rinunciare all'ecosistema JetBrains;
- usare Git, terminale, diff, AI coding, refactoring e navigazione della piattaforma IntelliJ.

## 1.3 Principi di prodotto

1. **Correttezza prima della quantità di feature.**
2. **Prestazioni incrementali:** nessuna scansione completa del progetto durante digitazione ordinaria.
3. **Tolleranza agli errori:** il parser deve restare utile mentre il file è incompleto.
4. **Case-insensitivity Pascal:** risoluzione e indici devono rispettare la semantica del linguaggio.
5. **FPC come fonte finale di verità:** non duplicare il compilatore dove non necessario.
6. **API pubbliche JetBrains soltanto.**
7. **Funzionalità progressive:** ogni release deve essere usabile senza attendere il completamento dell'intera roadmap.
8. **Compatibilità riproducibile:** versioni e build pinning espliciti.
9. **Nessun lock-in del progetto Pascal:** il codice deve continuare a compilare da terminale.
10. **Testing su codice reale:** oltre alle fixture, usare corpus open source con licenze compatibili.

---

# 3. Ambito funzionale

## 3.1 Dialetti supportati inizialmente

Priorità:

1. Free Pascal in `{$mode objfpc}`;
2. Free Pascal in `{$mode delphi}`;
3. sintassi comune Object Pascal;
4. estensioni FPC più diffuse;
5. compatibilità Delphi sorgente dove non richiede SDK o form designer proprietari;
6. Blaise (ADR-0004): un dialetto a sé — niente `{$mode}`, niente `with`, stringhe UTF-8 0-based, lambda,
   blocchi di testo `'''`. Dalla 1.47.0 è letto **solo nei progetti il cui compilatore è Blaise** (ADR-0005),
   nei due sensi: ciò che Blaise aggiunge si legge, ciò che non ha è un errore, e i nomi forniti dal
   compilatore sono i suoi. In un progetto Free Pascal quelle forme restano errori di sintassi.

Da non promettere nella prima release:

- piena compatibilità con tutte le versioni Delphi;
- risoluzione completa di DCU proprietarie;
- compilazione con `dcc32`, `dcc64` o toolchain Embarcadero;
- supporto visuale DFM/LFM;
- designer GUI;
- debugger completo (dalla 1.37.0 c'è un debugger GDB su Linux x86_64; thread, filtri per classe delle
  eccezioni, hit count, macOS e Windows non ancora — `docs/ROADMAP.md`);
- cross-compilation guidata per ogni target;
- parser binario di PPU;
- compatibilità ISO Pascal completa e indipendente da FPC.

## 3.2 Tipi di file

Prima release:

- `.pas`
- `.pp`
- `.p`
- `.lpr`
- `.dpr`
- `.dpk`
- `.inc`

Fasi successive:

- `.lpi`
- `.lpk`
- `.lfm`
- `.dfm`
- `.cfg`
- `project.xml` di PasBuild (letto come progetto, ADR-0004; resta un file XML per l'editor);
- `.psp`, le pagine Pascal Server Pages — consegnate nella 1.48.0: HTML e Pascal insieme nell'editor, giudicate
  da ciò che l'interprete del server compila (ramo `main`, dalla 1.52.0; prima Pascal Script). Il server che le esegue è un progetto a parte e resta fuori ambito, come
  l'esecuzione o il debug di una pagina dall'IDE;
- eventuali manifest/package metadata FPC.

Gli include `.inc` sono frammenti contestuali. In assenza del contesto includente, il parser deve fornire highlighting e un PSI parziale senza produrre una cascata incontrollata di errori.

## 3.3 Costrutti linguistici minimi

Il lexer/parser deve evolvere per coprire:

- `program`, `unit`, `library`, `package`;
- `interface`, `implementation`, `initialization`, `finalization`;
- clausole `uses`, incluso `UnitName in 'path.pas'`;
- `label`, `const`, `resourcestring`, `type`, `var`, `threadvar`;
- procedure e funzioni globali, metodi, routine annidate;
- parametri `const`, `var`, `out`, `constref`;
- calling conventions e direttive di routine;
- overload, override, virtual, dynamic, abstract, static, inline, external, forward;
- classi, object, record, object record, class record;
- interfacce;
- ereditarietà e implementazione di interfacce;
- visibilità `strict private`, `private`, `strict protected`, `protected`, `public`, `published`, `automated`;
- campi, metodi, proprietà e indici;
- enumerazioni, set, array statici e dinamici;
- puntatori e riferimenti a routine;
- alias e tipi distinti;
- generics FPC (`generic`/`specialize`) e sintassi Delphi;
- class/record/type helpers;
- operator overloading;
- eccezioni;
- `begin/end`, `if/then/else`, `case`, `for`, `while`, `repeat/until`, `with`, `try/except/finally`, `raise`, `goto`;
- espressioni, accesso ai membri, chiamate, cast, dereferenziazione, indirizzi;
- `asm ... end`;
- attributi e direttive del compilatore;
- include e compilazione condizionale;
- nomi di unit con punti;
- identificatori escaped, ove previsti dal dialetto.

## 3.4 Commenti, stringhe e letterali

Supportare almeno:

- commenti `{ ... }`;
- commenti `(* ... *)`;
- commenti `// ...`;
- compiler directives `{$...}` e `(*$...*)` come token distinti dai commenti ordinari;
- stringhe delimitate da apostrofo;
- apostrofi raddoppiati nelle stringhe;
- concatenazione di stringhe e codici carattere;
- numeri decimali, esadecimali, binari e ottali secondo FPC;
- reali ed esponenti;
- separatori e suffissi specifici del dialetto, solo quando verificati con FPC.

## 3.5 Non-obiettivi dell'MVP

L'MVP non deve includere:

- designer visuale;
- debugger (fuori dall'MVP; consegnato dopo, dalla 1.37.0 — ADR-0003);
- refactoring strutturali complessi;
- piena inferenza di tipo su ogni feature del linguaggio;
- importazione mutabile dei file Lazarus;
- Marketplace publishing;
- supporto Delphi binario;
- analisi di PPU;
- AI proprietaria integrata nel plugin.
