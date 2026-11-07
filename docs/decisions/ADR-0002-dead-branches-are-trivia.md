# ADR-0002 — A provably dead conditional branch is trivia for the parser

- **Status:** Accepted
- **Date:** 2026-11-01 (decided with the project owner; shipped in 1.31.0)
- **Context of decision:** after 1.26.0–1.30.0, with the conditional evaluator, the configuration and the
  stub-less dead branches already in place.
- **Supersedes / relates to:** amends `docs/GRAMMAR-DESIGN.md` decision 2 ("directives are skippable
  tokens; both branches are parsed"); `docs/ROADMAP.md` open question 14; `CLAUDE.md` §0-bis rule 14.

## Context

Decision 2 kept both branches of every `{$IFDEF}` in the PSI: directives are comment-like tokens, the
parser never sees them, and the inactive branch is only greyed out by an annotator and, since 1.28.0,
refused a stub. That holds for a conditional that wraps whole declarations. It cannot hold for one that
splits a single construct:

```pascal
TByteArray = Array[0..{$ifdef CPU16}32766{$else}32767{$endif}] of Byte;
function QueryInterface({$IFDEF FPC_HAS_CONSTREF}constref{$ELSE}const{$ENDIF} IID: TGUID; out Obj): HResult;
FindHandle : {$ifdef FINDHANDLE_IS_POINTER}Pointer{$else}THandle{$endif};
```

The parser reads `[0..32766 32767]`, `constref const IID`, `Pointer THandle`: no rule can accept them, and
each one, through recovery, cost the rest of its `type` section. Measured on `/usr/share/fpcsrc` at 1.30.0,
these three shapes were the **only** reason `Exception`, `TStream`, `TStringList`, `TFileStream` and every
method on them had no declaration to go to. Recovery predicates were tried and rejected: one loose enough to
digest the debris of a dropped class body also eats the routine headings that legitimately follow a type
section. The evaluator has known which branch is dead since 1.26.0; only the parser did not.

## Decision

The parser's lexer (`lexer/PascalConditionalLexer`, installed by `parser/PascalFileElementType.doParseContents`)
collapses every range the evaluator **proves** inactive into one `INACTIVE_CODE` token, grouped with the
comments. The parser steps over it; the text stays in the tree as a single leaf. The directives that open and
close the branch remain ordinary `COMPILER_DIRECTIVE` tokens.

- The configuration is the file's own — strict for a project unit, lenient for a library file or a fragment —
  the same `PascalDefinesSettings.configurationFor` the stub builder and the annotator use. What the parser
  skips, the editor greys and the index leaves out: one predicate, three consumers.
- Only *proven* dead code is collapsed. A symbol the lenient reading cannot judge keeps both branches parsed,
  exactly as before.
- The highlighting lexer is untouched: dead code keeps its colours and brace matching, and the annotator
  paints it grey on top.
- A configuration change reparses every Pascal file (`configurationChanged()` already did).

This is what Lazarus and Delphi do.

## Consequences

- `sysutilh.inc` and `classesh.inc` parse to their end (with `class of`, `type T`, variant records, nested
  sections, `array of const`, `class property` from 1.30.0–1.31.0): the standard classes resolve.
- Inside a dead branch there is no PSI: no structure view, no rename, no inspection, no completion. Editing
  it works; it is text. Switching the configuration brings it back.
- A declaration present in both branches of a conditional has one PSI element, not two; rename touches the
  live one. FPC semantics.
- Stub trees already excluded dead declarations (1.28.0); the AST now agrees by construction. `stubVersion`
  13, because the same text parses into a different tree.
- Tests that pinned "dead code stays in the PSI" were revised; `PascalDeadBranchParsingTest` pins the new
  contract, `PascalRtlIntegrationTest.testTheStandardClassesResolve` proves it on the real RTL.
