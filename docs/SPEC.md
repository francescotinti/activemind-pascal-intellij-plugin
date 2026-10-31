# docs/SPEC.md — Bootstrap e milestone

Questo file raccoglie le sezioni **§6–§19** e **§31–§32** della specifica originale, spostate da
`CLAUDE.md` il 2026-10-31. Il testo è quello originale, con le sole correzioni fattuali segnalate
inline come citazioni (`>`) e le due regole riallineate all'errata di `CLAUDE.md` §0-bis.

**Come leggerlo.** È in gran parte **storia**: le milestone 0–10 sono consegnate (versione 1.11.0),
la 11 è in corso, la 12 non è iniziata. Vale come riferimento su *perché* una cosa è fatta così e
su quali criteri di accettazione erano stati fissati — non come piano di lavoro. Il piano aperto è
in `ROADMAP.md`; il contratto che vincola ogni task è in `CLAUDE.md`.

Le regole operative di `CLAUDE.md` (§0, §0-bis, §2, §4, §5, §20–§30 e le appendici) **prevalgono su
questo file** dove differiscono.

---

# 6. Bootstrap esatto del progetto

Questa sezione descrive la configurazione iniziale. Se una firma DSL è cambiata, Claude Code deve verificare la documentazione ufficiale del target e fare il minimo adattamento, annotandolo in `docs/HISTORY.md`.

## 6.1 `settings.gradle.kts`

```kotlin
import org.gradle.api.initialization.resolve.RepositoriesMode
import org.jetbrains.intellij.platform.gradle.extensions.intellijPlatform

pluginManagement {
    repositories {
        gradlePluginPortal()
        mavenCentral()
    }

    plugins {
        id("org.jetbrains.kotlin.jvm") version "2.4.10"
        id("org.jetbrains.intellij.platform") version "2.18.1"
        id("org.jetbrains.intellij.platform.grammarkit") version "2.18.1"
    }
}

plugins {
    id("org.gradle.toolchains.foojay-resolver-convention") version "1.0.0"
    id("org.jetbrains.intellij.platform.settings") version "2.18.1"
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)

    repositories {
        mavenCentral()

        intellijPlatform {
            defaultRepositories()
        }
    }
}

rootProject.name = "object-pascal-intellij"
```

## 6.2 `gradle.properties`

> **Snapshot della milestone 0, non lo stato corrente.** Il file reale è a `1.11.0`, con
> `pluginName=Active Mind Object Pascal` più `pluginVendorEmail`/`pluginVendorUrl`. Leggere
> `gradle.properties`, non questo blocco.

```properties
pluginGroup=com.activemind.intellij.pascal
pluginVersion=0.1.0-SNAPSHOT
pluginId=com.activemind.pascal
pluginName=Object Pascal
pluginVendor=Active Mind

platformVersion=2026.2.0.1
pluginSinceBuild=262

kotlin.stdlib.default.dependency=false

org.gradle.caching=true
org.gradle.configuration-cache=true
org.gradle.parallel=true
org.gradle.jvmargs=-Xmx3g -Dfile.encoding=UTF-8
```

Se un task del plugin JetBrains non è ancora configuration-cache compatible, non disabilitare globalmente il controllo senza prima:

1. riprodurre l'errore;
2. verificare l'issue upstream;
3. annotare l'eccezione;
4. limitare l'eventuale workaround al task interessato.

## 6.3 `build.gradle.kts`

> **Snapshot della milestone 0, non lo stato corrente.** Il file reale è di ~360 righe e aggiunge
> wiring delle grammatiche, firma e pubblicazione, patch del changelog nel descriptor e i task
> `fpcIntegrationTest`, `fetchCorpus`, `corpusTest`.

```kotlin
import org.jetbrains.intellij.platform.gradle.IntelliJPlatformType
import org.jetbrains.intellij.platform.gradle.TestFrameworkType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    kotlin("jvm")
    id("org.jetbrains.intellij.platform")
    id("org.jetbrains.intellij.platform.grammarkit")
}

group = providers.gradleProperty("pluginGroup").get()
version = providers.gradleProperty("pluginVersion").get()

val platformVersion = providers.gradleProperty("platformVersion")
val pluginId = providers.gradleProperty("pluginId")
val pluginName = providers.gradleProperty("pluginName")
val pluginVendor = providers.gradleProperty("pluginVendor")
val pluginSinceBuild = providers.gradleProperty("pluginSinceBuild")

dependencies {
    intellijPlatform {
        intellijIdea(platformVersion)
        testFramework(TestFrameworkType.Platform)
    }

    testImplementation("junit:junit:4.13.2")
}

java {
    toolchain {
        languageVersion.set(JavaLanguageVersion.of(25))
    }
}

kotlin {
    jvmToolchain(25)

    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_25)
    }
}

intellijPlatform {
    pluginConfiguration {
        id = pluginId
        name = pluginName
        version = providers.gradleProperty("pluginVersion")

        ideaVersion {
            sinceBuild = pluginSinceBuild
            untilBuild = provider { null }
        }

        vendor {
            name = pluginVendor
        }
    }

    pluginVerification {
        ides {
            create(IntelliJPlatformType.IntellijIdea, platformVersion)
        }
    }
}

tasks {
    test {
        useJUnit()
    }
}
```

Questa è intenzionalmente la configurazione della **milestone 0**: il subplugin GrammarKit è disponibile, ma i task di generazione non sono ancora collegati alla compilazione. In questo modo il plugin vuoto può essere costruito prima che esistano `Pascal.flex` e `Pascal.bnf` validi.

### 6.3.1 Attivazione dei generatori nelle milestone lexer/parser

> Questo wiring è **attivo** da quando esistono `Pascal.flex` e `Pascal.bnf`. La sezione resta come
> documentazione di *come* è cablato e di quali attributi evitare.

Quando Task 4 crea un file `Pascal.flex` valido e Task 5 crea un file `Pascal.bnf` valido, aggiungere al medesimo `build.gradle.kts`:

```kotlin
sourceSets {
    main {
        java {
            srcDir(tasks.generateLexer.flatMap { it.targetRootOutputDir })
            srcDir(tasks.generateParser.flatMap { it.targetRootOutputDir })
        }
    }
}

tasks {
    generateLexer {
        sourceFile.set(file("src/main/grammar/Pascal.flex"))
        packageName.set("com.activemind.intellij.pascal.lexer")
    }

    generateParser {
        sourceFile.set(file("src/main/grammar/Pascal.bnf"))
    }

    compileJava {
        dependsOn(generateLexer, generateParser)
    }

    compileKotlin {
        dependsOn(generateLexer, generateParser)
    }
}
```

Regole:

- usare `targetRootOutputDir`, non il legacy `targetOutputDir`;
- per dirigere l'output usare `targetRootOutputDir`; i veri attributi legacy da evitare sono `targetOutputDir` (lexer) e `targetFile`. NOTA (correzione verificata, `docs/VERIFICATION.md` §3): `pathToParser` e `pathToPsiRoot` NON sono legacy, sono attributi correnti;
- lasciare le root predefinite e separate sotto `build/generated/sources/`;
- dichiarare esplicitamente le dipendenze di `compileJava` e `compileKotlin` dai generatori;
- definire package, parser class e package PSI nel file `.flex` e negli attributi radice del `.bnf`;
- non collegare `generateLexer` a `generateParser`: i due task sono indipendenti;
- dopo l'attivazione, `./gradlew clean test buildPlugin` deve rigenerare tutto partendo da zero.

