# Verification report — toolchain, platform API & legal baseline

**Purpose:** de-risk the `CLAUDE.md` specification *before* writing code, by verifying
every pinned version, DSL signature and legal assumption against authoritative live
sources. Method: JetBrains SDK docs source (`JetBrains/intellij-sdk-docs`), plugin
public-API dumps and task sources on GitHub, official Gradle checksums, Kotlin release
docs, and Free Pascal documentation. Date of verification: **2026-07-26**.

> Overall verdict: **0 critical findings.** Every version fixed by the spec exists and
> the pins are mutually consistent. The corrections below are precision/hardening only.

---

## 1. Target platform & toolchain — all VERIFIED

| Item (as pinned in CLAUDE.md) | Verdict | Evidence |
|---|---|---|
| IntelliJ IDEA `2026.2.0.1` = build `262.8665.337` | ✅ | JetBrains release-notes article "IntelliJ IDEA 2026.2.0.1 (262.8665.337 build)" |
| `since-build = 262` | ✅ | branch rule `26`+`2`; all 2026.2 builds are `262.xxxx` |
| Java toolchain **25** | ✅ | SDK docs `build_number_ranges.md`: 2026.2 → Java 25 (the 21→25 bump lands *at* 2026.2; 2026.1 was 21) |
| Gradle `9.5.0` | ✅ | gradle.org/releases (released 2026-04-28) |
| Gradle `-bin` SHA-256 `553c78f5…6b746` | ✅ **exact** | gradle.org/release-checksums |
| `gradle-wrapper.jar` SHA-256 `497c8c2a…a9c7` | ✅ **exact** | gradle.org/release-checksums |
| Kotlin Gradle Plugin `2.4.10` | ✅ | kotlinlang.org/docs/releases (2026-07-14) |
| IntelliJ Platform Gradle Plugin `2.18.1` | ✅ | plugin CHANGELOG (2026-07-10), latest 2.x |
| GrammarKit subplugin `2.18.1` | ✅ | integrated subplugin, rides the platform-plugin version (added in 2.12.0) |
| FPC baseline | ⚠️ **changed to `3.2.3`** | `3.2.2` is still the latest *stable* upstream (3.2.4 = RC, 3.3.x = dev). The dev machine carries `fpc-3.2.4~rc1` (Fedora), which self-reports `3.2.3`. Baseline realigned to 3.2.3 by decision on 2026-07-26; **3.2.2 remains the minimum supported version**. See `CLAUDE.md` §0-bis item 8 |
| `JvmTarget.JVM_25` in KGP DSL | ✅ | KGP enum (introduced 2.3.0) |
| foojay-resolver-convention `1.0.0` | ✅ | Gradle plugin portal |

**Key consistency insight:** Gradle **9.5.0 is the correct pin precisely because Kotlin
2.4.x declares 9.5.0 as its maximum fully-supported Gradle.** Do **not** bump to 9.6.x
while on Kotlin 2.4.x. This is not arbitrary — it is a hard compatibility ceiling.

## 2. Build DSL (`build.gradle.kts` / `settings.gradle.kts`) — VERIFIED

Verified against the plugin's public-API dump and integration tests:

- `intellijPlatform { intellijIdea(platformVersion) }` — real helper. **Note:** IntelliJ IDEA
  Community/Ultimate were **unified in 2026** (IC no longer separately published), so
  `intellijIdea(...)` is now the preferred form. `create(IntelliJPlatformType.IntellijIdea, v)`
  and `intellijIdeaCommunity/Ultimate(...)` remain valid equivalents.
- `testFramework(TestFrameworkType.Platform)` — verified (`Platform` object exists).
- `pluginConfiguration { ideaVersion { sinceBuild = …; untilBuild = provider { null } } }`
  — verified. Leaving `untilBuild` unset is the *recommended* pattern for since-build 243+;
  the project-configuration verifier flags it if set.
- `pluginVerification { ides { create(IntelliJPlatformType.IntellijIdea, platformVersion) } }`
  — verified.
- `settings.gradle.kts`: `id("org.jetbrains.intellij.platform.settings")` +
  `intellijPlatform { defaultRepositories() }` — verified.
- `kotlin.stdlib.default.dependency=false` — correct; platform bundles stdlib + coroutines,
  and the verifier warns if stdlib is not excluded.
