# Project status

**Phase:** pre-implementation ("sharpening the axe") — no product code yet.
**Last updated:** 2026-07-26.
**Branch:** `claude/jetbrains-intellij-plugin-41mry2`.

## Where we are

The specification (`CLAUDE.md`, authored separately) has been **verified, not assumed**. Every
pinned version, build-DSL signature, platform API and the legal baseline were checked against
authoritative 2026 sources. Result: **0 critical findings** — the spec is accurate and internally
consistent. Details and sources in `docs/VERIFICATION.md`.

Design foundations for the highest-risk component (lexer/parser) are decided in
`docs/GRAMMAR-DESIGN.md`. The native-PSI architecture choice is recorded in
`docs/decisions/ADR-0001-native-psi-plugin.md`.

## Deliverables so far (this phase)

| File | Purpose |
|---|---|
| `docs/VERIFICATION.md` | Fact-check of all versions/APIs/toolchain + legal + environment constraint, with sources |
| `docs/GRAMMAR-DESIGN.md` | Five decided lexer/parser foundations (case-insensitivity, directives, includes, recovery, token model) |
| `docs/GRAMMAR-COVERAGE.md` | Living coverage matrix seeded with tranches A–E |
| `docs/TESTING.md` | Test pyramid, fixtures, FPC differential layer, corpus license discipline |
| `docs/decisions/ADR-0001-native-psi-plugin.md` | Architecture decision: native PSI plugin |
| `docs/STATUS.md` | This file |
| Milestone-0 bootstrap | `settings.gradle.kts`, `build.gradle.kts`, `gradle.properties`, `plugin.xml`, `PascalBundle.{kt,properties}`, `.gitignore`, `.editorconfig`, `gradle-wrapper.properties`, `README.md` — **authored, validate locally** |

## Decisions recorded

- **Repository license:** deferred. No `LICENSE` file; treat everything as all-rights-reserved
  until decided (`CLAUDE.md` §33).
- **I-Pascal reuse:** **not permitted** — I-Pascal ships with no license (verified). Clean
  implementation is mandatory (`docs/VERIFICATION.md` §6).
- **Architecture:** native PSI plugin (ADR-0001).

## Spec deltas to apply during Task 1 (from verification)

1. §6.3.1: `pathToParser`/`pathToPsiRoot` are **current**, not legacy; the legacy props are
   `targetOutputDir` (lexer) and `targetFile`.
2. Pin bundled generator defaults: JFlex **1.10.17**, Grammar-Kit **2023.3.4**, `idea-flex.skeleton`.
3. Threading section: add the 2026.1 deprecations — `ReadAction.compute/run`/`runReadAction()`
   → `readAction {}`/`smartReadAction {}`/`ReadAction.nonBlocking()`; AWT handlers no longer under
   write-intent lock; **`OSProcessHandler.waitFor()` on EDT/read-lock logs `LOG.error`** (hits the
   Milestone-8 FPC run config).
4. Note IDEA 2026 unification — `intellijIdea(...)` is the preferred dependency helper.
5. `since-build=262` is correct (ignore the JetBrains docs table's `261` typo).
6. FPC output parser must key on severities **Fatal / Error / Warning / Note / Hint**.

## Environment constraint (this remote session)

This session's egress proxy denies `*.jetbrains.com` (403 CONNECT). The IntelliJ Platform
artifacts and JetBrains Runtime 25 are therefore **not fetchable here**, so
`test`/`buildPlugin`/`verifyPlugin`/`runIde` cannot run in this sandbox. **Build and validation
happen on the local machine** (IntelliJ IDEA 2026.2 already installed there). Authoring of
sources, grammar and pure-JVM logic is unaffected. See `docs/VERIFICATION.md` §7.

## Not started (next: the local "coding hour")

- **Finalize the Gradle wrapper locally:** run the `gradle wrapper --gradle-version 9.5.0 …`
  command (README) to materialize `gradlew`, `gradlew.bat`, `gradle-wrapper.jar`; verify the JAR
  SHA-256 `497c8c2a…a9c7`. Then commit those four wrapper artifacts.
- `CLAUDE.md` to be added to the repo (Task 1, step 2), with the six spec deltas above applied.
- Milestone-0 acceptance commands (`clean test verifyPluginProjectConfiguration
  verifyPluginStructure buildPlugin`, plus `runIde` + install-from-disk) — run locally.
- A Milestone-0 smoke test (plugin descriptor loads) once the platform test framework resolves
  locally.
