# Mappa delle registrazioni `plugin.xml`

Da `CLAUDE.md` Appendice A. Era una mappa progettuale, da aggiungere una extension alla volta; oggi
il descriptor reale ne contiene 24 ed è la fonte autorevole. Questo file resta utile per capire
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
