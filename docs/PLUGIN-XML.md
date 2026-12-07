# Mappa delle registrazioni `plugin.xml`

Da `CLAUDE.md` Appendice A. Era una mappa progettuale, da aggiungere una extension alla volta; oggi
il descriptor reale ne usa 48 (69 registrazioni), più `diagram.Provider` in `pascal-diagram.xml` e le sette registrazioni delle pagine in `pascal-psp.xml`, ed è la fonte
autorevole. Questo file resta utile per capire
*quale* extension point serve a una funzione, e per le note su quelli da non usare.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

# Appendice A — Registrazioni `plugin.xml` per milestone

Le registrazioni seguenti sono una mappa progettuale. Aggiungerle una alla volta soltanto quando la relativa classe esiste e ha test. Verificare sempre nomi e attributi dell'extension point sul target 2026.2.

## A.1 Milestone 1

```xml
<extensions defaultExtensionNs="com.intellij">
    <fileType
        name="Object Pascal"
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.lang.PascalFileType"
        fieldName="INSTANCE"
        extensions="pas;pp;p;lpr;dpr;dpk;inc"/>

    <lang.syntaxHighlighterFactory
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.editor.highlighting.PascalSyntaxHighlighterFactory"/>

    <colorSettingsPage
        implementation="com.activemind.intellij.pascal.editor.colors.PascalColorSettingsPage"/>
</extensions>
```

## A.2 Milestone 2

```xml
<extensions defaultExtensionNs="com.intellij">
    <lang.parserDefinition
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.parser.PascalParserDefinition"/>
</extensions>
```

## A.3 Milestone 3

```xml
<extensions defaultExtensionNs="com.intellij">
    <lang.commenter
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.editor.PascalCommenter"/>

    <lang.braceMatcher
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.editor.PascalBraceMatcher"/>

    <lang.foldingBuilder
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.editor.PascalFoldingBuilder"/>

    <lang.formatter
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.formatter.PascalFormattingModelBuilder"/>

    <langCodeStyleSettingsProvider
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.formatter.PascalLanguageCodeStyleSettingsProvider"/>

    <codeStyleSettingsProvider
        implementationClass="com.activemind.intellij.pascal.formatter.PascalCodeStyleSettingsProvider"/>

    <lang.structureViewFactory
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.navigation.PascalStructureViewFactory"/>
</extensions>
```

## A.4 Milestone 5–7

Le extension esatte per references spesso nascono direttamente da `PsiReference`/`PsiReferenceContributor`, mentre navigation e usages richiedono provider specifici.

```xml
<extensions defaultExtensionNs="com.intellij">
    <psi.referenceContributor
        language="Object Pascal"
        implementation="com.activemind.intellij.pascal.resolve.PascalReferenceContributor"/>

    <gotoSymbolContributor
        implementation="com.activemind.intellij.pascal.navigation.PascalGotoSymbolContributor"/>

    <lang.findUsagesProvider
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.refactoring.PascalFindUsagesProvider"/>

    <completion.contributor
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.completion.PascalCompletionContributor"/>

    <codeInsight.parameterInfo
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.completion.PascalParameterInfoHandler"/>
</extensions>
```

Per Quick Documentation usare l'extension/API moderna indicata dalla Documentation Target API 2026.2. Non registrare il vecchio `documentationProvider` senza prima verificarne lo stato.

