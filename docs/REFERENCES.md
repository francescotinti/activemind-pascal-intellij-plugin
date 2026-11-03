# Fonti ufficiali

Da `CLAUDE.md` §35. La regola sulle fonti, in fondo, è parte del contratto e vale sempre.

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

# 35. Fonti ufficiali e documentazione tecnica

La baseline va verificata periodicamente sulle fonti ufficiali:

## IntelliJ Platform

- IntelliJ IDEA, versioni precedenti e build:
  - https://www.jetbrains.com/idea/download/other/
- IntelliJ Platform Plugin SDK:
  - https://plugins.jetbrains.com/docs/intellij/welcome.html
- Creazione progetto plugin:
  - https://plugins.jetbrains.com/docs/intellij/creating-plugin-project.html
- IntelliJ Platform Gradle Plugin 2.x:
  - https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin.html
- Extension Gradle/plugin configuration:
  - https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-extension.html
- Tasks Gradle:
  - https://plugins.jetbrains.com/docs/intellij/tools-intellij-platform-gradle-plugin-tasks.html
- Grammar-Kit Gradle Plugin:
  - https://plugins.jetbrains.com/docs/intellij/tools-gradle-grammar-kit-plugin.html
- Custom language support:
  - https://plugins.jetbrains.com/docs/intellij/custom-language-support.html
- Lexer e parser:
  - https://plugins.jetbrains.com/docs/intellij/lexer-and-parser-definition.html
- PSI:
  - https://plugins.jetbrains.com/docs/intellij/psi.html
- References and Resolve:
  - https://plugins.jetbrains.com/docs/intellij/psi-references.html
- Code completion:
  - https://plugins.jetbrains.com/docs/intellij/code-completion.html
- Find Usages:
  - https://plugins.jetbrains.com/docs/intellij/find-usages.html
- Rename refactoring:
  - https://plugins.jetbrains.com/docs/intellij/rename-refactoring.html
- Testing:
  - https://plugins.jetbrains.com/docs/intellij/testing-plugins.html
- Kotlin support:
  - https://plugins.jetbrains.com/docs/intellij/using-kotlin.html
- UI DSL:
  - https://plugins.jetbrains.com/docs/intellij/kotlin-ui-dsl-version-2.html
- API changes 2026:
  - https://plugins.jetbrains.com/docs/intellij/api-changes-list-2026.html
- Notable API changes 2026:
  - https://plugins.jetbrains.com/docs/intellij/api-notable-list-2026.html
- Compatibility verification:
  - https://plugins.jetbrains.com/docs/intellij/verifying-plugin-compatibility.html
- Publishing:
  - https://plugins.jetbrains.com/docs/intellij/publishing-plugin.html
- Template ufficiale:
  - https://github.com/JetBrains/intellij-platform-plugin-template
- Grammar-Kit:
  - https://github.com/JetBrains/Grammar-Kit

## Kotlin e Gradle

- Kotlin releases:
  - https://kotlinlang.org/docs/releases.html
- Gradle releases:
  - https://gradle.org/releases/
- Gradle compatibility:
  - https://docs.gradle.org/current/userguide/compatibility.html

## Free Pascal e Lazarus

- Free Pascal:
  - https://www.freepascal.org/
- FPC documentation:
  - https://www.freepascal.org/docs.html
- FPC command-line options:
  - https://www.freepascal.org/docs-html/user/user.html
- Lazarus:
  - https://www.lazarus-ide.org/
- Lazarus documentation/wiki:
  - https://wiki.freepascal.org/Lazarus_Documentation

## Gerarchie e diagrammi (1.13.0)

- Type hierarchy per un linguaggio custom (`HierarchyProvider`, `TypeHierarchyBrowserBase`):
  - https://plugins.jetbrains.com/docs/intellij/code-hierarchy.html
- Stub index e indici del progetto:
  - https://plugins.jetbrains.com/docs/intellij/indexing-and-psi-stubs.html
- Dipendenze opzionali e `config-file` del descriptor:
  - https://plugins.jetbrains.com/docs/intellij/plugin-dependencies.html
- `com.intellij.diagram` (plugin Diagrams, bundled): **nessuna documentazione pubblica**.

Sull'ultimo punto vale la nota che segue, perché è l'eccezione alla regola sotto: l'API Diagrams non è
documentata da JetBrains. Tutto ciò su cui si basa `diagram/` è stato verificato leggendo il bytecode
del plugin bundled nella build target — classi, firme, annotazioni `@ApiStatus` a livello di classe,
dipendenze del descriptor — e il risultato, con il metodo usato, è in `docs/VERIFICATION.md` §8. Quella
sezione è la fonte per questo progetto; se JetBrains pubblicherà documentazione, va riverificata contro
quella e non assunta compatibile.

## Debugger (1.37.0)

- XDebugger (debugger integration) nell'SDK: https://plugins.jetbrains.com/docs/intellij/debugger.html
- Run configurations ed execution (`ProgramRunner`): https://plugins.jetbrains.com/docs/intellij/execution.html
- GDB/MI: https://sourceware.org/gdb/current/onlinedocs/gdb.html/GDB_002fMI.html
- GDB, supporto Pascal: https://sourceware.org/gdb/current/onlinedocs/gdb.html/Pascal.html
- Opzioni di debug di FPC (`-g`, `-gw3`): https://www.freepascal.org/docs-html/user/userap1.html

Le firme XDebugger usate sono verificate sul bytecode della build target (`docs/VERIFICATION.md` §4), perché
l'SDK non documenta tutti i deprecati (`startSession`), e il comportamento di gdb su un programma fpc è
misurato, non letto (`docs/HISTORY.md`, dalla 1.37.0).

## Regola sulle fonti

Per decisioni sulle API IntelliJ usare prima documentazione JetBrains e sorgenti ufficiali. Per semantica Pascal usare prima documentazione FPC e test compilati con la toolchain target. Blog, forum e vecchi plugin possono suggerire casi, ma non sono autorità definitive.
