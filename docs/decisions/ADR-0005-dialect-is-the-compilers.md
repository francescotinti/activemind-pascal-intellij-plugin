# ADR-0005 — A file is read in the dialect of its project's compiler

- **Status:** Accepted
- **Date:** 2026-12-07 (the owner's instruction, given while the first Blaise lexer rules were being added
  for every file)
- **Context of decision:** the dialect phase of ADR-0004 (phase C), after Blaise became a toolchain.
- **Supersedes / relates to:** extends ADR-0002 (the lexer and the parser already depend on the file's
  configuration); answers the consequence ADR-0004 left open ("the dialect phase will need its own ADR");
  `CLAUDE.md` §0.1 (the compiler is the authority on what compiles).

## Context

Blaise accepts forms Free Pascal does not: a multi-line string opened by three quotes at the end of a line,
digit separators (`1_000`), `[Unretained]` before a field, `static function`, `reference to` routine types,
anonymous routines and lambdas in expressions, a generic method defined outside its class, a `var`
declared among statements. Measured on Blaise 0.16.2's own RTL and standard library (162 files), these —
and nothing else specific to Blaise — are what the grammar of 1.44.1 could not read.

None of them is valid Free Pascal 3.2, so one grammar could read both languages: nothing fpc compiles
would be read differently. That was the first implementation, and it was wrong. An editor that accepts
`X := 1_000;` or `F := A -> A + 1;` in a Free Pascal project agrees with code the project's compiler
refuses. The plugin's contract is that the compiler is the authority and the editor's model follows it
(§0.1); "the compiler would have said so anyway" turns the editor into a superset of every compiler it
knows, and every later dialect would widen it further. The owner stopped it on sight.

## Decision

1. **The dialect is a property of the file, and it is the dialect of the compiler the project builds
   with**: `PascalCompilerDriver.dialect`, asked through `PascalDefinesSettings.dialect()`. It is never
   guessed from the text, from the extension or from a directive.
2. **Free Pascal is the default wherever no dialect is given** — a lexer made without one, a builder
   nobody told. A Free Pascal project is read exactly as it was before Blaise existed here: the Free
   Pascal corpus numbers are *identical* before and after every Blaise rule, not "no worse".
3. **Every Blaise-only form is behind a guard**, in the lexer (`PascalLexer.setBlaise`: off, each rule
   yields the tokens it always did) and in the grammar (`<<blaiseDialect>>` in front of the rule: off, the
   rule cannot match, pin or recover). `PascalFileElementType` gives the dialect to both, beside the
   conditional configuration of ADR-0002.
4. **A change of compiler is a change of configuration**: it goes through
   `PascalDefinesSettings.configurationChanged()`, which reparses and reindexes, so no tree or stub read
   in one dialect outlives it (0-bis 14).
5. **Each form has two tests**: read under Blaise, with names and resolution asserted; and the same text
   under Free Pascal, where it is a syntax error.
6. **What Free Pascal itself accepts is not dialect.** The `asm … end` routine body found by the same
   measurement is fpc's syntax, missing for fpc too: a plain fix, for every file.
7. **The guard works in both directions** (added 2026-12-07, after the owner was shown that the dialect so
   far only *added*). What Blaise 0.16.2 refuses is refused in a Blaise project: `<<freePascalDialect>>`
   stands in front of each such form where it is used (program parameters, `uses … in`, `absolute`,
   `string[N]`, helpers, variant records, the interface GUID, `object` types, `class var`, a bare
   `inherited;`, `+=` and its kin), and the lexer reads as identifiers the words Blaise does not reserve
   (`with`, `goto`, `label`, `generic`, `specialize`, `resourcestring`, `exports`, `library`, `constref`,
   `dispinterface`, `package`, `file`) and has no `&name` escape. Each was measured with `blaise --check`;
   `PascalBlaiseOmissionsTest` runs one table both ways. Blaise's own sources are the control: every file
   clean after the change — 165 of 165, 202 377 lines, **with the corpus size limit lifted**
   (`PASCAL_CORPUS_MAX_LINES=100000`): the default run skips the three largest files of the compiler, 80 000
   lines between them, and "162 of 162" alone would not have shown that nothing Blaise uses was taken away. A global `operator` and a call
   without its parentheses followed (`<<operatorKeywordAllowed>>`, `<<callParensCheck>>`), and the names
   and primitive types the compiler provides are asked of the driver (`builtins`, `primitives`). **Still
   read in a Blaise project, declared:** everything Blaise refuses for its meaning rather than its shape.