Due registrazioni (1.33.0): `psiDocumentationTargetProvider` per le dichiarazioni (`PascalDocumentationTargetProvider`,
riceve l'elemento risolto) e `platform.backend.documentation.targetProvider` per i builtin
(`PascalBuiltinDocumentationTargetProvider`, riceve file e offset: `WriteLn` non ha un elemento da risolvere).
L'interfaccia `DocumentationTargetProvider` è pubblica (`@OverrideOnly` a livello di classe); solo il campo
`EP_NAME` è `@Internal` e non va usato — si registra dal descriptor (`docs/VERIFICATION.md` §4).

Il `typedHandler` (`PascalTypedHandler`) schedula Parameter Info su `(` e, dalla 1.34.0, il popup dei membri su
`.` con `scheduleAutoPopup(editor, CompletionType.BASIC, condition)`: la piattaforma da sola apre il popup solo
sui caratteri di identificatore.

## A.5 Milestone 8

```xml
<extensions defaultExtensionNs="com.intellij">
    <projectConfigurable
        id="com.activemind.intellij.pascal.toolchain"
        displayName="Free Pascal"
        parentId="tools"
        instance="com.activemind.intellij.pascal.toolchain.PascalToolchainConfigurable"/>

    <configurationType
        implementation="com.activemind.intellij.pascal.run.PascalRunConfigurationType"/>
</extensions>
```

Verificare il parent settings appropriato. Non scegliere `parentId` inesistente.

## A.6 Services

Preferire annotazioni/service API moderne quando documentate. Se si registra in XML:

```xml
<projectService
    serviceImplementation="com.activemind.intellij.pascal.project.PascalProjectService"/>
```

Un service:

- non deve fare lavoro pesante nel costruttore;
- non deve trattenere PSI;
- deve implementare `Disposable` solo quando necessario;
- deve usare coroutine scope del service secondo API pubblica;
- non deve essere un Kotlin `object`.

---

## A.7 Gerarchia delle classi e diagramma (1.13.0)

Due superfici sulla stessa informazione, registrate in due posti diversi **di proposito**.

### Nel descriptor principale

```xml
<stubIndex implementation="com.activemind.intellij.pascal.index.PascalAncestorIndex"/>

<typeHierarchyProvider
    language="Object Pascal"
    implementationClass="com.activemind.intellij.pascal.hierarchy.PascalTypeHierarchyProvider"/>
```

`typeHierarchyProvider` è dichiarato dalla piattaforma in `META-INF/LangExtensionPoints.xml`
(`intellij.platform.ide.impl.jar`) e il bean è `LanguageExtensionPoint`, quindi vuole `language` +
`implementationClass`. Le classi che serve estendere — `HierarchyProvider`,
`TypeHierarchyBrowserBase`, `HierarchyTreeStructure`, `HierarchyNodeDescriptor` — stanno in
`com.intellij.ide.hierarchy` e **non portano annotazioni di stato**: nessuna dipendenza da plugin,
nessuna licenza. È la ragione per cui questa registrazione sta qui e non nel modulo opzionale.

Esistono anche `methodHierarchyProvider` e `callHierarchyProvider`, non usati: una gerarchia di
chiamate richiede un indice delle chiamate che non c'è.

### Nel modulo opzionale `pascal-diagram.xml`

```xml
<depends optional="true" config-file="pascal-diagram.xml">com.intellij.diagram</depends>
```

```xml
<!-- pascal-diagram.xml -->
<diagram.Provider implementation="com.activemind.intellij.pascal.diagram.PascalUmlProvider"/>
```

### Nel modulo opzionale `pascal-psp.xml`

```xml
<depends optional="true" config-file="pascal-psp.xml">com.intellij.modules.xml</depends>
```

Le pagine Pascal Server Pages: `fileType` (`psp`), `lang.parserDefinition`, `lang.fileViewProviderFactory`,
`lang.syntaxHighlighterFactory`, `editorHighlighterProvider` (per file type) e `lang.formatter` sul linguaggio
«Pascal Server Pages», più un `annotator` registrato per «Object Pascal» — gli annotator si scelgono per lingua
dell'elemento, e gli elementi di una pagina sono di Pascal. È un **dialetto** di «Object Pascal»: ogni registrazione `language="Object
Pascal"` vale anche per le pagine, a meno che una di queste sei non la sostituisca — il `lang.formatter` c'è
proprio per non ereditare quello di Pascal. Opzionale perché l'albero HTML viene da `intellij.xml.*`.

Tre cose da non sbagliare (Diagrams):

1. **`com.intellij.diagram.Provider` è dichiarato dal plugin Diagrams**, non dalla piattaforma. Non
   può comparire nel descriptor principale: un extension point sconosciuto è un errore fatale del
   descriptor, non una riga ignorata.
2. **La dipendenza deve restare `optional`.** `com.intellij.diagram` dipende da
   `com.intellij.modules.jetbrains` (non da `modules.ultimate`: sono i suoi moduli di contenuto per
   linguaggio a richiederlo) ma incorpora `intellij.platform.commercial.verifier`, quindi è soggetto a
   licenza. Con `optional` il plugin si carica identico dove manca e perde solo il canvas; senza, non
   si carica affatto.
3. **In Gradle serve `bundledPlugin("com.intellij.diagram")`** dentro
   `dependencies { intellijPlatform { … } }`, altrimenti non compila.

Membri vietati, da non chiamare né sovrascrivere: `DiagramDataModel.getRemovedElements()` e
`.getRemovedEdges()` (`@ApiStatus.Experimental`), `DiagramNodeBase.getFQN()` (`@ApiStatus.Internal`).
Il nome qualificato si espone con `getQualifiedName()`.

L'azione che apre il diagramma è quella della piattaforma, `ShowUmlDiagram`: non ne registriamo una
nostra, perché sarebbe una seconda voce di menu per la stessa cosa.

---

## A.8 Le azioni di scrittura (1.15.0)

Tre operazioni, due registrazioni diverse, e la differenza conta.

### Nel descriptor principale, dentro il gruppo che già esisteva

```xml
<group id="Pascal.GenerateAccessors" class="…generate.PascalGenerateAccessorsGroup" popup="true">
    … le quattro voci degli accessori …
    <separator/>
    <action id="Pascal.NewField"        class="…generate.PascalNewFieldAction"/>
    <action id="Pascal.NewProperty"     class="…generate.PascalNewPropertyAction"/>
    <action id="Pascal.NewDerivedClass" class="…generate.PascalNewDerivedClassAction"/>
    <action id="Pascal.OverrideMethods"  class="…generate.PascalOverrideMethodsAction"/>  <!-- 1.17.0 -->
    <add-to-group group-id="StructureViewPopupMenu" anchor="last"/>
    <add-to-group group-id="GenerateGroup" anchor="last"/>
</group>
```

Due note che un lettore futuro si risparmia di riscoprire:

1. **L'id del gruppo resta `Pascal.GenerateAccessors`** anche se il gruppo non fa più solo accessori.
   Un id di azione è ciò a cui si riferisce la keymap personalizzata di un utente: rinominarlo per
   leggere meglio nel codice gli toglierebbe la scorciatoia senza dirglielo.
2. **La visibilità del gruppo guarda due famiglie.** Le voci degli accessori vogliono un *campo*
   selezionato, le tre nuove solo una *classe*. Testare il campo da solo — come faceva fino al 1.15.0 —
   nascondeva "New Field" esattamente sulle classi che non ne hanno ancora.

### Nel provider del diagramma, non in XML

Le stesse tre operazioni sul canvas **non** sono `<action>`: sono restituite da
`DiagramProvider.getNodeIntentionActions()` come `DiagramNodeIntentionAction`, perché è il gancio che
la piattaforma interroga per il menu di un nodo.

**Tutte e tre sovrascrivono `isUndoable = false`**, e questo non è un dettaglio:
`DiagramAction.isUndoable` restituisce `true` di default, e `actionPerformed` di conseguenza (a) esegue
il passo di preparazione dentro una `ReadAction` — sotto la quale un dialogo modale non si mostra — e
(b) avvolge l'azione in un `WriteCommandAction` proprio. Qui il dialogo deve venire prima e il write
command deve aprirsi dopo, o un `Ctrl+Z` annulla l'essere stati interrogati invece della generazione.

Le tre azioni di compressione (1.14.0) sovrascrivono lo stesso `isUndoable` per la ragione opposta: non
modificano nulla, e una modifica di sola presentazione non deve prendere un write lock.

### A.8-bis Il menu contestuale del diagramma (1.15.1)

`getNodeIntentionActions()` espone le azioni di un nodo tramite `Uml.NodeIntentions`, che è
`use-shortcut-of="ShowIntentionActions"` — **`Alt+Enter`**, non il clic destro. Una funzionalità
raggiungibile solo così è consegnata a metà.

Il clic destro del diagramma è il gruppo `UML.DefaultGraphPopup`, e agganciarvi il nostro sottomenu
richiede due cose:

```xml
<!-- in pascal-diagram.xml, MAI nel descriptor principale: il gruppo è del plugin Diagrams -->
<reference ref="Pascal.GenerateAccessors">
    <add-to-group group-id="UML.DefaultGraphPopup" anchor="first"/>
</reference>
```

e la pubblicazione della selezione, perché **il diagramma non espone `PSI_ELEMENT_ARRAY`** (nessuna
classe del plugin uml la menziona) mentre le nostre azioni la leggono:

```kotlin
override fun uiDataSnapshot(sink: DataSink, nodes: List<DiagramNode<PsiElement>>, builder: DiagramBuilder) {
    super.uiDataSnapshot(sink, nodes, builder)
    sink.lazy(PlatformCoreDataKeys.PSI_ELEMENT_ARRAY) { nodes.map { it.identifyingElement }.toTypedArray() }
}
```

`UmlFileEditorImpl` consuma quell'hook. `DataSink` è `@NonExtendable`: si chiama, non si implementa —
nemmeno in un test (§4.5).

## A.9 Postfix completion (1.18.0)

```xml
<codeInsight.template.postfixTemplateProvider
    language="Object Pascal"
    implementationClass="com.activemind.intellij.pascal.completion.postfix.PascalPostfixTemplateProvider"/>
```

Un `LanguageExtensionPoint` della piattaforma (`PlatformExtensionPoints.xml`), non del plugin Java. Il
motore (`PostfixLiveTemplate`) fa tutto: calcola la chiave leggendo a ritroso dal caret fino al `.`,
copia il file senza la chiave, chiama `provider.preCheck` sulla copia, chiede a ogni template
`isApplicable` e, su Tab, espande sul file vero. Le voci compaiono nel popup di completamento **solo in
auto-popup** (`PostfixTemplatesCompletionProvider.isCompletionEnabled`): un Ctrl+Space esplicito non le
mostra con le impostazioni di default, quindi i test di "offerto / non offerto" passano da
`PostfixLiveTemplate.isApplicableTemplate`, non da `completeBasic()`.

Tre cose verificate con `javap` su 2026.2.0.1, da non riscoprire:

1. `PostfixTemplateProvider`, `PostfixTemplate`, `PostfixTemplateWithExpressionSelector`,
   `StringBasedPostfixTemplate` e `PostfixTemplateExpressionSelectorBase` sono **puliti a livello di
   classe**; `@Experimental` sta solo sui membri `prepareCopyForModCommand`, `createModExpander`,
   `isApplicableForModCommand`, che non vanno sovrascritti.
2. Il costruttore a cinque argomenti di `StringBasedPostfixTemplate` è `(name, key, example, selector,
   provider)` e **la chiave porta il punto**. Letto come `(id, name, example, …)` produce un template con
   chiave `if` che il motore, cercando `.if`, non trova mai — e nessun errore lo dice.
3. `Template.setToIndent(false)` esiste senza getter (niente sintassi a proprietà in Kotlin). Con
   l'indentazione del motore attiva, la riga vuota dopo `then` finiva a colonne diverse a seconda di ciò
   che seguiva; il plugin la calcola da sé dal rigo dello statement e spegne sia `toIndent` sia
   `toReformat`.

## A.10 Safe Delete (1.19.0)

```xml
<refactoring.safeDeleteProcessor
    implementation="com.activemind.intellij.pascal.refactoring.PascalSafeDeleteProcessorDelegate"/>
```

più `RefactoringSupportProvider.isSafeDeleteAvailable` nel provider già registrato: è ciò che
`SafeDeleteProcessor.validElement` consulta prima di offrire la voce. Il processor della piattaforma fa
ricerca (`ReferencesSearch`), dialogo dei conflitti, usage view e cancellazione; il delegate dice cosa
cercare, cosa cancellare in più e l'unico uso che una ricerca non vede.

Verificato con `javap` su 2026.2.0.1: `SafeDeleteProcessorDelegateBase`, `SafeDeleteProcessor` (statici
`findGenericElementUsages`, `getDefaultInsideDeletedCondition`) e `NonCodeUsageSearchInfo` sono pubblici
e puliti; i due `findConflicts` **senza** `MultiMap` sono deprecati e non vanno sovrascritti, quello a
quattro argomenti è l'unico che `preprocessUsages` chiama.

Due fatti che hanno deciso l'implementazione:

1. **La piattaforma cancella con `PsiElement.delete()`**, un elemento alla volta. Per una dichiarazione
   Pascal il nodo nominato non è tutto il testo: il `declaration` wrapper, il `memberDecl` wrapper, la
   sezione `const` rimasta vuota. `PascalStubbedNamedElementImpl.delete()` delega a
   `psi/impl/PascalDeletion.unitOf`, che sale al wrapper giusto; il `;` è dentro il nodo per grammatica.
   La riga che segue l'elemento cancellato viene reindentata dalla piattaforma tramite il formatter.
2. **La ricerca usi era già case-insensitive per caso**: `CachesBasedRefSearcher` passa
   `Language.isCaseSensitive()`, che senza base language è `false`. `PascalLanguage` ora lo dichiara
   esplicitamente; il commento che diceva "la piattaforma non ha un flag" era sbagliato.

## A.11 Move declaration (1.20.0)

```xml
<intentionAction>
    <language>Object Pascal</language>
    <className>com.activemind.intellij.pascal.refactoring.PascalMoveToInterfaceIntention</className>
    <category>Object Pascal</category>
</intentionAction>
```

e il gemello `PascalMoveToImplementationIntention`. Prime `intentionAction` del plugin: ciascuna vuole
`intentionDescriptions/<ClassName>/description.html` (il DevKit lo pretende) con `before.pas.template` e
`after.pas.template` accanto.

Due fatti verificati con `javap` su 2026.2.0.1:

1. `PsiElementBaseIntentionAction` (package pubblico, documentata nell'SDK) estende
   `codeInsight.intention.impl.BaseIntentionAction`: si estende la classe pubblica, non quella `impl`.
2. **La preview di default è vuota per un'intention con `startInWriteAction() = false`**: un'azione che
   non parte in write action potrebbe mostrare un dialogo, e la piattaforma non la esegue sulla copia.
   Le due intention la forniscono con `generatePreview(project, editor, file)`: pianificano sulla copia,
   applicano gli edit al suo `fileDocument` e ritornano `IntentionPreviewInfo.DIFF`. La ricerca usi è
   saltata sulla copia (cercherebbe nel progetto vero un elemento della copia).

## A.12 Move to another unit (1.25.0)

```xml
<refactoring.moveHandler
    implementation="com.activemind.intellij.pascal.refactoring.PascalMoveToUnitHandler"/>
```

EP `com.intellij.refactoring.moveHandler` (interfaccia `com.intellij.refactoring.move.MoveHandlerDelegate`,
dichiarato in `META-INF/RefactoringLangExtensionPoints.xml` di `intellij.platform.ide.impl.jar`). La classe
sta in `intellij.platform.lang.impl.jar` ma nel package pubblico `com.intellij.refactoring.move`, documentato
nell'SDK, e `javap` la dà pulita a livello di classe. Si sovrascrive `canMove(PsiElement[], PsiElement,
PsiReference)`: il 2-arg è `@Deprecated`. `tryToMove` gestisce il percorso dall'editor (F6) per intero —
chooser della unit, poi processor — e ritorna `true`, così `MoveHandler` non cerca un contenitore di
destinazione per noi; `doMove` serve il percorso da Project View con un file come destinazione. Il processor
è un `BaseRefactoringProcessor` proprio, come Change Signature (A. — nessun EP: `getChangeSignatureHandler`
del `lang.refactoringSupport`).

## A.13 Il debugger (1.37.0, 1.42.0)

```xml
<programRunner
    implementation="com.activemind.intellij.pascal.debugger.PascalDebugRunner"/>

<xdebugger.breakpointType
    implementation="com.activemind.intellij.pascal.debugger.PascalLineBreakpointType"/>
<xdebugger.breakpointType
    implementation="com.activemind.intellij.pascal.debugger.PascalExceptionBreakpointType"/>  <!-- 1.42.0 -->
```

EP `com.intellij.programRunner` (interfaccia `com.intellij.execution.runners.ProgramRunner`, dichiarato in
`META-INF/LangExtensionPoints.xml` di `intellij.platform.ide.impl.jar`): `PascalDebugRunner` estende
`GenericProgramRunner` e risponde solo a `DefaultDebugExecutor.EXECUTOR_ID` su una `PascalRunConfiguration`;
Run resta al runner di default della piattaforma. `doExecute(RunProfileState, ExecutionEnvironment)` — non
l'overload a quattro argomenti, `ScheduledForRemoval` — compila, avvia gdb e apre la sessione con
`XDebuggerManager.newSessionBuilder(starter).environment(env).startSession()`, perché
`startSession(env, starter)` è deprecato (`docs/VERIFICATION.md` §4).

EP `com.intellij.xdebugger.breakpointType` (classe base `com.intellij.xdebugger.breakpoints.XBreakpointType`,
dichiarato in `intellij.platform.debugger.content.xml` dentro `intellij.platform.debugger.jar`, parte di
`com.intellij.modules.platform`): `PascalLineBreakpointType` con id `pascal-line` (`XLineBreakpointType`);
`canPutAt` accetta le righe non vuote e non commento dei file Pascal, il resto lo decide gdb. Dalla 1.42.0 lo
stesso EP registra `PascalExceptionBreakpointType` (id `pascal-exception`, `XBreakpointType` senza riga, con
`createDefaultBreakpoint`: l'elemento *Pascal Exceptions*, abilitato). L'editor delle espressioni
(`PascalDebuggerEditorsProvider`, frammento di codice dalla 1.43.0) non è un EP: lo restituisce
`getEditorsProvider` dei tipi e del processo. Nessun nuovo `<depends>`.

I test (`PascalDebugRunnerTest`, `PascalLineBreakpointTypeTest`, `PascalExceptionBreakpointTypeTest`) ottengono
le tre registrazioni dalla piattaforma —
`ProgramRunner.getRunner`, `XDebuggerUtil.findBreakpointType` — non per costruzione: una registrazione
mancante è il difetto che un'istanza fatta a mano non vede.


## A.14 PasBuild (1.45.0, ADR-0004)

```xml
<extensions defaultExtensionNs="com.intellij">
    <configurationType implementation="…pasbuild.PasBuildRunConfigurationType"/>
    <runConfigurationProducer implementation="…pasbuild.PasBuildRunConfigurationProducer"/>
    <editorNotificationProvider implementation="…pasbuild.PasBuildEditorNotificationProvider"/>
</extensions>

<applicationListeners>
    <listener class="…pasbuild.PasBuildProjectFileListener"
              topic="com.intellij.openapi.vfs.newvfs.BulkFileListener"/>
</applicationListeners>

<action id="Pascal.ImportPasBuildProject" class="…pasbuild.PasBuildImportAction"/>   <!-- in ToolsMenu -->
```

- La libreria «PasBuild Dependencies» **non** ha una registrazione sua: la serve lo stesso
  `additionalLibraryRootsProvider` della RTL (`PascalLibraryRootsProvider`), come seconda `SyntheticLibrary`.
- `PasBuildSettings` è un `@Service(PROJECT)` con `@State` in `pascal.xml`: nessuna voce XML.
- Il listener è **di applicazione** perché `VFS_CHANGES` è un topic di applicazione; fa un confronto di nome
  sugli eventi e chiede a `EditorNotifications` di rivalutare i banner dei progetti aperti. È il primo
  `<applicationListeners>` del descriptor.
- Il banner non importa mai: offre l'azione (§27.4).