### Nota sulla DSL

Le proprietà `Provider<String>` sono preferite per configurazione lazy. Qualora una specifica overload del plugin `2.18.1` non accetti il provider in un punto, usare `.get()` solo in quel punto e documentare la ragione. Non convertire indiscriminatamente tutta la configurazione in valori eager.

## 6.4 Gradle Wrapper

Generare il wrapper con Gradle 9.5.0 e fissare il checksum ufficiale della distribuzione binaria:

```bash
gradle wrapper \
  --gradle-version 9.5.0 \
  --distribution-type bin \
  --gradle-distribution-sha256-sum 553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746
```

Il file `gradle/wrapper/gradle-wrapper.properties` deve contenere almeno valori equivalenti a:

```properties
distributionUrl=https\://services.gradle.org/distributions/gradle-9.5.0-bin.zip
distributionSha256Sum=553c78f50dafcd54d65b9a444649057857469edf836431389695608536d6b746
```

Verificare inoltre che `gradle/wrapper/gradle-wrapper.jar` corrisponda al wrapper ufficiale Gradle 9.5.0. SHA-256 atteso:

```text
497c8c2a7e5031f6aa847f88104aa80a93532ec32ee17bdb8d1d2f67a194a9c7
```

Linux/macOS:

```bash
sha256sum gradle/wrapper/gradle-wrapper.jar
```

PowerShell:

```powershell
(Get-FileHash gradle/wrapper/gradle-wrapper.jar -Algorithm SHA256).Hash.ToLower()
```

Se si aggiorna un wrapper esistente, eseguire di nuovo il task `wrapper` con il nuovo wrapper per aggiornare in modo coerente script e JAR, poi ricontrollare entrambi i checksum.

Versionare:

- `gradlew`;
- `gradlew.bat`;
- `gradle-wrapper.jar`;
- `gradle-wrapper.properties`.

## 6.5 `plugin.xml` minimo della milestone 0

> **Snapshot della milestone 0, non lo stato corrente.** Il descriptor reale è di ~360 righe con 24
> registrazioni di extension; l'Appendice A ne è la mappa.

```xml
<idea-plugin>
    <id>com.activemind.pascal</id>
    <name>Object Pascal</name>
    <vendor>Active Mind</vendor>

    <description><![CDATA[
        Native Object Pascal and Free Pascal language support
        for IntelliJ IDEA.
    ]]></description>

    <depends>com.intellij.modules.platform</depends>

    <resource-bundle>messages.PascalBundle</resource-bundle>
</idea-plugin>
```

Registrare le extension soltanto quando le classi esistono e sono testate. Non inserire nel file XML classi segnaposto.

## 6.6 Bundle messaggi

`src/main/resources/messages/PascalBundle.properties`:

```properties
plugin.name=Object Pascal
filetype.description=Object Pascal source file
settings.toolchain.title=Free Pascal
run.configuration.name=Free Pascal
```

`PascalBundle.kt`:

```kotlin
package com.activemind.intellij.pascal

import com.intellij.DynamicBundle
import org.jetbrains.annotations.PropertyKey

private const val BUNDLE = "messages.PascalBundle"

object PascalBundle : DynamicBundle(BUNDLE) {
    @JvmStatic
    fun message(
        @PropertyKey(resourceBundle = BUNDLE) key: String,
        vararg params: Any
    ): String = getMessage(key, *params)
}
```

Non usare `object` per classi istanziate dalla piattaforma tramite `plugin.xml`. `object` è ammesso per utility come il resource bundle.

## 6.7 `.gitignore`

```gitignore
.gradle/
.kotlin/
build/
out/
.idea/
!.idea/icon.svg
*.iml

sandbox/
run/
.intellijPlatform/

# FPC/Lazarus output
*.o
*.ppu
*.a
*.so
*.dll
*.dylib
*.exe
*.compiled
lib/
units/

# Local configuration
local.properties
.env
.env.*
```

Verificare prima di ignorare genericamente `lib/` o `units/`: se il repository usa queste directory per sorgenti o fixture, sostituire le regole con path più specifici.

## 6.8 Prima build attesa

Linux/macOS:

```bash
./gradlew --version
./gradlew clean
./gradlew tasks
./gradlew test
./gradlew verifyPluginProjectConfiguration
./gradlew verifyPluginStructure
./gradlew buildPlugin
```

Windows PowerShell:

```powershell
.\gradlew.bat --version
.\gradlew.bat clean
.\gradlew.bat tasks
.\gradlew.bat test
.\gradlew.bat verifyPluginProjectConfiguration
.\gradlew.bat verifyPluginStructure
.\gradlew.bat buildPlugin
```

Criterio di accettazione milestone 0:

- Gradle usa Java 25;
- la dipendenza IDEA `2026.2.0.1` viene risolta;
- `test` passa;
- `verifyPluginProjectConfiguration` passa senza errori bloccanti;
- `verifyPluginStructure` passa;
- `buildPlugin` produce uno ZIP sotto `build/distributions`;
- `runIde` apre una sandbox 2026.2.0.1 senza eccezioni del plugin.


# 7. Milestone 0 — Ricognizione e fondazioni

## 7.1 Obiettivo

Creare un repository riproducibile e dimostrare che un plugin vuoto può essere compilato, verificato, eseguito in sandbox e installato localmente su IntelliJ IDEA 2026.2.0.1.

## 7.2 Attività, nell'ordine

1. creare il repository;
2. aggiungere `CLAUDE.md`;
3. scegliere e documentare il nome provvisorio;
4. inserire la configurazione Gradle della sezione 6;
5. generare il wrapper 9.5.0;
6. creare il `plugin.xml` minimo;
7. creare un test smoke che carica il plugin;
8. eseguire `runIde`;
9. eseguire `buildPlugin`;
10. installare lo ZIP in una seconda istanza IDEA non usata come sandbox;
11. redigere:
    - `README.md`;
    - `docs/HISTORY.md`;
    - `docs/ARCHITECTURE.md`;
    - ADR sulla scelta PSI nativa;
12. impostare la CI;
13. aggiungere controlli contro API interne.

## 7.3 Ricognizione I-Pascal

Il vecchio progetto I-Pascal può essere studiato per:

- inventario delle feature;
- corpus di casi sintattici;
- comprensione dei problemi storici;
- elenco delle estensioni Pascal;
- idea dei flussi utente.

Non copiare sorgenti, grammatica, test o asset fino a quando:

1. non è stata individuata una licenza applicabile;
2. non è stata registrata la provenienza;
3. non è stata approvata una strategia di riuso;
4. non sono stati preservati copyright e notice richiesti.

In assenza di una licenza esplicita, trattare il codice come **all rights reserved** e realizzare una nuova implementazione. È permesso osservare il comportamento pubblico, non copiare espressioni creative o codice.

## 7.4 Test milestone 0

