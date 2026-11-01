# Grammar design decisions (pre-implementation)

Design rationale for the Pascal lexer (`Pascal.flex`) and parser (`Pascal.bnf`) **before**
any grammar is written. These are the three hardest problems in the whole project; deciding
them up front prevents expensive rewrites. Each decision is testable and reversible only at
high cost, so it is argued explicitly.

Applies to Milestones 1–2 (Tasks 4–5). Complements `CLAUDE.md` §8, §9, §20.

---

## Decision 1 — Case-insensitivity: keyword table in the lexer, not duplicated rules

**Problem.** Pascal keywords are case-insensitive (`Begin` = `BEGIN` = `begin`), but string
literals and identifiers must preserve their original case for rendering and rename. A naive
JFlex grammar would either duplicate ~90 keyword rules per casing, or misuse a global
case-insensitive mode.

**Options considered.**
- **(a) `%ignorecase` (global JFlex caseless mode).** Rejected. It makes *every* rule caseless.
  `yytext()` still preserves case, so identifiers survive — but it is a blunt global switch that
  future rules can trip over, and it obscures intent. No upside over (c).
- **(b) One JFlex rule per keyword written twice (upper/lower) or with char-classes
  `[Bb][Ee][Gg][Ii][Nn]`.** Rejected. ~90 keywords × verbose char-classes = an unreadable,
  error-prone `.flex`, and every dialect keyword added later multiplies the noise.
- **(c) Lex an identifier, then resolve keyword-vs-identifier via a single lowercased lookup
  table.** **CHOSEN.**

**Chosen design.**
- The lexer has ONE identifier rule: `[A-Za-z_][A-Za-z0-9_]*`.
- On match it calls a helper `keywordType(yytext())` that lowercases with `Locale.ROOT` and looks
  up a single `Map<String, IElementType>`; returns the keyword token type or `IDENTIFIER`.
- The lowercasing key is the *same* canonical function the whole plugin uses
  (`String.toPascalKey()` = `lowercase(Locale.ROOT)`, `CLAUDE.md` §11.3). One definition of
  "case-insensitive equality" across lexer, indices and resolve — no divergence.
- **Turkish-locale trap:** never use the default locale. `"INDEX".lowercase()` under `tr-TR`
  yields `ındex` (dotless ı) and breaks keyword matching. `Locale.ROOT` is mandatory and must be
  covered by a test (spec §11.3 already requires a Turkish-locale test).

**Consequences.**
- Adding a keyword = one map entry. Dialect/mode-specific keyword sets become map variants.
- Highlighting works because the lexer returns real keyword token types.
- Context-sensitive keywords (identifiers that are only keywords in some positions — e.g.
  `name`, `read`, `write`, `index`) are **not** put in the map; they stay `IDENTIFIER` and are
  recognized structurally by the parser. Spec §8.5 warns against over-claiming keywords.

---

## Decision 2 — Compiler directives are distinct tokens, treated as skippable in Phase 1

**Problem.** `{ ... }`, `(* ... *)` and `// ...` are comments, but `{$...}` and `(*$...*)` are
compiler directives that (eventually) change which code is active. They must be visually and
semantically distinct from comments, yet in the first phase the parser must stay simple and
tolerant.

**Chosen design.**
- **Lexer distinguishes by peeking the char after the opener:**
  - `{` `$` … `}` → `COMPILER_DIRECTIVE`; `{` (not `$`) … `}` → `BLOCK_COMMENT`.
  - `(*` `$` … `*)` → `COMPILER_DIRECTIVE`; `(*` (not `$`) … `*)` → `BLOCK_COMMENT`.
  - `//` … EOL → `LINE_COMMENT`.
- **Non-nesting by default.** FPC only nests comments under `{$modeswitch nestedcomments}`;
  the default (and MVP) treats `{...}`/`(*...*)` as flat, closing on the first terminator.
- **Unterminated comment/directive → a single recoverable token to EOF** (spec §8.4), never an
  exception, never a zero-length loop.
- **ParserDefinition treats `COMPILER_DIRECTIVE` like comments: in the "skippable" set** so the
  parser is directive-agnostic in Phase 1. Directives are retained in the PSI as leaf elements
  (for highlighting now, and references/semantics later) but do **not** participate in grammar
  rules. This is what keeps the parser tolerant of `{$IFDEF}`-riddled real code without modeling
  conditional compilation yet (spec §20.4 Phase 1).