- `org.gradle.configuration-cache=true` — supported by 2.18.x (tracking issues closed; the
  plugin's own build enables it). Verify against the concrete task graph as milestones grow.
- Minimum Gradle for the 2.x line is **9.0.0** — 9.5.0 satisfies it.

## 3. Grammar-Kit / JFlex wiring (§6.3.1) — VERIFIED, with corrections

- `generateLexer` and `generateParser` **both** expose `targetRootOutputDir` (a
  `DirectoryProperty`), so `srcDir(tasks.generateLexer.flatMap { it.targetRootOutputDir })`
  works **as written**. Default outputs match exactly:
  `build/generated/sources/grammarkit-{lexer,parser}/java/main`.
- `sourceFile` (RegularFileProperty) + `packageName` (Property<String>) on the lexer task;
  parser task has `sourceFile` only. Matches the spec.
- BNF root attributes (`parserClass`, `parserUtilClass=com.intellij.lang.parser.GeneratedParserUtilBase`,
  `psiClassPrefix`, `psiImplClassSuffix`, `psiPackage`, `psiImplPackage`,
  `elementTypeHolderClass`, `elementTypeClass`, `tokenTypeClass`) — all valid.
- Bundled by 2.18.1: **JFlex 1.10.17**, **Grammar-Kit 2023.3.4**, lexer uses the
  IntelliJ-patched `idea-flex.skeleton`.

**Correction ✎** — §6.3.1 calls `pathToParser`/`pathToPsiRoot` *legacy*. They are **current**
valid properties. The actual legacy ones are `targetOutputDir` (lexer) and `targetFile`.

**Trap to document ⚠** — the wiring holds only for the **integrated**
`org.jetbrains.intellij.platform.grammarkit` (which the spec correctly uses). The *standalone*
`org.jetbrains.grammarkit` names the lexer output `targetOutputDir` and would break the wiring.

## 4. Platform API surface for a language plugin — VERIFIED

- `<fileType … fieldName="INSTANCE">` with a Kotlin `object` — a Kotlin `object` compiles to a
  static `INSTANCE` field, so this resolves the singleton. Idiomatic; matches the official
  `simple_language_plugin` sample.
- Quick Documentation: `DocumentationTargetProvider` is the current API (since 2023.1); the old
  `com.intellij.lang.documentation.DocumentationProvider` is deprecated. Spec §13.4 already
  chooses the new one. Re-checked with `javap -v -p` on `262.8665.337` for 1.33.0: both
  `PsiDocumentationTargetProvider` and the offset-based `DocumentationTargetProvider` carry
  `@ApiStatus.OverrideOnly` at class level and **`@ApiStatus.Internal` only on their `EP_NAME` field**
  (`RuntimeInvisibleAnnotations` of the field, not of the class). Implementing them and registering through
  `plugin.xml` (`platform.backend.documentation.targetProvider`, declared in `LangExtensionPoints.xml`) uses
  no internal member; `verifyPlugin` agrees.
- Auto-popup (1.34.0, `javap -v -p` on `AutoPopupController`): `scheduleAutoPopup(Editor, CompletionType,
  Condition<? super PsiFile>)` is public abstract with `@RequiresEdt` only; `scheduleAutoPopup(Editor)` and
  `scheduleAutoPopup(Editor, Condition)` likewise; both `autoPopupMemberLookup` overloads are `@Deprecated`.
  The platform's `CompletionAutoPopupHandler` schedules on `Character.isLetterOrDigit` and `_` only — a dot is
  the language's job. `LookupElementDocumentationTargetProvider` is `@ApiStatus.Experimental` at class level
  (plus `@OverrideOnly`): not used, so builtins get no documentation card inside the popup.
- **XDebugger and execution API (1.37.0, `javap -v -p` on `262.8665.337`; all in
  `intellij.platform.debugger.jar`, part of `com.intellij.modules.platform` — no new `<depends>`).** One
  method of reading changed with this release: a search for the `ApiStatus` annotations alone **misses the
  `Deprecated: true` attribute** that javap prints for `@Deprecated` (Java's, not JetBrains'). Read both.
  Found that way: `XDebuggerManager.startSession(ExecutionEnvironment, XDebugProcessStarter)` and every
  `startSessionAndShowTab` overload are deprecated; the current path is
  `newSessionBuilder(starter).environment(env).startSession()` → `XSessionStartedResult.getRunContentDescriptor()`
  (both interfaces `@NonExtendable` at class level: called, never implemented). Also deprecated and avoided:
  `XDebugProcess.startStepOver/Into/Out()`, `resume()`, `runToPosition(pos)` without an `XSuspendContext`;
  `XDebugSession.getRunContentDescriptor()`; `XDebuggerEditorsProvider.createDocument(Project, String, …)`;
  `XCompositeNode.tooManyChildren(int)`; `GenericProgramRunner.doExecute(Project, …)` (`ScheduledForRemoval`);
  `PtyCommandLine.withUnixOpenTtyToPreserveOutputAfterTermination`. Internal or Experimental, not touched:
  on `XDebugProcess` `getDropFrameHandler`, `getAlternativeSourceHandler`, `dependsOnPlugin`,
  `getMixedModeDebugProcessExtension`, `getCurrentStateMessageFlow`, `getSessionEventsProvider`,
  `computeRunningExecutionStacks`, `getProcessDescriptor`; on `XLineBreakpointType` `supportsInterLinePlacement`,
  `getDisplayTextDefaultWithPathAndLine`, `isCreationOfDefaultBreakpointVariantAllowed`; `XSuspendContext.
  getCoroutineScope`; on `XExecutionStack` `getTopFrameAsync`, `setIcon`, `getIconFlow`; on `XStackFrame`
  `isDocumentEvaluator` and the `Flow` `customizePresentation()`; on `XValue` `getModifierAsync`, `isReady`,
  `getXValueDescriptorAsync`; on `XDebuggerEditorsProvider` `getSupportedLanguages`, `isEvaluateExpressionFieldEnabled`;
  on `PtyCommandLine` `startProcessWithPty`, `getPreparedEnvironment`, `getDefaultPtyOptions`. Clean and used:
  `XDebugProcessStarter.start`, `XDebugSession.{positionReached, breakpointReached, stop, reportError,
  reportMessage, setBreakpointVerified, setBreakpointInvalid, updateBreakpointPresentation}`,
  `XLineBreakpointType(id, title)` with `canPutAt`/`createBreakpointProperties`/`getEditorsProvider(breakpoint, project)` — the no-argument `getEditorsProvider()` is **scheduled for removal**, and only the verifier caught the override (the javap pass had not read that member's attribute: the lesson applied twice in one release),
  `XBreakpointHandler(Class)`, `XBreakpointType.EXTENSION_POINT_NAME`, `XDebuggerUtil.{createPosition,
  createExpression, findBreakpointType}`, `XExecutionStack(name, icon)`, `XStackFrame.{getSourcePosition,
  computeChildren, customizePresentation(ColoredTextContainer), getEqualityObject, getEvaluator}`,
  `XNamedValue`, `XValueNode.setPresentation(icon, XValuePresentation, boolean)`, the three
  `X*ValuePresentation`s, `XValueChildrenList`, `XDebuggerEvaluator.evaluate(String, cb, pos)`,
  `GenericProgramRunner.doExecute(RunProfileState, ExecutionEnvironment)`, `ProgramRunner.getRunner`,
  `DefaultDebugExecutor.EXECUTOR_ID`, `KillableProcessHandler`, `NopProcessHandler`, `PtyCommandLine(List)`
  with `withConsoleMode`. The platform guards a second `startNotify()` (`ExecutionManagerImpl` checks
  `isStartNotified` first), so the pty holder may be started by the plugin and attached by the platform.
  1.41.1 (GDB 18.1, measured): a routine of another compilation unit is not found by name from the frame in
  Pascal mode; in C language mode `'unit.pp'::Name(args)` finds it (the declaring unit's file, not an include's
  — `'classesh.inc'::` fails while `'streams.inc'::` and `'classes.pp'::` work); `set case-sensitive off` makes
  the symbol's case irrelevant; `.` on an object pointer works in C mode; `language auto` restores Pascal —
  but see 1.41.3: the bracket must close on `language pascal`.
  1.41.3 (GDB 18.1, measured, `posdemo.pas`): in `language auto` gdb is `currently c` until the inferior first
  stops (the initial language is `main`'s, the RTL's startup code); a `-break-condition` registered before
  `-exec-run` in that state is accepted and then run with C semantics — `Pos = 3` assigns and holds on every
  hit, `Pos <> 3` and `(N > 1) and (Pos = 4)` never hold — while the same condition registered under manual
  `language pascal` compares; `set language pascal` after the registration does not repair it. Hence
  `GdbStartup` pins `-gdb-set language pascal` (required) before the program is loaded.
  1.44.0 (GDB 18.1 / fpc 3.2.3, measured, no new platform API): `TStringList` keeps `FCOUNT` and `FLIST^[i]`
  (a `TSTRINGITEM` record printed with `FSTRING` and `FOBJECT`; `.FSTRING` after an index does not parse in GDB's
  Pascal mode), `TList`/`TObjectList`/`TFPObjectList` wrap a `TFPList` in `FLIST`; an object-list element is a
  `POINTER` whose class is in the VMT and `^TThing(ptr)` is then an ordinary object; the DWARF keeps `TDATETIME`,
  `TDATE`, `TTIME` and `CURRENCY` as type names. `XCompositeNode.tooManyChildren(int, Runnable)` and
  `XValueChildrenList.addBottomGroup` as in 1.39.0.
  1.43.0 (`javap -v -p` on `262.8665.337`): `XDebuggerEditorsProviderBase` — `createDocument(Project, XExpression,
  XSourcePosition, EvaluationMode)`, `createExpressionCodeFragment(Project, String, PsiElement, boolean)`,
  `getContextElement(VirtualFile, int, Project)` — clean, but the default `getContextElement` calls
  `XDebuggerUtil.findContextElement`, which carries `Deprecated: true`, so it is overridden; `XDebuggerEditorsProvider.
  createDocument(Project, String, …)` deprecated, `getSupportedLanguagesAsync` internal, `isEvaluateExpressionFieldEnabled`
  experimental — none used. `PsiFileFactory.createFileFromText(String, Language, CharSequence, boolean, boolean)` clean
  (the two-argument overload is deprecated); `LightVirtualFile`, `SmartPointerManager.createSmartPsiElementPointer`,
  `XDebuggerEvaluator.isCodeFragmentEvaluationSupported` (default true) clean. `SingleRootFileViewProvider` is
  `@ApiStatus.Internal` and `PsiCodeFragmentImpl` is in no platform jar: a fragment is a `PascalFile` with user data.
  `GeneratedParserUtilBase.adapt_builder_`/`enter_section_`/`exit_section_` and `PascalParser.expr` are the generated
  parser's own public entry steps.
  1.42.0 (`javap -v -p` on `262.8665.337`): `XBreakpointType(String, String)`, `createDefaultBreakpoint(XBreakpointCreator)`,
  `getDisplayText(B)`, `getEnabledIcon()`/`getDisabledIcon()`, `XBreakpointHandler(Class)`, `XBreakpointManager.
  getDefaultBreakpoints(XBreakpointType)`, `XDebugSession.reportMessage(String, MessageType)`, `AllIcons.Debugger.
  Db_exception_breakpoint`/`Db_disabled_exception_breakpoint`, `AllIcons.Nodes.ExceptionClass` — clean; the only
  deprecated member of `XBreakpointType` is `getEditorsProvider()` without arguments. GDB 18.1 / fpc 3.2.3, measured:
  `-break-insert -f FPC_RAISEEXCEPTION` is "break on any exception" (frame 0 the RTL's, frame 1 the raise, `OBJ`/`$rdi`
  the object); `^EXCEPTION(addr)^.FMESSAGE` reads the message from any frame, `EXCEPTION(addr).FMESSAGE` is "Invalid
  cast"; the class name is a `PShortString` at VMT offset 24, read with `-data-read-memory-bytes` because GDB's
  `SHORTSTRING` misreads it; a program that raises an object that is no `Exception` exits with 217.
  1.40.1: `XDebugProcess.createConsole()` on 262 builds a `ConsoleView` and **nothing attaches it** to
  `getProcessHandler()` (bytecode of `XDebugSessionImpl.init`/`initSessionTab`: `addProcessListener` for
  termination only; `attachToProcess` callers in the debugger jars are the attach dialog alone) — the plugin
  attaches in its override. `ConsoleView.attachToProcess`, `addMessageFilter`, `TextConsoleBuilderFactory.
  getInstance().createBuilder(project).getConsole()` are clean.
  1.39.0 adds `XValueGroup(String)` with `getIcon`/`isAutoExpand`, `XValueChildrenList.addBottomGroup`,
  `XCompositeNode.tooManyChildren(int, Runnable)` (the `int` overload alone is deprecated), `AllIcons.Nodes.Field/Record/Static`,
  `AllIcons.Debugger.Db_array/Db_db_object` — all clean on 262.8665.337.
  1.38.0 adds `ReadAction.computeBlocking(ThrowableComputable)` and `Application.executeOnPooledThread(Runnable)`
  for the evaluator's PSI read off the EDT (both clean; `ReadAction.compute`/`run` are the deprecated ones, rule 5).
  Extension points, read from the descriptors: `programRunner` (`intellij.platform.ide.impl.jar!
  META-INF/LangExtensionPoints.xml`) and `com.intellij.xdebugger.breakpointType`
  (`intellij.platform.debugger.jar!intellij.platform.debugger.content.xml`; registered twice: the line type,
  1.37.0, and the exception type, 1.42.0). `verifyPlugin`: `Compatible`,
  no deprecated/experimental/internal usage line.
- Kotlin UI DSL **v2** (`com.intellij.ui.dsl.builder`) is current; v1 (`com.intellij.ui.layout.*`)
  is an **error since 2025.1** and **fully removed in 2026.3**. Never touch `com.intellij.ui.layout`.
- `<depends>com.intellij.modules.platform</depends>` remains the correct minimal dependency.
- **No** language-API removals in the 2026.1/2026.2 cycle threaten the classes the spec names
  (lexer, parser, PSI, `PsiReference`, `CompletionContributor`, `FindUsagesProvider`, rename,
  `LocalInspectionTool`, `RunConfiguration`, `ColorSettingsPage`). PolySymbols renames, K1 Kotlin
  removal and CLion-Classic removal are all irrelevant to a Pascal plugin.

### New risks the spec does not call out (added to threading guidance)

1. **`ReadAction.compute()` / `ReadAction.run()` / `runReadAction()` are deprecated** (non-
   cancellable). Migrate to `readAction {}` / `smartReadAction {}` / `ReadAction.nonBlocking()`.
   *This is the most probable real breakage surface for a language plugin.*
2. **`OSProcessHandler.waitFor()` on EDT or under a read lock now logs `LOG.error`.** Directly
   affects Milestone 8 (run config invoking `fpc`) — do the wait off-EDT / in a coroutine.
3. **AWT input handlers no longer run under the write-intent lock (2026.1).** Custom
   mouse/hover/gutter handlers that read PSI must wrap access in a read action.
4. Forward-looking (2026.3): `Sdk` becomes a sealed/non-extendable interface — reinforces the
   spec's decision *not* to implement a custom `Sdk` initially.

### Doc caveat
The JetBrains version→branch table currently mislabels 2026.2's branch as `261` (copy-paste from
the 2026.1 row). The correct branch is **262** — do not copy the wrong value into `since-build`.

## 5. Free Pascal — VERIFIED

- Info flags `-iV` (version), `-iTP` (target CPU), `-iTO` (target OS). Path flags `-Fu`, `-Fi`,
  `-Fl`, `-FU`, `-FE`. Mode `-Mobjfpc` / `-Mdelphi`. Defines `-d<sym>`. All correct.
- Diagnostic severities FPC actually emits: **Fatal, Error, Warning, Note, Hint** — the compiler
  output parser must key on these five. Default line format: `file.pas(line,col) Severity: text`.

## 6. Legal baseline — I-Pascal

**Decision recorded:** repository license = **Artistic License 2.0** (decided 2026-07-26;
`LICENSE` holds the verbatim SPDX text). I-Pascal reuse *pending license verification*.

> Note: our repository being Artistic-2.0 does not change the I-Pascal finding below — I-Pascal
> has **no** license of its own, so it grants us nothing to reuse regardless of our license.

**Verification result: I-Pascal has NO license.** No `LICENSE`/`LICENSE.txt`/`COPYING` in
`casteng/i-pascal`, no license header in source files, readme silent, homepage
(siberika.com) unreachable. Under copyright law, source with no license grant = **all rights
reserved**. "Free" denotes the plugin being gratis, **not** reusable source.

**Consequence:** reuse of I-Pascal grammar/code/tests is **not permitted** without explicit
written permission or relicensing from the author. The project therefore **must** follow the
clean-implementation path: observe public behavior and feature inventory only; do not copy
creative expression. (This matches CLAUDE.md §7.3.)

## 7. Build-environment constraint (this remote session)

Probed 2026-07-26 via the session's egress proxy:

| Host | Result | Needed for |
|---|---|---|
| `services.gradle.org` | ✅ reachable | Gradle distribution |
| `repo1.maven.org` (Maven Central) | ✅ 200 | JUnit, transitive deps |
| `plugins.gradle.org` (Plugin Portal) | ✅ 200 | Gradle plugins incl. IntelliJ Platform Gradle Plugin |
| `*.jetbrains.com` (`www`, `cache-redirector`, `plugins`, `download`) | ❌ **403 CONNECT — policy denial** | **IntelliJ Platform artifacts + JetBrains Runtime 25** |

**Impact.** With the current network policy, `./gradlew` cannot resolve
`intellijPlatform { intellijIdea("2026.2.0.1") }` or the JBR, so **`test`, `buildPlugin`,
`verifyPlugin`, `runIde` are not runnable in this sandbox.** The Milestone-0 acceptance
criteria that depend on the platform must be validated either (a) after the environment's
network policy is broadened to allow the `*.jetbrains.com` hosts above, or (b) on a local
machine. This is an environment property, not a spec defect. The proxy denial is a gateway
policy (403 CONNECT); it cannot and must not be worked around by disabling TLS/proxy.

Source files, grammar and pure-JVM logic can still be authored here; only platform-dependent
Gradle tasks are blocked.

---

## 8. Hierarchy and Diagrams APIs — VERIFIED (2026-10-31, for 1.13.0)

**Method, and why it matters here.** Both APIs were checked against the *bytecode of the platform
actually being built against* — `idea-2026.2.0.1` as resolved by Gradle — not against documentation.
`javap -v` was read for the class's own `RuntimeVisibleAnnotations`, i.e. the attribute block **after**
the class body, because an `ApiStatus$Internal` or `$Experimental` string anywhere in a class file only
proves *some member* is annotated. Grepping the file would have condemned classes that are fine and
cleared classes that are not: the first pass of this check did exactly that and reported
`DiagramDataModel` as `@Experimental` and `DiagramNodeBase` as `@Internal`, both of which are false
about the class.

### 8.1 Type hierarchy — no dependency, no licence

`com.intellij.ide.hierarchy.HierarchyProvider` is in `intellij.platform.lang.jar`;
`TypeHierarchyBrowserBase`, `HierarchyBrowserBaseEx`, `HierarchyTreeStructure`,
`HierarchyNodeDescriptor`, `HierarchyBrowserManager` are in `intellij.platform.lang.impl.jar`. The jar
name contains `impl`; the **package** does not, and §4.5 forbids `impl` *packages*. All seven carry no
`@ApiStatus` and no deprecation.

The extension point `com.intellij.typeHierarchyProvider` is declared in
`META-INF/LangExtensionPoints.xml` (`intellij.platform.ide.impl.jar`) with
`beanClass="com.intellij.lang.LanguageExtensionPoint"`, so it takes `language` +
`implementationClass`. `methodHierarchyProvider` and `callHierarchyProvider` exist alongside it and are
not used. `AlphaComparator` is in `intellij.platform.editor.ui.jar`, clean.

Behavioural fact that no signature reveals: **`HierarchyNodeDescriptor.update()` does not render.** Its
bytecode touches only `myBackgroundColor`, `ProjectViewTree.getColorForElement` and
`SmartElementDescriptor.update` — never `myHighlightedText`, which is the only field
`HierarchyNodeRenderer` reads (its bytecode calls `getHighlightedText`, `getIcon` and
`CompositeAppearance.customize`). A descriptor that inherits `update()` renders a tree of blank rows.
`CompositeAppearance` (`com.intellij.openapi.roots.ui.util`) is clean and provides
`textComment(text, comment)`, which is what the platform's own hierarchies use.

### 8.2 Diagrams — present, clean, but licence-gated

`com.intellij.diagram` ships as a bundled plugin (`plugins/uml/lib/uml-support.jar`, 214 public classes
under `com/intellij/diagram/`). Its own `<dependencies>` names `com.intellij.modules.jetbrains`;
`com.intellij.modules.ultimate` appears **only** inside its per-language content modules
(`intellij.diagram.java`, `.maven`, `.gradle`, `.vcs`, `.properties`), none of which this plugin uses.
It does embed `intellij.platform.commercial.verifier` (`loading="embedded"`, `visibility="private"`),
so the feature remains subject to a paid licence. Conclusion: the dependency must be **optional**
(`CLAUDE.md` §0-bis 12).

Extension points declared by that plugin: `com.intellij.diagram.Provider` and
`com.intellij.diagram.changesProvider` — only those two.

**Class-level annotations: none** on any of `DiagramProvider`, `BaseDiagramProvider`,
`DiagramDataModel`, `DiagramNode`, `DiagramNodeBase`, `PsiDiagramNode`, `DiagramEdge`,
`DiagramEdgeBase`, `DiagramElementManager`, `AbstractDiagramElementManager`,
`DiagramRelationshipManager`, `DiagramRelationshipInfo`, `DiagramRelationshipInfoAdapter`,
`DiagramRelationships`, `DiagramVfsResolver`, `DiagramCategory`, `DiagramNodeContentManager`,
`AbstractDiagramNodeContentManager`, `DiagramVisibilityManager`, `AbstractUmlVisibilityManager`,
`VisibilityLevel`, `DiagramColorManagerBase`, `DiagramNodeEditingManager`, `DiagramBuilder`,
`DiagramPresentationModel`, `DiagramDataKeys`, `extras.DiagramExtras`,
`extras.custom.CommonDiagramExtras`, `extras.EditNodeHandler`,
`actions.DiagramCreateNewElementAction`, `actions.DiagramCreateNewNodeElementAction`,
`actions.DiagramAddElementAction`, `actions.DiagramDefaultAddElementAction`, `DiagramFileType`,
`DiagramScopeManager`, `DiagramPsiScopeManager`, `DiagramElementsProvider`.

**Restricted members — three, and they are avoidable:** `DiagramDataModel.getRemovedElements()` and
`.getRemovedEdges()` are `@ApiStatus.Experimental`; `DiagramNodeBase.getFQN()` is
`@ApiStatus.Internal`. The public `getQualifiedName()` answers the same question.

Already-provided pieces, so nothing is drawn or invented by hand:
`DiagramRelationships.GENERALIZATION`, `.INTERFACE_GENERALIZATION`, `.REALIZATION`, `.DEPENDENCY`;
`DiagramCategory(Supplier<String>, Icon, enabledByDefault, …)`, which takes a supplier so
`PascalBundle::message` goes straight in; `VisibilityLevel(String, Supplier<String>)`.

Hooks that exist for writing from the canvas, relevant to 1.14.0:
`DiagramProvider.getCreateNewActions()`, `.getCreateNewNodeElementActions()`,
`.getNodeIntentionActions()`, with the platform actions `Uml.NewElement` and `Uml.NodeIntentions`.
`ShowUmlDiagram` is the action that opens a diagram, so no action of our own is registered.

### 8.2-bis Il parametro di tipo del provider deve essere `PsiElement` — VERIFIED (1.13.1)

Le interfacce Diagrams sono generiche su `T` e **cancellano a `Object`**, e la piattaforma le invoca con
l'elemento sotto il puntatore, non con l'elemento del nodo. Il bytecode di
`DiagramNodeQuickDocHintManager.createQuickDocHintFor` chiama
`invokeinterface DiagramElementManager.getNodeTooltip:(Ljava/lang/Object;)Ljava/lang/String;`
passando l'oggetto che sta per ricevere il tooltip: dentro un nodo è un **membro**.

Conseguenza: un element manager tipato su qualcosa di più stretto riceve un `checkcast` nel proprio
metodo bridge e lancia `ClassCastException` al primo tooltip. Il provider della piattaforma lo evita
nel solo modo possibile — `JavaUmlProvider extends DiagramProvider<PsiElement>` e
`JavaUmlElementManager extends AbstractDiagramElementManager<PsiElement>` — quindi `PsiElement` è l'uso
previsto, non un aggiramento. Riguarda ogni metodo tipato su `T`, non solo `getNodeTooltip`.

### 8.3 Stub index — a platform rule found by a failing test, not by reading

`StubIndex.getElements` called **inside** a `StubIndex.processAllKeys` callback throws
`IllegalStateException: Nesting processElements call under other stub index operation can lead to a
deadlock` (`StubIndexEx.processElements:158`): the key enumerator is still iterating under its own read
lock. Keys must be materialised with `getAllKeys` first. The streaming form is correct only where the
platform drives both phases itself, as it does for `ChooseByNameContributorEx`.

### 8.4 Il paint della 2026.3 e il Diagrams plugin — VERIFIED (2026-11-07, per 1.44.1)

Letto con `javap -c -p` sui jar dell'IDE installato (`IU-263.7307.200`, `lib/intellij.platform.locking.impl.jar`,
`plugins/uml/lib/uml-support.jar`, `plugins/uml/lib/modules/intellij.diagram.java.jar`) e confrontato con
`idea-2026.2.0.1`.