8. **A form the other compiler has is marked, not lost** (added 2026-12-10, 1.51.0). Where Blaise refuses
   something Free Pascal accepts and the construct is otherwise the same declaration or statement — `class
   function`, `stdcall`, an untyped parameter, `Exit()` — the rule is not made to fail: a zero-width check that
   always succeeds leaves the error **with its reason** where the word stands, and the node is built as usual
   (`<<refusedByBlaise "…">>` and its siblings in `PascalParserUtil`). A failing guard is kept for what has no
   node to keep (`with`, a helper, a variant part). Each check is measured twice: on the form the compiler
   refuses, and on the corpus of sources the compiler accepts, where it must mark nothing — that second
   measure is what caught `class operator`.
9. **The editor asks too** (1.51.0): completion keywords (`PascalCompilerDriver.completionKeywords`), what a
   rename accepts as a name (`PascalIdentifiers` with the file's dialect), postfix keys, file and live
   templates, and the documentation cards of compiler-provided names are the project's compiler's.
10. **The directives are the compiler's too** (owner, 2026-12-10). Blaise 0.16.2 reads `IFDEF`, `IFNDEF`,
   `ELSE`, `ENDIF`, `DEFINE`, `UNDEF` and passes over every other directive without an error. In a Blaise
   file the evaluator does the same — not "the condition is true", but "the directive is not there", with
   what follows from it for the `{$ELSE}` and `{$ENDIF}` around — and each passed-over directive that reads
   like a conditional, a definition or an include carries a warning (`BlaiseDirectives`). The alternative,
   reading them as Free Pascal does, showed grey what Blaise compiles. An unclosed `{$IFDEF}` is the one
   place the compiler is not followed (it skips to the end of the file).

## Consequences

- One grammar file and one generated parser serve both dialects; the guard is a zero-width external rule,
  cheap, and absent from the tree.
- Forms that Free Pascal's trunk (3.3.1) or Delphi also have — attributes, anonymous functions,
  `reference to` — are still rejected in a Free Pascal project: the supported baseline is 3.2.2
  (0-bis 7), which has none of them. When the baseline moves, the guard of that form is what changes.
- The dialect is the project's, so a Blaise project's library (Blaise's own sources) and its dependencies
  are read as Blaise, and a project cannot mix the two. A PasBuild reactor with modules for different
  compilers is one IDE module with one compiler (ADR-0004) and is read in that one's dialect.
- Scans that read text without a file (`PascalConditionalBranches`, `PascalIncludes`, the identifier
  check) keep the Free Pascal lexer. The one observable difference: a directive written *inside* a
  Blaise multi-line string is seen as a directive by those scans. Not met in Blaise's own sources.
- A dialect rule must leave the *shape* of the Free Pascal rule alone, not only its guard closed: an
  alternative added inside `varSection`'s loop behind `&attributeStart` moved 36 error elements in fpcsrc
  although it could never match there (1.51.0). A Blaise-only variant of a rule is a rule of its own, tried
  first (`blaiseVarSection`).
- The corpus test takes the compiler as an input (`PASCAL_CORPUS_COMPILER=blaise`), because a corpus is
  only meaningful in the dialect it is written in.

## Alternatives considered

- **One grammar for every file.** Built first, rejected by the owner: see Context.
- **A second language (`Language("Blaise")`) with its own file type and parser.** Rejected: the files are
  `.pas` either way, so the type could not be decided by extension, and every extension point of the
  plugin would have to be registered twice.
- **A dialect per file from a directive or a marker in the text.** Rejected: Blaise has none, and a guess
  from the text is exactly the kind of answer the plugin does not give.