**Deferred (Phase 2/3, explicitly out of MVP).** Evaluating `{$IFDEF}`/`{$IF}` branches, marking
inactive branches, and project defines. Phase-1 PSI must survive these constructs as inert
leaves; nothing here forecloses the later phases.

**Amended by ADR-0002 (1.31.0).** Phases 2/3 landed (1.26.0–1.28.0: evaluation, greying, stub-less
dead branches) without changing this decision, and it broke on conditionals that split a single construct —
`FindHandle : {$ifdef X}Pointer{$else}THandle{$endif};`, `Array[0..{$ifdef CPU16}32766{$else}32767{$endif}]` —
which reached the parser as `Pointer THandle` and cost the rest of their section through recovery. Since
1.31.0 the parser's lexer (`PascalConditionalLexer`, installed by `PascalFileElementType`) collapses every
range the evaluator **proves** inactive into one `INACTIVE_CODE` comment-group token; the directives stay
tokens, undecidable branches stay parsed, the highlighting lexer stays plain. "Both branches in the PSI"
now reads "both branches in the *text*; the dead one as a single leaf".

---

## Decision 3 — `{$I include}` is a reference in Phase 1, never physical text inlining

**Problem.** `.inc` fragments are contextual; naive handling either inlines text (corrupts the
document model) or produces an error cascade when the fragment is opened standalone.

**Chosen design.**
- `{$I name.inc}` / `{$INCLUDE …}` stays a `COMPILER_DIRECTIVE` leaf. A `PsiReference` on that
  leaf resolves the path to the target file for navigation + "file not found" diagnostics
  (spec §20.5 Phase 1). **No text is copied into the including document** (spec §20.5).
- **`.inc` root parsing is lenient.** Because context is unknown, the `.inc` root rule accepts a
  best-effort sequence of declarations/statements with recovery, so opening an include alone
  yields highlighting + partial PSI, not a wall of errors (spec §3.2).
- Composing include symbol visibility into the includer is deferred to the semantic phase.

---

## Decision 4 — Error-recovery skeleton: pin + recoverWhile at declaration/statement boundaries

**Problem.** One broken declaration must not delete the PSI after it; but blanket
`recoverWhile` hides real errors.

**Chosen design (introduced incrementally, each with a failing incomplete-fixture test first —
spec §9.8).**
- **Synchronization tokens:** `;`, `begin`, `end`, `interface`, `implementation`, the section
  keywords (`const`, `type`, `var`, `threadvar`, `resourcestring`, `label`), routine starters
  (`procedure`, `function`, `constructor`, `destructor`, `operator`), and the final `.`.
- **`recoverWhile`** on declaration- and statement-level rules uses a dedicated negative
  predicate rule (e.g. `decl_recover ::= !(';' | 'begin' | 'end' | section-starters | …)`),
  never a global catch-all.
- **`pin`** is set at the first token that *commits* a rule (e.g. after the `unit`/`program`
  keyword, or after a routine's name), so the parser emits one targeted error instead of
  backtracking and duplicating diagnostics (spec §9.8: "evitare errori duplicati").
- **Nominal nodes are preserved** even when a declaration is truncated (spec §9.8), so indices
  and navigation still see the name.
- Mandatory incomplete fixtures from spec §9.8 (truncated routine header, unclosed class,
  dangling `:=`, `uses` without terminator) are the acceptance gate for this skeleton.

---

## Decision 5 — Shared token model: one `PascalTypes`, no divergence between lexer and parser

Grammar-Kit generates `PascalTypes` (the `elementTypeHolderClass`) from `Pascal.bnf`. The lexer
must import token constants from that same holder — **not** a hand-written parallel set
(spec §8.4). Sequencing:
- Task 4 (lexer) runs before Task 5 (parser exists). Per spec §8.4, use a **documented transient
  token holder during Task 4 that is deleted in Task 5** once `PascalTypes` is generated. Do not
  leave two permanent token sets. The transient holder is tracked in `docs/HISTORY.md` and removed
  as the first step of Task 5.

---

## What this de-risks

The three classic ways a Pascal IntelliJ grammar dies — case-insensitivity hacks, directives
mishandled as comments, and error cascades — are decided here with concrete, testable choices
that match FPC semantics and the platform's PSI model. Grammar coverage still grows in tranches
(spec §21), but the *foundations* above do not need to be revisited as coverage expands.