Creare almeno:

- un `BasePlatformTestCase` che accerti che l'application service del plugin sia caricabile, se presente;
- un test che legga il plugin descriptor;
- una prova manuale documentata di avvio sandbox.

## 7.5 Deliverable

- repository compilabile;
- ZIP installabile;
- CI verde;
- nessuna feature linguistica ancora promessa;
- istruzioni di sviluppo eseguite da almeno una macchina pulita.

---

# 8. Milestone 1 — Linguaggio, tipo file, lexer e highlighting

## 8.1 Obiettivo

IDEA riconosce i sorgenti Object Pascal, assegna icona e linguaggio, tokenizza correttamente un sottoinsieme rappresentativo e applica highlighting senza crash.

## 8.2 Classi minime

Creare:

```text
lang/PascalLanguage.kt
lang/PascalFileType.kt
lang/PascalIcons.kt
lang/PascalTokenTypes.kt              # solo se necessario
lexer/PascalLexerAdapter.kt
editor/highlighting/PascalSyntaxHighlighter.kt
editor/highlighting/PascalSyntaxHighlighterFactory.kt
editor/colors/PascalColorSettingsPage.kt
editor/colors/PascalTextAttributes.kt
```

Esempio:

```kotlin
object PascalLanguage : Language("Object Pascal", true)

object PascalFileType : LanguageFileType(PascalLanguage) {
    override fun getName() = "Object Pascal"
    override fun getDescription() =
        PascalBundle.message("filetype.description")
    override fun getDefaultExtension() = "pas"
    override fun getIcon() = PascalIcons.FILE
}
```

Verificare la firma effettiva delle API 2026.2. Non usare costruttori deprecati.

## 8.3 File type registration

Registrare nel `plugin.xml` l'estensione pubblica appropriata:

```xml
<extensions defaultExtensionNs="com.intellij">
    <fileType
        name="Object Pascal"
        language="Object Pascal"
        implementationClass="com.activemind.intellij.pascal.lang.PascalFileType"
        fieldName="INSTANCE"
        extensions="pas;pp;p;lpr;dpr;dpk;inc"/>
</extensions>
```

La sintassi esatta dell'extension point deve essere verificata contro la documentazione 2026.2 e il Plugin DevKit. Se l'uso di `fieldName` non è appropriato per l'implementazione Kotlin scelta, registrare la factory/class nella forma pubblica supportata.

## 8.4 Lexer JFlex

Il lexer deve:

- essere deterministico;
- non lanciare eccezioni su input arbitrario;
- garantire avanzamento, evitando loop a lunghezza zero;
- trattare keyword case-insensitively;
- preservare offset esatti;
- separare compiler directives dai commenti;
- riconoscere stringhe non chiuse come token recuperabile;
- riconoscere commenti non chiusi fino a EOF;
- non interpretare la semantica delle direttive in questa fase.

Intestazione minima indicativa di `Pascal.flex`:

```jflex
package com.activemind.intellij.pascal.lexer;

import com.intellij.lexer.FlexLexer;
import com.intellij.psi.tree.IElementType;
import static com.activemind.intellij.pascal.psi.PascalTypes.*;

%%

%public
%class PascalLexer
%implements FlexLexer
%unicode
%function advance
%type IElementType
%eof{ return;
%eof}
```

I nomi dei token importati devono provenire dal modello condiviso con Grammar-Kit. Non creare due insiemi divergenti di token. Se durante Task 4 il parser non esiste ancora, usare una soluzione transitoria documentata che venga eliminata nel Task 5, senza duplicare permanentemente `PascalTypes`.

Categorie token iniziali:

- whitespace;
- identifier;
- keyword;
- integer/real literal;
- string literal;
- comment;
- compiler directive;
- operator;
- punctuation;
- bad character.

## 8.5 Keyword iniziali

Il test set deve includere almeno:

```text
and array as asm begin case class const constructor destructor
dispinterface div do downto else end except exports file finalization
finally for function generic goto if implementation in inherited
initialization inline interface is label library mod nil not object
of on operator or out packed procedure program property raise record
repeat resourcestring set shl shr specialize string then threadvar
to try type unit until uses var while with xor
```

La lista va poi completata per dialetto e modalità. Non trattare ogni parola possibile come keyword se FPC la consente come identificatore contestuale.

## 8.6 Highlighting

Definire attributi separati almeno per:

- keyword;
- identifier;
- number;
- string;
- line comment;
- block comment;
- compiler directive;
- operator;
- punctuation;
- bad character.

Non usare colori hard-coded. Mappare a `DefaultLanguageHighlighterColors` e rendere configurabili gli attributi.

## 8.7 Test

Creare:

1. lexer golden tests:
   - keyword con casing misto;
   - commenti;
   - direttive;
   - stringhe;
   - numeri;
   - input incompleto;
   - caratteri invalidi;
2. test di restart del lexer da offset non zero;
3. test file type per ogni estensione;
4. test highlighting su una unit e un program;
5. fuzz test limitato, deterministico, con seed fisso:
   - nessuna eccezione;
   - nessun loop;
   - offset monotoni.

## 8.8 Criteri di accettazione

- aprendo un `.pas`, IDEA riconosce “Object Pascal”;
- file icon visibile;
- tutte le fixture vengono tokenizzate;
- nessuna eccezione su stringhe/commenti incompleti;
- keyword riconosciute indipendentemente dal case;
- highlighting configurabile;
- `test`, `verifyPluginStructure` e `runIde` passano.

---

# 9. Milestone 2 — Parser Grammar-Kit e PSI di base

## 9.1 Obiettivo

Costruire un parser tollerante agli errori per program, unit e include, con PSI stabile e navigabile.

## 9.2 Strategia della grammatica

Non tentare subito la grammatica Object Pascal completa. Procedere a strati:

1. file root;
2. header program/unit/library/package;
3. sections;
4. declarations;
5. routine headers;
6. types;
7. statements;
8. expressions;
9. extensions FPC;
10. error recovery.

Ogni incremento deve aggiungere fixture positive e incomplete.

## 9.2.1 Attributi radice iniziali di `Pascal.bnf`

Il file BNF deve dichiarare esplicitamente almeno questi attributi, adattando soltanto i nomi se il package definitivo cambia:

```bnf
{
  parserClass="com.activemind.intellij.pascal.parser.PascalParser"
  parserUtilClass="com.intellij.lang.parser.GeneratedParserUtilBase"

  psiClassPrefix="Pascal"
  psiImplClassSuffix="Impl"
  psiPackage="com.activemind.intellij.pascal.psi"
  psiImplPackage="com.activemind.intellij.pascal.psi.impl"

  elementTypeHolderClass="com.activemind.intellij.pascal.psi.PascalTypes"
  elementTypeClass="com.activemind.intellij.pascal.psi.PascalElementType"
  tokenTypeClass="com.activemind.intellij.pascal.psi.PascalTokenType"
}
```

Il nome della regola root e l'attributo `extends` per mixin PSI devono essere aggiunti solo quando esistono le relative classi Kotlin. Dopo ogni modifica alla testata BNF eseguire una generazione pulita e compilare, perché errori nei package generati emergono spesso soltanto in `compileJava`.

