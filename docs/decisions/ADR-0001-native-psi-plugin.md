# ADR-0001 — Native PSI language plugin (not LSP, not a syntax highlighter)

- **Status:** Accepted
- **Date:** 2026-07-26
- **Context of decision:** pre-implementation ("sharpening") phase, before any code.
- **Supersedes / relates to:** `CLAUDE.md` §0.1, §1, §4.4–4.5.

## Context

We are building Object Pascal / Free Pascal support for IntelliJ IDEA 2026.2. The
implementation model must be chosen before writing the lexer/parser, because it dictates the
entire architecture (navigation, refactoring, indexing, threading) and is effectively
irreversible once code exists.

Candidate models:

1. **Native IntelliJ language plugin** — JFlex lexer + Grammar-Kit parser → PSI, with
   references, stub indices and platform services.
2. **Language Server (LSP) wrapper** — delegate to an external Pascal language server.
3. **Syntax-highlighter-only plugin** — TextMate-style tokens, no semantic model.
4. **Fork of I-Pascal** — reuse the existing third-party plugin.

## Decision

Build a **native IntelliJ PSI-based language plugin** (option 1).

## Rationale

- **Refactoring & navigation quality.** Reliable Rename, Find Usages, Go to Declaration and
  type-aware completion require a real PSI with references and case-insensitive stub indices —
  the platform's own model. LSP cannot match the depth of the platform's refactoring engine for
  a case-insensitive language with unit/interface/implementation visibility rules.
- **Error tolerance.** The parser must stay useful while code is incomplete (`CLAUDE.md` §1.3).
  Grammar-Kit's `pin`/`recoverWhile` gives fine-grained recovery; an external LSP would couple
  interactivity to a compiler that generally wants complete input.
- **FPC stays the source of truth for compilation** (`CLAUDE.md` §1.3, §0.1). The plugin models
  syntax/semantics incrementally for IDE interactivity; it does not reimplement the compiler.
  This is complementary to, not a replacement for, FPC — so an LSP layer is unnecessary weight.
- **Platform-native UX.** Users expect the same interaction model as other JetBrains languages
  (Structure View, breadcrumbs, semantic highlighting, quick docs) — cheapest and most coherent
  via native extension points.
- **Legal.** I-Pascal ships with **no license** (verified 2026-07-26, `docs/VERIFICATION.md` §6):
  its source cannot be reused. A native, clean implementation is therefore also the only lawful
  path. Public behavior and feature inventory may be observed; creative expression may not be
  copied.

## Consequences

- Requires authoring and maintaining a JFlex grammar and a Grammar-Kit BNF, plus PSI mixins,
  stub indices and a resolve engine — significant, milestone-phased work (`CLAUDE.md` §8–§12).
- Binds us to public IntelliJ Platform APIs only (no internal/impl, no reflection into the
  platform — `CLAUDE.md` §4.5), and to the platform's threading contracts. The 2026.1 read-action
  deprecations (`ReadAction.compute/run` → `readAction {}`/`nonBlocking`) and the
  `OSProcessHandler.waitFor()`-on-EDT error apply and are tracked in `docs/VERIFICATION.md` §4.
- No dependency on the Java plugin; minimal dependency is `com.intellij.modules.platform`.
- The grammar foundations are fixed up front in `docs/GRAMMAR-DESIGN.md` so coverage can grow in
  tranches without revisiting them.

## Rejected alternatives

- **LSP wrapper:** weaker refactoring/indexing for a case-insensitive language; adds an external
  process dependency for interactivity. Rejected.
- **Highlighter-only:** does not meet the product goal of navigation/refactoring. Rejected.
- **Fork I-Pascal:** no license → not lawfully reusable; also inherits historical constraints
  we want to avoid (`CLAUDE.md` §0.1). Rejected.