- **`uml-support.jar` è identico in 262 e 263** (stesse classi, stesse dimensioni): è cambiata la piattaforma.
- **`NestedLocksThreadingSupport.handleLockAccess`**: legge la `LockingProhibition` thread-local; se ha un
  `logger` costruisce `LockAccessDisallowed("Attempt to take read lock was reported …")`, lo passa al logger e
  **ritorna** (la read action gira senza lock); senza logger il messaggio dice `prevented` e l'eccezione è
  lanciata. Il paint usa la forma soffice (`withLocksSoftlyProhibited`); il logger è quello di
  `EditorTabbedContainer`, da cui il `SEVERE` con quel nome. Dentro, `PsiFileImpl.assertReadAccessAllowed` →
  `ThreadingAssertions.softAssertReadAccess` → `trySoftAssertReadAccessWhenLocksAreForbidden` → `LOG.error`
  «This thread requested read access, but it does not have permission to use locks»; anche
  `assertReadAccess` (duro) degrada a soffice quando il lock è vietato.
- **Chi chiama il provider nel paint**: `DefaultUmlRenderer.tuneNode` → `DiagramExtras.createNodeComponent` →
  `DiagramNodeContainer.<init>` → `DiagramNodeHeaderComponent.createLabel` →
  `DiagramNodeDeferredIconsEvaluator.registerEvaluationOrGetReadyIcon(Iconable, …)` → `node.getIcon(0)` →
  `getIcon()`; `DiagramNodeBodyComponent.getNodeItems` → `ReadAction.computeBlocking` →
  `DiagramElementManager.getNodeItemsAccordingToCurrentContentSettings(node, builder)` →
  `node.getIdentifyingElement()`, `elementManager.getNodeItems(element, builder)`, per ogni elemento
  `contentManager.isInCategory(element, item, category, builder)` e il livello di visibilità;
  `DiagramNodeBodyComponent.getListCellRendererComponent` → `DiagramNodeItemComponent.setUp` →
  `elementManager.getItemIcon(element, item, builder)`. `DiagramNodeBase.computePresentableTitle` →
  `elementManager.getPresentableElementTitle(element, builder)` → `getElementTitle(element, builder)` →
  `getElementTitle(element)`. `registerEvaluationOrGetReadyIcon` valuta subito un'icona non differita
  (`DiagramIconUtil.isDeferred`), quindi un'icona già calcolata non costa nulla.