## 9.3 File root

Il parser deve distinguere:

- `program`;
- `unit`;
- `library`;
- `package`;
- frammento include;
- file non ancora classificabile.

Esempi minimi:

```pascal
program Hello;

begin
  WriteLn('Hello');
end.
```

```pascal
unit MathUtils;

interface

function Add(A, B: Integer): Integer;

implementation

function Add(A, B: Integer): Integer;
begin
  Result := A + B;
end;

end.
```

## 9.4 PSI minimo

Generare o fornire interfacce PSI per:

```text
PascalFile
PascalProgramDecl
PascalUnitDecl
PascalLibraryDecl
PascalPackageDecl
PascalInterfaceSection
PascalImplementationSection
PascalInitializationSection
PascalFinalizationSection
PascalUsesClause
PascalUsesItem
PascalDeclarationSection
PascalConstDecl
PascalTypeDecl
PascalVarDecl
PascalRoutineDecl
PascalRoutineHeading
PascalParameterList
PascalParameter
PascalCompoundStatement
PascalStatement
PascalExpression
PascalReferenceExpression
PascalIdentifier
PascalTypeReference
PascalCompilerDirective
```

Non creare classi manuali duplicate di quelle generate. Usare mixin per comportamento aggiuntivo.

## 9.5 `PascalParserDefinition`

Implementare e registrare:

- lexer;
- parser;
- file node type;
- whitespace token set;
- comment token set;
- string literal token set;
- `createElement`;
- `createFile`;
- spacing requirement se necessario.

Registrazione indicativa:

```xml
<lang.parserDefinition
    language="Object Pascal"
    implementationClass="com.activemind.intellij.pascal.parser.PascalParserDefinition"/>
```

## 9.6 `PascalFile`

Deve:

- estendere `PsiFileBase`;
- usare `PascalLanguage`;
- restituire `PascalFileType`;
- fornire un nome descrittivo;
- non effettuare scansioni del progetto;
- non memorizzare dati derivabili dal PSI senza invalidazione.

## 9.7 Espressioni

Usare una strategia Grammar-Kit compatibile con precedenza e associatività. La tabella iniziale deve essere verificata con FPC, includendo:

- unary;
- multiplicative;
- additive;
- shifts;
- relational;
- boolean/logical;
- range dove applicabile;
- assignment come statement, non come espressione generale, salvo dialetto verificato;
- member access;
- indexing;
- call;
- dereference;
- address;
- typecast.

Evitare ricorsione sinistra diretta.

## 9.8 Error recovery

Requisiti:

- una dichiarazione rotta non deve cancellare tutto il PSI successivo;
- sincronizzare su:
  - `;`;
  - `begin`;
  - `end`;
  - `interface`;
  - `implementation`;
  - nuove section keyword;
- inserire pin/recoverWhile soltanto con test;
- evitare errori duplicati sullo stesso token;
- conservare nodi nominali anche quando manca parte della dichiarazione.

Fixture obbligatorie:

```pascal
function Add(A, B: Integer):
```

```pascal
type
  TPerson = class
    Name: string;
```

```pascal
begin
  Result :=
end;
```

```pascal
uses
  SysUtils,
  Classes
```

## 9.9 Test parser

Usare test PSI/golden con output ad albero. Coprire:

- program minimo;
- unit completa;
- unit senza implementation;
- routine annidata;
- class;
- record;
- uses;
- type aliases;
- statements;
- expressions;
- file troncato a ogni token significativo;
- direttive fra token;
- casing misto.

## 9.10 Criteri di accettazione

- tutte le fixture valide iniziali hanno zero error elements inattesi;
- ogni fixture incompleta produce PSI utile e un numero limitato di error elements;
- il parser non crasha su file vuoto o casuale;
- gli offset PSI corrispondono al testo;
- `PsiViewer` mostra una struttura coerente nella sandbox;
- rigenerare parser/lexer non produce diff inattesi.

---

# 10. Milestone 3 — Esperienza editoriale di base

## 10.1 Obiettivo

Rendere il plugin già usabile come editor Pascal moderno, anche prima della semantica completa.

## 10.2 Funzionalità

Implementare, in quest'ordine:

1. comment/uncomment;
2. brace matcher;
3. quote handler;
4. typed handler soltanto se necessario;
5. folding;
6. breadcrumbs;
7. Structure View;
8. formatter minimo;
9. code style settings;
10. commenter per line/block comments;
11. word selection;
12. spell checking exclusions per identificatori, se utile.

## 10.3 Commenter

Supportare:

- line comment: `//`;
- block comment preferito: `{ ... }`;
- block comment alternativo: `(* ... *)`.

Non trasformare compiler directives in commenti normali.

## 10.4 Brace matcher

Coppie:

- `(` / `)`;
- `[` / `]`;
- `begin` / `end`;
- `case` / `end`;
- `class` / `end`;
- `record` / `end`;
- `object` / `end`;
- `try` / `end`;
- `asm` / `end`;
- `repeat` / `until`.

Le coppie keyword richiedono parsing contestuale; non evidenziare ogni `end` contro il primo `begin`.

## 10.5 Folding

Piegare:

- interface/implementation;
- routine bodies;
- class/record/object declarations;
- compound statements sufficientemente lunghi;
- commenti multilinea;
- region directives, se riconosciute;
- uses list multilinea;
- initialization/finalization.

Non collassare automaticamente tutto all'apertura.

## 10.6 Structure View

Mostrare:

- program/unit/library/package;
- const;
- types;
- classes/records/interfaces;
- fields;
- properties;
- routines;
- routine annidate, opzionalmente;
- initialization/finalization.

Ordinamenti/filtri:

- ordine sorgente;
- alfabetico;
- per visibilità;
- nascondi membri inherited, quando la semantica sarà disponibile.

## 10.7 Formatter iniziale

Prima versione:

- whitespace attorno agli operatori;
- spazi dopo virgole;
- indentazione di declaration sections;
- indentazione `begin/end`;
- indentazione class/record;
- allineamento non aggressivo;
- preservazione di commenti e direttive.

Regola essenziale: il formatter non deve cambiare semantica, spostare direttive attraverso nodi o alterare contenuto delle stringhe.

## 10.8 Test formatter

Usare `doTest()` con file `.pas` before/after. Includere:

- nested begin/end;
- class;
- case;
- try/except/finally;
- direttive condizionali;
- commenti inline;
- generics;
- routine annidate.

Eseguire anche test di idempotenza:

```text
format(format(source)) == format(source)
```

## 10.9 Criteri di accettazione

- comment toggle corretto;
- pairing/folding non produce eccezioni;
- Structure View rispecchia le dichiarazioni;
- formatter idempotente sulle fixture;
- le direttive restano nella posizione logica originaria;
- nessuna feature richiede una build FPC.

---

# 11. Milestone 4 — Named PSI, stubs e indici

## 11.1 Obiettivo

Creare una base scalabile per navigazione e risoluzione senza scansionare tutti i file PSI.

## 11.2 Elementi nominali

Definire un contratto comune, per esempio:

```kotlin
interface PascalNamedElement : PsiNamedElement
```

Mixin e manipolatori devono implementare:

