# Testing strategy

Operationalizes CLAUDE.md §22. The goal is a fast, deterministic suite that pins behavior
(golden tests), plus an opt-in differential layer that checks ambiguous Pascal semantics against
a real FPC. **Note:** platform-dependent tests run on a local machine / CI with the IntelliJ
Platform available — not in the current remote sandbox (`docs/VERIFICATION.md` §7).

## 1. Test pyramid

**Pure JVM (no IDEA):** fast unit tests for logic that does not need the platform —
case-insensitive key normalization, FPC command builder, FPC output parser, XML (.lpi) model,
path macros, type utilities. These must not boot IDEA.

**Light platform tests (`BasePlatformTestCase` / `ParsingTestCase`):** parsing, PSI, resolve,
completion, formatter, inspections, find usages, rename. The bulk of the suite; keep on Linux.

**Heavy / integration (only where needed):** run configurations, project import, real indexing,
process execution, FPC/lazbuild.

**Manual smoke:** `runIde`, install-from-ZIP, open a real project, edit, build/run.

## 2. Test class naming (CLAUDE.md §22.2)

`PascalLexerTest`, `PascalParserTest`, `PascalIncompleteParserTest`,
`PascalStubSerializationTest`, `PascalUnitResolveTest`, `PascalMemberResolveTest`,
`PascalCompletionTest`, `PascalFindUsagesTest`, `PascalRenameTest`, `PascalFormatterTest`,
`PascalCompilerOutputParserTest`, `PascalRunConfigurationTest`, `LazarusProjectImporterTest`.

## 3. Fixture conventions

- `<caret>` — caret position; `<selection>…</selection>` — selection range.
- `*.after.pas` — expected result of a quick-fix / refactoring.
- `*.txt` — expected AST/PSI dump for parser golden tests.
- `*.expected` — expected compiler-output parse.
- Resolve tests assert **file + offset** of the target, never just the name text (CLAUDE.md §B.3).
- testData layout mirrors CLAUDE.md §5: `src/test/testData/{lexer,parser,parserErrors,formatter,
  resolve,completion,findUsages,rename,inspections,compilerOutput,projects,lazarus}`.

## 4. Golden-test discipline (CLAUDE.md §22.5)

When a golden file changes: inspect the diff, never bulk "update all", explain the change, and
confirm error-recovery did not regress. A golden diff is a review event, not a rubber stamp.

## 5. Regression protocol (CLAUDE.md §22.6)

Every fixed bug adds: a minimal failing fixture → a named test (with issue ref) → the fix →
green test → changelog entry if user-visible.

## 6. FPC differential tests (opt-in)

For semantics that are ambiguous from docs alone (overload resolution, resolution order, literal
suffixes, mode-dependent behavior), compile a minimal program with the configured FPC and compare.

```
src/test/testData/fpcDifferential/<case>/
├── main.lpr
├── unit1.pas
└── expected.json
```

Gated behind an env var so normal CI does not require FPC:

```bash
FPC_EXECUTABLE=/usr/bin/fpc ./gradlew fpcIntegrationTest
```

The FPC output parser under test must key on the real FPC severities — **Fatal, Error, Warning,
Note, Hint** — and the `file(line,col) Severity: text` format (`docs/VERIFICATION.md` §5).

**Version matrix.** The development baseline is FPC **3.2.3**, but **3.2.2 is the minimum
supported** version (it is the latest stable upstream, so most users will have it). Differential
cases should therefore be runnable against both, and the toolchain detection tests must assert a
version *range* rather than an exact string match — see `CLAUDE.md` §0-bis item 8.

## 7. Real-world corpus — with license discipline

Beyond hand-written fixtures, exercise the parser on real Pascal. **After the I-Pascal finding
(`docs/VERIFICATION.md` §6), no external source is used without checking its license.**

**Rules.**
- **Prefer reference-by-manifest over vendoring.** Do not copy third-party source into this repo.
  Instead keep a manifest entry per corpus with **URL, commit, license, checksum, purpose**
  (CLAUDE.md §18.5). The corpus is fetched by an opt-in task, not committed.
- **Hand-written fixtures are the default** for unit/light tests — originally authored here, no
  third-party license attaches, full control over edge cases.
- If a minimal snippet from a permissively/LGPL-licensed source is ever vendored, verify the
  specific file's license first and preserve required notices.

**Candidate corpora (verify license before use — do not assume):**

| Corpus | Typical license (verify per-repo) | Use |
|---|---|---|
| FPC RTL / packages | LGPL-with-static-linking-exception (verify) | broad `objfpc`/`delphi` coverage |
| Lazarus LCL / components | modified LGPL (verify); Lazarus IDE itself is GPL | large real units, generics, helpers |
| Small open FP CLI projects | per-project (verify each) | end-to-end program+unit shapes |
| Synthetic generated corpus | authored here | performance / fuzz, thousands of units |
| Reduced, anonymized issue cases | authored here | regression |

Each external corpus entry must carry the five-field manifest above; a corpus with an
unverifiable or incompatible license is not used.

## 8. Determinism & performance

- Fuzz/lexer-robustness tests use a **fixed seed**; assert no exceptions, no zero-length loops,
  monotonic offsets (CLAUDE.md §8.7).
- Record benchmark numbers with hardware + corpus in `docs/STATUS.md`; treat the §18.2 budgets as
  targets to measure, not assertions to assume.