- **`PsiDiagramNode.getElement()`** è `ReadAction.computeBlocking(() -> myPointer.getElement())` con
  `lastGoodPsiElement` di riserva: `getIdentifyingElement()` nel paint è di per sé una read action.
- **`DiagramNodeBase.precachePresentation()`** (chiamato da `DiagramDataModel.updateNodePresentations`) scalda
  `getFQN`, `getVisibilityLevel`, `getIcon` (anche in user data) e `getPresentableTitle`; `getQualifiedName`,
  `getPresentableTitle` e `getVisibilityLevel` sono `nullableLazyValue` in user data. Non basta: il primo paint
  non aspetta la precache.
- **Il modello JetBrains**: `JavaUmlNode` tiene l'icona in `NullableLazyValue<Icon>`; `JavaUmlDataModel` ha
  `Map<SmartPsiElementPointer, JavaUmlNodeItems> myNodesItems` riempita in `refreshDataModel`
  (`updateNodesItems`, `updateNodesItemsPresentation` → `forcePresentationEvaluation()`), e
  `JavaUmlElementManager.getNodeItems/getItemIcon/getItemName(element, builder)` leggono
  `builder.getDataModel()` (`getItemsOf`, `getItemIcon`: null se il nodo non è in cache);
  `JavaUmlCategoryManager.isInCategory` è una catena di `instanceof`. `PascalDiagramPresentation` è la stessa
  forma con l'identità PSI come chiave.