- `getName`;
- `setName`;
- `getNameIdentifier`;
- presentazione;
- icona;
- use scope quando necessario.

Elementi nominali minimi:

- unit/program/library/package;
- type;
- class/record/interface/object;
- routine;
- parameter;
- variable;
- constant;
- property;
- field;
- enum member;
- generic parameter;
- label.

## 11.3 Case-insensitivity

Creare una sola utility canonica:

```kotlin
fun String.toPascalKey(): String = lowercase(Locale.ROOT)
```

Vincoli:

- usare `Locale.ROOT`;
- non usare locale di sistema;
- conservare il casing originale per rendering e rename;
- usare la chiave normalizzata negli indici;
- i test devono includere Turkish locale e casing misto.

## 11.4 Stubs

Introdurre stubs quando il PSI base è stabile.

Candidati iniziali:

- unit;
- top-level type;
- top-level routine;
- class/interface/record;
- membri di tipo necessari alla completion/navigation;
- constant/variable pubblica;
- property.

Non creare stub per ogni statement/espressione.

Ogni stub type deve avere:

- external ID stabile;
- versione esplicita;
- serializzazione/deserializzazione;
- index contribution;
- test di round-trip.

Incrementare `PascalStubDefinition.stubVersion` a **ogni** modifica di `Pascal.bnf`, non solo
quando cambia il formato serializzato: la forma dell'albero *è* parte del formato, perché uno stub
registra quali nodi dell'AST ne portavano uno (§0-bis punto 9). `PascalStubVersionTest` confronta
un'impronta della grammatica e fallisce altrimenti.

## 11.5 Indici

Indici iniziali:

```text
PascalUnitIndex
PascalTypeIndex
PascalRoutineIndex
PascalMemberIndex
PascalConstantIndex
```

Requisiti:

- chiavi case-insensitive;
- nessun accesso PSI non consentito durante indexing;
- nessuna risoluzione ricorsiva durante stub building;
- nessun dato dipendente da configurazione volatile dentro uno stub senza versioning;
- query limitate allo scope appropriato.

## 11.6 Dumb mode

Tutte le feature devono:

- funzionare in modo ridotto oppure disabilitarsi correttamente durante indicizzazione;
- non usare indici non disponibili in dumb mode;
- marcare i contributor `DumbAware` solo se davvero sicuri;
- evitare freeze o `IndexNotReadyException`.

## 11.7 Test

- serializzazione stub;
- rebuild index;
- due simboli con stesso nome e casing diverso;
- scope di modulo/progetto;
- file rinominato;
- file eliminato;
- indice invalidato dopo modifica;
- query durante dumb mode;
- performance su corpus sintetico di migliaia di unit.

## 11.8 Criteri di accettazione

- Go to Symbol può elencare almeno unit, tipi e routine;
- casing misto risolve nella stessa chiave;
- nessuna scansione completa di progetto nelle query ordinarie;
- indici ricostruibili da zero;
- Plugin Verifier senza uso di API interne.

---

# 12. Milestone 5 — Scope, riferimenti e risoluzione

## 12.1 Obiettivo

Implementare la semantica necessaria a Ctrl/Cmd+Click, Go to Declaration e base per completion, find usages e rename.

## 12.2 Regola di visibilità delle unit

Per una unit:

- le dichiarazioni nell'`interface` sono pubbliche;
- le dichiarazioni nell'`implementation` sono private alla unit;
- l'`implementation uses` non espone simboli ai consumer;
- l'`interface uses` contribuisce alle dipendenze pubbliche secondo le regole del linguaggio;
- initialization/finalization vedono la unit corrente e le dipendenze ammesse.

## 12.3 Ordine di risoluzione iniziale

Definire e testare una pipeline esplicita. Indicativamente:

1. simboli introdotti dal nodo più interno;
2. parametri e generic parameters;
3. variabili/const locali;
4. routine annidate;
5. membri del tipo corrente e inherited;
6. dichiarazioni della unit corrente;
7. aliases/import visibili;
8. unit in `uses`, rispettando interface/implementation;
9. builtins e `System`;
10. simboli esterni indicizzati nel project model.

L'ordine reale deve essere verificato con piccoli programmi FPC compilabili. Ogni comportamento ambiguo deve avere un test differenziale contro FPC.

## 12.4 Riferimenti da implementare

- nome di unit in `uses`;
- type reference;
- routine call;
- variable/constant reference;
- field/property/method access;
- inherited member;
- enum member;
- label/goto;
- generic specialization;
- helper member;
- ancestor type;
- interface implementation;
- getter/setter di property;
- `forward`/implementation pair;
- `external` reference soltanto come metadata, non risoluzione binaria iniziale.

## 12.5 Unit resolution

Supportare:

- filename case differences sulle piattaforme case-sensitive;
- unit names con punti;
- `UnitName in 'relative/path.pas'`;
- source roots;
- unit search paths;
- include paths separati;
- priorità dei path coerente con FPC;
- duplicati con diagnostica o scelta deterministica;
- esclusione di output/build directories.

Non scandire ricorsivamente ogni path a ogni richiesta. Creare snapshot/index del project model con invalidazione.

## 12.6 Overload resolution

Fase iniziale:

- raccogliere candidati con stesso nome;
- filtrare per arity;
- considerare default parameters;
- gestire named? Solo se il dialetto li supporta e viene verificato;
- distinguere procedure/function;
- considerare receiver/member;
- dare navigation multi-target quando non è possibile scegliere in sicurezza.

Fase avanzata:

- conversioni di tipo;
- generic inference;
- operator overload;
- helper;
- `var/out/const` compatibility;
- calling conventions.

Non scegliere arbitrariamente un overload quando la semantica è incerta.

## 12.7 Builtin symbols

Creare un provider esplicito e versionabile per:

- tipi primitivi;
- routine intrinseche;
- `System`;
- simboli dipendenti da target/mode.

Preferire dati derivati da una toolchain FPC configurata quando affidabili. In assenza di toolchain, fornire un set minimale documentato.

## 12.8 Tests

Fixture multi-file:

```text
main.lpr
mathutils.pas
models/person.pas
```

Casi:

- unit import;
- dichiarazione interface;
- simbolo solo implementation non accessibile;
- locale che oscura globale;
- parametro che oscura field;
- overload;
- inheritance;
- forward routine;
- class helper;
- generics;
- unit duplicata in due path;
- path `in`;
- casing misto;
- reference unresolved.

Usare marker `<caret>` e expected target.

## 12.9 Criteri di accettazione

- Ctrl/Cmd+Click funziona tra almeno program e unit;
- routine/variabili locali risolvono;
- membri base risolvono;
- simboli implementation privati non trapelano;
- riferimenti unresolved sono evidenziabili senza falso target;
- test differenziali essenziali compilano con FPC;
- nessuna risoluzione fa I/O sincrono sull'EDT.

---

# 13. Milestone 6 — Completion, parameter info, documentazione e highlighting semantico

## 13.1 Completion a livelli

### Livello 1 — Keyword e template

Suggerire keyword contestuali e live templates:

- unit skeleton;
- program skeleton;
- procedure/function;
- class;
- record;
- try/finally;
- try/except;
- case;
- for;
- property.

