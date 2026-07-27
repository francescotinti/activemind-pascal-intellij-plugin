# Grammar coverage matrix

Living matrix tracking each Object Pascal construct through the pipeline. A construct is
**supported** only when it satisfies every gate in "Definition of supported" below — not when it
merely tokenizes. Update this table as coverage grows (CLAUDE.md §21).

Legend: ✅ done · 🚧 in progress · ⬜ planned · — n/a

## Definition of "supported" (all required)

1. tokenizes; 2. parses valid code; 3. recovers on incomplete code; 4. yields useful PSI;
5. has a positive **and** a negative test; 6. does not break the formatter; 7. is marked correctly here.

## Tranche sequence (implementation order — CLAUDE.md §21.1)

Foundational lexer/parser decisions for all tranches are fixed in `docs/GRAMMAR-DESIGN.md`
(case-insensitivity, directives-vs-comments, includes, recovery skeleton, shared token model).

### Tranche A — core skeleton (Milestones 1–2)

| Construct | Lexer | Parser | PSI | Resolve | Completion | Tests | Status |
|---|---|---|---|---|---|---|---|
| file type + language registration | — | — | — | — | — | ✅ | **done** (Task 3: `.pas .pp .p .lpr .dpr .dpk .inc`) |
| program header | ✅ | ✅ | ✅ | — | — | ✅ | done |
| unit header + interface/implementation | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | done |
| library / package header | ✅ | ✅ | ✅ | — | — | ⬜ | partial |
| `uses` clause (+ `in 'path'`) | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | done |
| const / type / var sections | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | done |
| global routine decl + heading | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | done |
| parameters (const/var/out/constref) | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | done |
| begin/end compound statement | ✅ | ✅ | ✅ | — | — | ✅ | done |
| simple calls & references | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | done |
| comments `{ }` `(* *)` `//` | ✅ | — | ✅ | — | — | ✅ | done |
| compiler directives `{$…}` (as tokens) | ✅ | — | ✅ | — | — | ✅ | done |
| `{$I include}` navigation | ✅ | — | ✅ | ✅ | — | ✅ | done — Ctrl+Click reaches the fragment; composing its declarations is a later phase |
| string / number literals | ✅ | — | ✅ | — | — | ✅ | done |

### Tranche B — types & members

| Construct | Lexer | Parser | PSI | Resolve | Completion | Tests | Status |
|---|---|---|---|---|---|---|---|
| class / object / record | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done |
| fields / methods / properties | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done |
| visibility (strict private…published) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done (enforced in completion) |
| inheritance (base class) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done (incl. cross-unit) |
| interface implementation | ✅ | ✅ | ✅ | ✅ | — | ✅ | partial (heritage split + gutter marker; interface→implementors needs an index) |
| enum / set / array / pointer types | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done |
| aliases & distinct types | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done (resolution follows aliases) |

### Tranche C — control flow

| Construct | Lexer | Parser | PSI | Resolve | Completion | Tests | Status |
|---|---|---|---|---|---|---|---|
| if / case / for / while / repeat | ✅ | ✅ | ✅ | — | — | ✅ | done |
| with | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done (members injected into scope) |
| try/except/finally, raise | ✅ | ✅ | ✅ | — | — | ✅ | done |
| nested routines | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done |
| goto / label (numeric and identifier) | ✅ | ✅ | ✅ | ⬜ | — | ✅ | done |

### Tranche D — advanced

| Construct | Lexer | Parser | PSI | Resolve | Completion | Tests | Status |
|---|---|---|---|---|---|---|---|
| generics — FPC `generic`/`specialize` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — params, constraints (`class`/`record`, NOT `constructor`), nested, generic routines, specialized ancestors; substitution applied per specialization |
| generics — Delphi `<T>` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done behind a balanced lookahead + follow-token discriminator; **one documented residual ambiguity**: `Foo(A < B, C > (D))` reads as a generic call (no parse error, wrong interpretation only) |
| class/record/type helpers | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — `helper` is contextual; **one** active helper per type; all three spellings (`class`/`record`/`type helper for`), verified against fpc 3.2.3 |
| operator overloading | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | parses (`operator +`, `operator :=`); resolution of operator calls not done |
| advanced compiler directives | ⬜ | — | ⬜ | — | — | ⬜ | planned |
| conditional compilation eval | ✅ | — | ✅ | — | — | ✅ | `{$IFDEF}`/`{$IFNDEF}`/`{$ELSE}`/`{$ENDIF}`/`{$DEFINE}`/`{$UNDEF}` evaluated; inactive branches greyed, never removed. `{$IF expr}` is phase 3 |

### Tranche E — rare / dialect edges

| Construct | Lexer | Parser | PSI | Resolve | Completion | Tests | Status |
|---|---|---|---|---|---|---|---|
| `asm … end` | ✅ | ✅ | ✅ | — | — | ✅ | parses as an OPAQUE block: the body is consumed token by token, which is enough to know where it ends. The plugin does not interpret assembly |
| exports clause | ✅ | ✅ | ✅ | ⬜ | — | ✅ | done (`exports Foo, Foo name 'Bar';`); `package` files still planned |
| dotted unit names | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — indexed under the full name |
| escaped identifiers (`&begin`) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — distinguished from the `&777` octal literal |

## Dialect scope reminder (CLAUDE.md §3.1)

Priority: FPC `{$mode objfpc}` → `{$mode delphi}` → common Object Pascal → widespread FPC
extensions → Delphi source compatibility that needs no proprietary SDK/designer. Ambiguous
semantics get a differential test against FPC before being marked supported (see `docs/TESTING.md`).