- **API usate, pulite in 262 e 263** (annotazioni del membro e attributo `Deprecated`):
  `DiagramElementManager.getNodeItems(T, DiagramBuilder)`, `getElementTitle(T, DiagramBuilder)`,
  `getPresentableElementTitle(T, DiagramBuilder)`, `getItemIcon(T, Object, DiagramBuilder)`,
  `getItemName(T, Object, DiagramBuilder)`, `DiagramDataModel.getVisibilityManager()`,
  `getNodeContentManager()`, `DiagramNode.precachePresentation()`, `ReadAction.computeBlocking`,
  `Application.isReadAccessAllowed`. **Deprecate**: `ReadAction.compute`, `DiagramElementManager.getItemName(Object,
  DiagramBuilder)` (2 arg), `getItemType(Object)`, `getItemIcon/getItemName(Object, DiagramState)`.
  **`@ApiStatus.Internal`**: `ApplicationEx.withLocksProhibited`, `Application.getLockProhibitedAdvice`,
  `ThreadingSupport` — quindi un test non può vietare il lock: `PascalDiagramPaintPathTest` esegue il percorso
  del paint su un pooled thread **senza** read action, dove ogni lettura PSI è un `LOG.error` e quindi un
  fallimento.
- **L'hover non è paint**: `DiagramPresentationModelImpl.getNodeTooltip` → `elementManager.getNodeTooltip(element)`
  è chiamato da `EditModePeerImpl.getNodeTip` dentro `mouseMoved` senza read action; una lettura dell'indice lì
  (`StubIndex.getElements` → `ensureUpToDate` → `PsiDocumentManagerBase.getUncommittedDocuments` →
  `assertReadAccess`) **lancia** («Unhandled exception in ExecutionInitiator(USER)»).