### Livello 2 — Scope locale

Suggerire:

- parametri;
- locali;
- routine annidate;
- simboli top-level della unit.

### Livello 3 — Imported symbols

Suggerire simboli pubblici delle unit in `uses`.

### Livello 4 — Member completion

Dopo `.` suggerire:

- fields;
- properties;
- methods;
- inherited members;
- helper members applicabili;
- enum/scoped enum members.

### Livello 5 — Type-aware completion

Usare expected type, receiver type, overload e generic context.

## 13.2 Requisiti completion

- ordinamento deterministico;
- preferenza per simboli locali;
- icona e tail text con unit/tipo;
- type text;
- insert handler corretto per `()` e parametri;
- non inserire parentesi in contesti dove FPC non le richiede o dove cambiano semantica;
- auto-import/aggiunta a `uses` soltanto in fase successiva e con preview;
- funzionamento ridotto durante dumb mode;
- response time misurabile.

## 13.3 Parameter Info

Mostrare:

- overload;
- nomi parametri;
- modalità `const/var/out`;
- tipo;
- default value;
- return type;
- generic parameters;
- parametro attivo.

Aggiornare mentre l'utente digita e gestire chiamate annidate.

## 13.4 Quick Documentation

Usare la Documentation Target API pubblica, non il vecchio provider deprecato.

Contenuto:

- firma;
- unit;
- visibilità;
- tipo/return type;
- overload;
- commento doc;
- percorso sorgente;
- link navigabili a tipi e dichiarazioni.

Supportare commenti documentali inizialmente come convenzione:

- `///`;
- blocchi riconosciuti dal progetto;
- eventuale PasDoc, in fase successiva.

Non eseguire FPC per ogni hover.

## 13.5 Semantic highlighting

Distinguere:

- unit;
- type/class/interface/record;
- routine;
- method;
- property;
- field;
- parameter;
- local variable;
- constant;
- enum member;
- generic parameter;
- unresolved symbol;
- deprecated symbol, se metadata disponibile.

Usare API pubbliche di semantic highlighting/annotator. Evitare lavoro costoso per ogni token.

## 13.6 Test

- completion basic e smart;
- no duplicate items;
- insertion result;
- member inheritance;
- parameter info overload;
- documentation HTML;
- semantic attributes;
- completion in file incompleto;
- completion con indici non pronti;
- benchmark su file grande.

## 13.7 Criteri di accettazione

- `TStringList.` o un tipo fixture mostra membri noti;
- scope locale prioritario;
- parameter info indica parametro attivo;
- Quick Documentation non blocca l'UI;
- highlighting semantico non cambia il testo;
- test completion deterministici.

---

# 14. Milestone 7 — Find Usages, Rename e refactoring sicuri

## 14.1 Obiettivo

Sfruttare riferimenti e indici per refactoring affidabili.

## 14.2 Find Usages

Configurare:

- `FindUsagesProvider`;
- type/name/descriptive name;
- scanner words;
- search scope;
- riferimenti case-insensitive.

Casi:

- type;
- routine;
- method;
- field/property;
- local/parameter;
- unit;
- enum member.

Non contare commenti/stringhe come usages semantici. “Find in comments and strings” deve essere un'opzione separata della piattaforma.

## 14.3 Rename

Implementare gradualmente:

1. local variable;
2. parameter;
3. top-level routine;
4. type;
5. field/property/method;
6. unit e file coordinati;
7. property accessor;
8. overload set, solo con scelta esplicita.

Requisiti:

- preservare o applicare il casing del nuovo nome in modo coerente;
- validare identificatore Pascal;
- rilevare collisioni;
- mostrare conflitti;
- aggiornare riferimenti semantici, non semplice search/replace;
- per rename unit, coordinare declaration, uses e filename in una sola command;
- supportare undo.

## 14.4 Refactoring successivi

Dopo Rename stabile:

- Safe Delete;
- Optimize Uses;
- Add missing unit to uses;
- Move declaration;
- Change Signature;
- Introduce Variable;
- Extract Routine;
- Implement Methods;
- Override Methods;
- Generate property/accessors.

Ognuno richiede specifica e test separati. Non implementarli incidentalmente.

## 14.5 Test

- rename con casing misto;
- collisione locale;
- collisione inherited;
- unit rename;
- forward declaration + body;
- overload;
- commenti non modificati di default;
- undo;
- read-only file;
- invalid identifier;
- usages in include.

## 14.6 Criteri di accettazione

- Rename locale e cross-unit è semantico;
- conflitti bloccano o avvisano;
- undo ripristina tutto;
- Find Usages non include omonimi non risolti;
- nessun file estraneo al project scope viene modificato.

---

# 15. Milestone 8 — Configurazione Free Pascal, build ed esecuzione

## 15.1 Obiettivo

Configurare una toolchain FPC, compilare un programma principale, visualizzare errori cliccabili ed eseguire il binario in console.

## 15.2 Modello di configurazione

Prima implementazione: settings di progetto persistenti.

Campi:

- path eseguibile `fpc`;
- versione rilevata;
- target OS;
- target CPU;
- path `fpc.cfg` opzionale;
- main source;
- working directory;
- mode;
- defines;
- unit paths;
- include paths;
- library paths;
- output unit directory;
- output executable directory;
- extra arguments;
- environment variables;
- inherit parent environment;
- charset output, se necessario;
- selected build profile.

Persistenza suggerita:

```text
.idea/pascal.xml
```

Non salvare:

- password;
- token;
- variabili segrete;
- path temporanei della sandbox;
- output rilevabile che diventa stale.

## 15.3 Toolchain detection

Ricerca esplicita e controllata:

- path impostato dall'utente;
- `PATH`;
- directory tipiche OS;
- installazione Lazarus selezionata;
- Homebrew/MacPorts, se rilevabile senza scansioni invasive.

Comandi di probing da verificare con FPC 3.2.3 (e con 3.2.2, versione minima supportata):

```bash
fpc -iV
fpc -iTP
fpc -iTO
```

Acquisire:

- exit code;
- stdout;
- stderr;
- timeout;
- versione;
- CPU;
- OS.

Non accettare una toolchain se:

- il file non è eseguibile;
- il processo va in timeout;
- la versione non è parsabile;
- l'utente cancella il test.

## 15.4 UI settings

Usare:

- `Configurable`;
- UI DSL v2;
- file chooser;
- pulsante “Test toolchain”;
- messaggi non modali;
- validazione asincrona per processi esterni.

La schermata deve mostrare:

```text
Free Pascal executable: [...]
Detected version: 3.2.3
Target CPU: x86_64
Target OS: darwin/linux/win64
Status: Valid
```

## 15.5 Costruzione comando

Mappatura iniziale:

- `-Fu<path>` unit search path;
- `-Fi<path>` include path;
- `-Fl<path>` library path;
- `-FU<path>` unit output directory;
- `-FE<path>` executable output directory;
- define secondo sintassi FPC verificata;
- mode secondo opzione/directive verificata;
- target OS/CPU secondo toolchain installata;
- extra arguments in coda, con escaping sicuro.

Requisiti:

- usare `GeneralCommandLine` o API pubblica equivalente;
- passare argomenti come lista, non concatenare una shell string;
- normalizzare path;
- evitare command injection;
- non invocare shell salvo necessità esplicita;
- loggare il comando con secret redaction;
- lavorare correttamente con spazi nei path;
- salvare tutti i documenti rilevanti prima della build;
- non assumere che l'ordine dei path sia irrilevante.

## 15.6 Main source

Strategie:

1. selezione manuale nella Run Configuration;
2. rilevazione di `.lpr`, `.dpr` o `program`;
3. importazione da `.lpi`;
4. più configurazioni per più entry point.

Non compilare automaticamente una unit come eseguibile.

## 15.7 Run Configuration

Classi indicative:

```text
run/PascalRunConfigurationType.kt
run/PascalRunConfigurationFactory.kt
run/PascalRunConfiguration.kt
run/PascalRunConfigurationOptions.kt
run/PascalRunSettingsEditor.kt
run/PascalCommandLineState.kt
run/PascalProgramRunner.kt              # solo se necessario
```

Campi per configurazione:

- name;
- main source;
- build before run;
- executable override;
- program arguments;
- working directory;
- environment;
- build profile;
- terminal emulation, se supportata.

Flusso:

```text
Save documents
→ validate settings
→ create output directories
→ run FPC
→ parse diagnostics
→ if exit 0, locate executable
→ execute with args/environment
→ attach console/process handler
```

## 15.8 Diagnostica FPC

Creare un parser testabile per output come:

```text
path/file.pas(18,12) Error: Identifier not found "Somma"
path/file.pas(22,4) Warning: ...
path/file.pas(30,1) Fatal: ...
```

Non assumere un solo locale o un solo formato senza test.

Modello interno:

```kotlin
data class PascalCompilerMessage(
    val severity: Severity,
    val file: Path?,
    val line: Int?,
    val column: Int?,
    val message: String,
    val rawLine: String
)
```

Severità. Le cinque che FPC emette davvero, verificate (§0-bis punto 6), sono:

- hint;
- note;
- warning;
- error;
- fatal.

`info` e `unknown` restano nel modello solo come fallback per righe non riconosciute: non
indicizzare su di esse come se fossero severità del compilatore.

Integrare con console filter e/o build view per navigazione cliccabile.

## 15.9 Cancellazione e timeout

- Stop IDE deve terminare il processo;
- distruggere process tree quando supportato;
- non lasciare processi `fpc` orfani;
- probing con timeout breve configurabile;
- build ordinaria senza timeout arbitrario, ma cancellabile.

## 15.10 Test

Unit test senza FPC:

- command builder;
- escaping/path;
- output parser;
- severity;
- settings serialization;
- validation;
- executable path derivation.

Integration test con FPC, opt-in:

```text
FPC_EXECUTABLE=/path/to/fpc
```

Casi:

- hello world;
- program + due unit;
- errore compilazione;
- warning;
- path con spazi;
- `-Fu`, `-FU`, `-FE`;
- args runtime;
- cancellation.

## 15.11 Criteri di accettazione

- toolchain validabile;
- main program + unit compilabili;
- errore FPC cliccabile;
- eseguibile avviabile nella console IDEA;
- Stop termina il processo;
- build non blocca EDT;
- comando riproducibile da terminale.

---

# 16. Milestone 9 — Importazione e interoperabilità Lazarus

## 16.1 Obiettivo

Aprire un progetto Lazarus senza distruggerne i file, ricavando configurazioni utili a parsing, risoluzione e build.

## 16.2 File iniziali

- `.lpi`: progetto;
- `.lpk`: package;
- `.lpr`: main source;
- eventuali config XML collegate.

`.lfm` resta fuori dal supporto semantico iniziale, ma deve essere preservato e mostrato come file di testo/XML appropriato senza corruzione.

## 16.3 Importatore read-only

Prima release:

- parser XML sicuro;
- nessuna external entity;
- nessuna scrittura;
- lettura di:
  - title;
  - main unit;
  - unit/include/library paths;
  - defines;
  - build modes;
  - target file;
  - target OS/CPU;
  - custom compiler options;
  - package dependencies;
  - working directory dove presente.

Non affidarsi agli indici numerici delle unit senza validazione.

## 16.4 Path macros

Gestire macro note Lazarus soltanto dopo averle inventariate e testate. Per macro sconosciute:

- conservarle;
- mostrare un warning;
- non espanderle in modo inventato;
- permettere override.

## 16.5 Build con `lazbuild`

Run configuration alternativa:

```bash
lazbuild project.lpi --build-mode=Release
```

La sintassi deve essere verificata sulla versione Lazarus configurata.

Campi:

- path `lazbuild`;
- `.lpi`;
- build mode;
- target;
- extra args;
- environment.

## 16.6 Sincronizzazione

Eventi che invalidano il project model:

- modifica `.lpi/.lpk`;
- cambio toolchain;
- cambio build mode;
- cambio macro/environment;
- aggiunta/rimozione source root.

La sincronizzazione deve:

- essere cancellabile;
- non modificare file;
- mostrare errori chiari;
- non cancellare configurazioni manuali senza conferma.

## 16.7 Scrittura futura

La modifica dei file Lazarus è proibita finché non esistono:

- schema/version compatibility;
- round-trip tests;
- backup;
- preview diff;
- gestione commenti/ordine/unknown fields;
- approvazione esplicita della milestone.

## 16.8 Test

Fixture `.lpi/.lpk` di versioni rappresentative:

- un program;
- più build mode;
- package dependencies;
- path macro;
- path con spazi;
- XML incompleto;
- campo sconosciuto;
- XXE payload da rifiutare;
- progetto spostato di directory.

## 16.9 Criteri di accettazione

- import read-only;
- main source individuato;
- unit path influenza resolution;
- build mode selezionabile;
- `lazbuild` avviabile;
- nessuna modifica ai file Lazarus;
- parser XML sicuro.

---

# 17. Milestone 10 — Inspections e quick fixes

## 17.1 Ordine di implementazione

Iniziare da controlli ad alta confidenza:

1. riferimento non risolto;
2. unit in `uses` duplicata;
3. unit/file name mismatch;
4. dichiarazione `forward` senza implementation;
5. implementation senza declaration corrispondente quando richiesta;
6. simbolo locale inutilizzato;
7. parametro inutilizzato;
8. unit importata ma inutilizzata;
9. codice irraggiungibile semplice;
10. result potenzialmente non assegnato, soltanto con analisi affidabile.

## 17.2 Regole

- ogni inspection deve avere falsi positivi bassi;
- inspection disabilitabile;
- severity ragionevole;
- quick fix soltanto se semantica preservata;
- supportare preview del quick fix;
- non eseguire FPC per ogni inspection;
- non duplicare inutilmente un errore già mostrato dal parser;
- considerare direttive condizionali e target.

## 17.3 Quick fixes iniziali

- remove duplicate uses item;
- add missing semicolon, quando non ambiguo;
- create local variable, solo in contesti chiari;
- import unit/add to uses, dopo resolver stabile;
- implement routine body;
- remove unused uses;
- rename unit/file per allineamento, con preview.

## 17.4 Test

Per ogni inspection:

- caso positivo;
- caso negativo;
- direttiva condizionale;
- file incompleto;
- quick-fix preview;
- risultato dopo fix;
- idempotenza;
- undo.

## 17.5 Criteri di accettazione

- niente inspection “sempre accesa” con rumore elevato;
- quick fix modificano solo il minimo necessario;
- test negativi rappresentativi;
- analisi reattiva senza freeze.

---

# 18. Milestone 11 — Prestazioni, robustezza e grandi progetti

## 18.1 Obiettivo

Rendere il plugin sostenibile su codebase reali, incluse Lazarus/FPC o progetti con migliaia di unit.

## 18.2 Budget prestazionali iniziali

Da misurare, non da presumere:

- digitazione ordinaria senza pause visibili;
- lexer/parser lineari rispetto alla dimensione del file;
- completion locale tipica sotto 200 ms su macchina di riferimento;
- navigation da indice sotto 100 ms dopo indexing;
- nessuna read action lunga oltre i limiti segnalati dalla piattaforma;
- memoria senza crescita non limitata dopo modifiche ripetute.

I numeri sono target iniziali e devono essere accompagnati da hardware/corpus.

## 18.3 Profiler e strumenti

Usare:

- IntelliJ internal performance tools disponibili pubblicamente;
- YourKit/JFR quando appropriato;
- coroutine/thread dump;
- indexing diagnostics;
- Plugin Verifier;
- test con `runIde` e corpus grande.

## 18.4 Cache

Regole:

- preferire `CachedValuesManager`;
- dipendenze di invalidazione corrette;
- non conservare PSI in service application/project a lungo termine;
- usare smart pointers quando necessario;
- nessuna cache globale di `VirtualFile` senza invalidazione;
- limitare cache per toolchain/path.

## 18.5 Corpus

Creare una suite separata, non necessariamente inclusa integralmente nel repository, con:

- FPC RTL/FCL, rispettando licenza;
- Lazarus/LCL, rispettando licenza;
- piccoli progetti Free Pascal;
- corpus sintetico;
- casi da issue, ridotti e anonimizzati.

Ogni corpus esterno deve avere manifest con:

- URL;
- commit;
- licenza;
- checksum;
- scopo del test.

## 18.6 Criteri di accettazione

- nessun freeze riproducibile nei flussi principali;
- nessun memory leak noto nei test di apertura/chiusura progetto;
- indexing cancellabile;
- completion degrada in modo controllato;
- benchmark registrati in `docs/HISTORY.md`.

---

# 19. Milestone 12 — Debugger, post-MVP

## 19.1 Obiettivo

Integrare eseguibili FPC compilati con simboli di debug nell'XDebugger di IntelliJ tramite GDB o LLDB.

## 19.2 Vincolo

Non iniziare questa milestone prima che:

- build/run siano stabili;
- source mapping sia affidabile;
- toolchain config sia consolidata;
- API XDebugger pubbliche siano state studiate sul target;
- sia definita una matrice OS/debugger.

## 19.3 Scope progressivo

1. launch debugger;
2. breakpoint su file/riga;
3. continue/stop;
4. step over;
5. step into/out;
6. call stack;
7. locals;
8. watches;
9. expression evaluator;
10. pretty printers per tipi Pascal.

## 19.4 Matrice iniziale suggerita

- Linux x86_64 + GDB;
- macOS ARM64/x86_64 + LLDB, solo dopo verifica FPC;
- Windows x86_64 + GDB distribuito con Lazarus, dopo Linux.

## 19.5 Rischi

- nomi mangled FPC;
- debug info DWARF;
- mapping tipi;
- property/getter;
- stringhe Pascal;
- managed types;
- target architecture;
- differenze GDB/LLDB;
- sandbox e permissions macOS.

## 19.6 Criteri di accettazione iniziali

- breakpoint raggiunto in hello world;
- step e stack corretti;
- variabile locale scalare visibile;
- stop pulito;
- nessun processo orfano.

---

# 31. Prima sequenza di lavoro da assegnare a Claude Code

Claude Code deve iniziare con questi task, senza saltare avanti.

## Task 1 — Bootstrap

1. creare struttura minima;
2. aggiungere Gradle files;
3. generare wrapper;
4. aggiungere plugin descriptor;
5. aggiungere bundle;
6. eseguire build;
7. correggere solo incompatibilità reali;
8. documentare output.

Comandi finali:

```bash
./gradlew --version
./gradlew clean test
./gradlew verifyPluginProjectConfiguration
./gradlew verifyPluginStructure
./gradlew buildPlugin
```

## Task 2 — Sandbox

1. `./gradlew runIde`;
2. verificare target 2026.2.0.1;
3. controllare plugin installed;
4. chiudere sandbox;
5. allegare log essenziale in `docs/HISTORY.md`.

## Task 3 — File type

1. `PascalLanguage`;
2. `PascalFileType`;
3. icona;
4. extensions;
5. test;
6. smoke in sandbox.

## Task 4 — Lexer minimo

1. creare `.flex` valido e configurare `generateLexer` come nella sezione 6.3.1;
2. keyword/identifier/whitespace/comment/string/number/operator;
3. adapter;
4. golden tests;
5. malformed input tests.

## Task 5 — Parser minimo

1. creare `.bnf` valido, configurare `generateParser` e completare il wiring della sezione 6.3.1;
2. program/unit;
3. uses;
4. declarations base;
5. begin/end;
6. parser definition;
7. PSI tests;
8. error recovery.

Non iniziare resolver, completion o FPC integration prima che Task 5 sia stabile.

---

# 32. Prompt operativo iniziale per Claude Code

Usare questo prompt nel repository:

> Leggi integralmente `CLAUDE.md`. Esegui soltanto il Task 1 della sezione 31. Prima ispeziona il repository e riporta eventuali conflitti con la specifica. Configura il progetto per IntelliJ IDEA 2026.2.0.1, Java 25, Gradle Wrapper 9.5.0, Kotlin 2.4.10, IntelliJ Platform Gradle Plugin 2.18.1 e IntelliJ Platform GrammarKit subplugin 2.18.1. Non implementare ancora supporto Pascal. Non usare API interne. Esegui tutti i comandi di accettazione del Task 1, correggi gli errori riproducibili e aggiorna `docs/HISTORY.md` con comandi, risultati e scostamenti. Non dichiarare successo senza uno ZIP prodotto in `build/distributions`.

Prompt per Task 2:

> Leggi `CLAUDE.md` e `docs/HISTORY.md`. Esegui soltanto il Task 2 della sezione 31. Avvia `runIde` sul target esatto 2026.2.0.1, verifica che il plugin venga caricato senza eccezioni e documenta il risultato. Non aggiungere feature linguistiche.

Prompt per Task 3:

> Leggi `CLAUDE.md` e implementa soltanto il Task 3 della sezione 31. Aggiungi linguaggio, file type, icona, registrazione e test per `.pas`, `.pp`, `.p`, `.lpr`, `.dpr`, `.dpk`, `.inc`. Usa soltanto API pubbliche 2026.2 e fai passare test, verifiche e sandbox smoke test.

---