- **Deprecate nella 263, pulite nella 262** (trovate dal verifier al primo giro su `263.7307.200`):
  `DynamicBundle(String)` → `DynamicBundle(Class<?>, String)`; `FileEditorManager.openFile(VirtualFile, boolean)`,
  `openFile(VirtualFile)`, `openFile(VirtualFile, boolean, boolean)` e `openTextEditor(OpenFileDescriptor, boolean)` →
  `OpenFileDescriptor(Project, VirtualFile).navigate(boolean)` (il rimpiazzo nativo, `suspend openFile(VirtualFile,
  FileEditorOpenRequest)`, esiste solo nella 263). `OpenFileDescriptor` e `DynamicBundle` non hanno annotazioni di
  classe in nessuna delle due build: le `ApiStatus$…` nel loro constant pool sono voci `InnerClasses`, non
  annotazioni (lo stesso falso positivo di §8).


### 8.5 PasBuild: notifica nell'editor, listener VFS, processo — VERIFIED (2026-12-07, per 1.45.0)

`javap -v -p` su `262.8665.337` (cache Gradle) e `263.7307.200` (IDE installato), annotazioni e attributo
`Deprecated` **del membro**:

- **Puliti**: `EditorNotificationProvider.collectNotificationData(Project, VirtualFile)`;
  `EditorNotificationPanel(FileEditor, Status)`, `setText`, `createActionLabel(String, Runnable)`;
  `EditorNotifications.getInstance(Project)`, `updateNotifications(VirtualFile)`, `updateAllNotifications()`;
  `BulkFileListener.after(List)`; `ProcessListener.onTextAvailable(ProcessEvent, Key)` (interfaccia con default).
- **Deprecati, non usati**: `EditorNotificationProvider.CONST_NULL` (si restituisce `null`),
  `EditorNotifications.updateNotifications(EditorNotificationProvider)`, `EditorNotificationPanel.myLabel`.
- **`@ApiStatus.Internal`, non usati**: `EditorNotifications.scheduleUpdateNotifications(TextEditor)`,
  `EditorNotificationPanel.getBackgroundColorKey/getFallbackBackgroundColor/getOverriddenBackgroundColor/setClassConsumer`.
- L'EP `com.intellij.editorNotificationProvider` è dichiarato in `intellij.platform.ide.impl.jar`.
- **Gson** (`com.google.gson.JsonParser`) è in `lib/intellij.libraries.gson.jar` su entrambe le build: usato per
  il JSON di `pasbuild resolve`, nessuna dipendenza aggiunta al pacchetto.

Un lettore di questo elenco con `grep` sull'intero output di `javap` sbaglia attribuzione: `Deprecated: true`
segue il membro a cui appartiene, e il primo che compare in `EditorNotificationProvider` è di `CONST_NULL`, non
di `collectNotificationData`.

### 8.6 Blaise: avviso della run configuration, percorso di un VirtualFile — VERIFIED (2026-12-07, per 1.46.0)

`javap -v -p` su `262.8665.337` e `263.7307.200`, annotazioni e attributo `Deprecated` del membro:

- **Puliti**: `RuntimeConfigurationWarning(String)`; `VirtualFile.toNioPath()`, `VirtualFile.isInLocalFileSystem()`;
  `ReadAction.computeBlocking` (già in uso, 0-bis 5); `PsiTreeUtil.getChildOfType`.
- Nessun extension point nuovo: il driver del compilatore è codice del plugin, non una registrazione.
- **Gson** come in §8.5, ora anche per `blaise --diagnostics=json`.

Fatti su Blaise 0.16.2 e PasBuild 1.11.1, misurati eseguendoli (dettaglio in `docs/HISTORY.md`, stessa data):
un argomento sconosciuto termina la build (`Unknown flag: -O2`, exit 1); `-d <sym>` e `-Fl <dir>` sono alias
accettati, come parole separate; `{$I x.inc}` è compilato come un commento; `--output X` con target Windows
produce `X.exe`; `--diagnostics=json` scrive su stdout un oggetto per riga, il testo va su stderr; PasBuild
sceglie il primo `<compiler>` dichiarato e rifiuta per nome un `--compiler` non dichiarato.

### 8.7 Pagine a due linguaggi (template) e HTML — VERIFIED (2026-12-07, per 1.48.0)

`javap -v -p` sulla `262.8665.337` per le classi e i membri usati; `verifyPlugin` `Compatible` sulle tre build
della matrice senza righe di API deprecate, sperimentali o interne.

- **Puliti**: `MultiplePsiFilesPerDocumentFileViewProvider`, `TemplateLanguageFileViewProvider`
  (`getBaseLanguage`, `getTemplateDataLanguage`), `TemplateLanguage`, `FileViewProviderFactory`,
  `TemplateDataElementType(String, Language, IElementType, IElementType)`, `OuterLanguageElementType`
  (package `com.intellij.psi.tree`, in `intellij.platform.core.impl.jar`), `PsiFileImpl.setContentElementType`,
  `LayeredLexerEditorHighlighter`, `LayerDescriptor`, `EditorHighlighterProvider`, `LexerBase`, `HTMLLanguage`.
- **Da non usare**: `TemplateLanguageFileViewProvider.getContentElementType(Language)` è `@Experimental`;
  in `TemplateDataElementType` sono deprecati `appendCurrentTemplateToken(StringBuilder, …)`,
  `getTemplateDataInsertionTokens()` e `createOuterLanguageElement(…)`, e `TREE_PATCHER` è `@Internal`.
- **Extension point** letti dai jar: `lang.fileViewProviderFactory` (`Core.xml`), `editorHighlighterProvider`
  (per file type, `PlatformExtensionPoints.xml`), `lang.formatter` (`CodeStyle.xml`).
- `HTMLLanguage` sta in `intellij.xml.parser.jar`: la dipendenza è `com.intellij.modules.xml`, opzionale.
- **Fatti trovati con un test**: gli annotator sono scelti per lingua dell'elemento, non del file; il
  `PsiBuilder` crea `PsiWhiteSpace` per ogni tipo nell'insieme degli spazi e ne perde il tipo; un linguaggio
  dialetto eredita le registrazioni `language=` del linguaggio base, formatter compreso.

Fatti su Pascal Script (commit 20c4c18, dietro il server `pspd`), misurati servendo 85 pagine: l'elenco è in
`docs/HISTORY.md` alla stessa data. **Sostituiti il 2026-12-19** dai fatti sull'interprete del server
(`pspscript.pas`, server 13c99c6 compilato con Blaise), misurati servendo 159 pagine di forme e 190 di nomi:
l'elenco è in `docs/HISTORY.md` a quella data e, eseguibile, in `PspScriptSubsetTest` e `PspServerApiTest`.
