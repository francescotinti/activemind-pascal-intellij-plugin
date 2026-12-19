# Grammar coverage matrix

Living matrix tracking each Object Pascal construct through the pipeline. A construct is
**supported** only when it satisfies every gate in "Definition of supported" below — not when it
merely tokenizes. Update this table as coverage grows (§21, in the appendix below).

Legend: ✅ done · 🚧 in progress · ⬜ planned · — n/a

## Definition of "supported" (all required)

1. tokenizes; 2. parses valid code; 3. recovers on incomplete code; 4. yields useful PSI;
5. has a positive **and** a negative test; 6. does not break the formatter; 7. is marked correctly here.

## Tranche sequence (implementation order — §21.1, in the appendix below)

Foundational lexer/parser decisions for all tranches are fixed in `docs/GRAMMAR-DESIGN.md`
(case-insensitivity, directives-vs-comments, includes, recovery skeleton, shared token model).

### Tranche A — core skeleton (Milestones 1–2)

| Construct | Lexer | Parser | PSI | Resolve | Completion | Tests | Status |
|---|---|---|---|---|---|---|---|
| file type + language registration | — | — | — | — | — | ✅ | **done** (Task 3: `.pas .pp .p .lpr .dpr .dpk .inc`) |
| program header | ✅ | ✅ | ✅ | — | — | ✅ | done |
| unit header + interface/implementation | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — units indexed by declared name; §12.2 visibility enforced |
| library / package header | ✅ | ✅ | ✅ | — | — | ⬜ | partial |
| `uses` clause (+ `in 'path'`) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — Ctrl+Click to the unit, and unit-name completion inside the clause |
| const / type / var sections | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — every name of a declaration list resolves |
| global routine decl + heading | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — incl. overload sets (poly-variant) |
| parameters (const/var/out/constref) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done |
| begin/end compound statement | ✅ | ✅ | ✅ | — | — | ✅ | done |
| simple calls & references | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — builtins known, so unresolved names are reportable |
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
| goto / label (numeric and identifier) | ✅ | ✅ | ✅ | ⬜ | — | ✅ | parses; label references are not resolved (no navigation from `goto` to its label) |
| `inherited` (bare, `inherited Foo(args)`, `inherited Foo` in an expression) | ✅ | ✅ | ✅ | ✅ | — | ✅ | done (1.22.0) — resolves to the nearest ancestor declaring the name, narrowed by arity; the bare form navigates to the overridden method |

### Tranche D — advanced

| Construct | Lexer | Parser | PSI | Resolve | Completion | Tests | Status |
|---|---|---|---|---|---|---|---|
| generics — FPC `generic`/`specialize` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — params, constraints (`class`/`record`, NOT `constructor`), nested, generic routines, specialized ancestors; substitution applied per specialization |
| generics — Delphi `<T>` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done behind a balanced lookahead + follow-token discriminator; **one documented residual ambiguity**: `Foo(A < B, C > (D))` reads as a generic call (no parse error, wrong interpretation only) |
| class/record/type helpers | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — `helper` is contextual; **one** active helper per type; all three spellings (`class`/`record`/`type helper for`), verified against fpc 3.2.3 |
| class methods (`class function`, `class var`) | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | parses and produces declarations; not yet distinguished from instance members when resolving |
| operator overloading | ✅ | ✅ | ✅ | ⬜ | ⬜ | ✅ | parses (`operator +`, `operator :=`), with or without a named result (`operator + (…) R: TV;`); operator *calls* do not resolve to the overload |
| advanced compiler directives | ⬜ | — | ⬜ | — | — | ⬜ | planned |
| conditional compilation eval | ✅ | — | ✅ | — | — | ✅ | `{$IFDEF}`/`{$IFNDEF}`/`{$IF expr}`/`{$ELSEIF}`/`{$ELSE}`/`{$ENDIF}`/`{$DEFINE}`/`{$UNDEF}`/`{$MODE}` evaluated in three-valued logic on the lexer; `{$IFOPT}`, `declared(…)`, `sizeof(…)` are unknown and keep both branches; inactive branches greyed, never removed (1.26.0) |

### Tranche E — rare / dialect edges

| Construct | Lexer | Parser | PSI | Resolve | Completion | Tests | Status |
|---|---|---|---|---|---|---|---|
| `asm … end` | ✅ | ✅ | ✅ | — | — | ✅ | parses as an OPAQUE block: the body is consumed token by token, which is enough to know where it ends. The plugin does not interpret assembly. Also a routine's whole body (`procedure P; assembler; asm … end;`) |
| `file of T` | ✅ | ✅ | ✅ | ✅ | — | ✅ | done — the element type resolves |
| **Blaise dialect** (Blaise projects only, ADR-0005) | | | | | | | every row below has a "rejected under Free Pascal" test |
| `'''` multi-line strings, digit separators | ✅ | ✅ | ✅ | — | — | ✅ | done |
| `static` routines, member attributes, `reference to`, generic methods | ✅ | ✅ | ✅ | ✅ | — | ✅ | done |
| lambdas `A -> expr`, anonymous routines | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | parameters and locals resolve; a local section before the block; parameters of a generic type, an open array, with a default; a capture list `[Weak Self]`. An untyped parameter takes its type from the closure type it is assigned to (1.51.0) — not when the lambda is an argument |
| `static property`, `static var`/`const`, a field called `property`, `var` before fields | ✅ | ✅ | ✅ | ✅ | — | ✅ | done (1.51.0); `var` among members is read for Free Pascal too |
| attributes before a type and a global variable | ✅ | ✅ | ✅ | — | — | ✅ | done (1.51.0); a truncated attribute costs only itself |
| `TList<>.Create()` — inferred type arguments | ✅ | ✅ | ✅ | ✅ | — | ✅ | the same node as a specialization; the member after it resolves (1.51.0) |
| `sar`, `&7_55`, `{$EMBED 'f'}` / `{$EMBEDSTR 'f'}` as a constant's value | ✅ | ✅ | ✅ | — | — | ✅ | done (1.51.0); the directive is a literal token in Blaise only |
| `var N: T := v;` among statements | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | a `varDecl`, visible in its statement list only |
| what Blaise lacks (`with`, `goto`, helpers, variant records, `+=`, …) | ✅ | ✅ | — | — | — | ✅ | refused under Blaise, `PascalBlaiseOmissionsTest`; so are a global `operator` and a call without `()` |
| what Blaise refuses and Free Pascal has, marked with its reason (1.51.0) | ✅ | ✅ | ✅ | — | — | ✅ | `class function`/`procedure`/`constructor`/`property` (not `class operator`), `stdcall`/`safecall`/`register`/`pascal`/`export`/`dynamic`/`message`, untyped parameters, `packed array`/`set`/`class`, `class abstract`/`sealed`, property `index`/`stored`/`default N`/`implements`, unary `+`, `Exit()`/`Break()`/`Continue()`, `var A, B: T` among statements, a declaration named `Exit`/`Break`/`Continue`/`virtual`/`override`/`external`. The declaration is still read (`PascalBlaiseRefusalsTest`). Not covered: a *routine* with a reserved name |
| directives as Blaise reads them (1.51.0) | — | — | — | — | — | ✅ | six are read; `{$IF}`, `{$IFOPT}`, `{$ELSEIF}`, `{$IFEND}`, `{$I file}`, `(*$…*)` are passed over by the compiler: warned, and the dead branches are the ones Blaise skips (`BlaiseDirectivesTest`) |
| compiler-provided names (`Int32`, `IntToStr`, …) | — | — | — | ✅ | ✅ | ✅ | `BlaiseBuiltins`, measured against 0.16.2 |
| exports clause | ✅ | ✅ | ✅ | ⬜ | — | ✅ | done (`exports Foo, Foo name 'Bar';`); `package` files still planned |
| dotted unit names | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — indexed under the full name |
| escaped identifiers (`&begin`) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done — distinguished from the `&777` octal literal |
| `TFoo = type Bar;` (distinct type) | ✅ | ✅ | ✅ | ✅ | — | ✅ | done (1.30.0) — `distinctType` node; `sysutilh.inc` opens with `TFileName = type string;` |
| `TFooClass = class of TFoo;` (class reference) | ✅ | ✅ | ✅ | — | — | ✅ | done (1.30.0) — `classOfType` node, parsed before `classType` so the kind keyword's pin does not claim it; no metaclass semantics yet (`C.Create` on a class reference does not resolve) |
| interface GUID `['{…}']` / `[SGUIDConst]` | ✅ | ✅ | ✅ | — | — | ✅ | done (1.30.0) — `interfaceGuid` node after the heritage; a constant name is a `qualifiedName` |
| variant records `case [Tag:] T of 0: (…); …` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done (1.30.0) — `variantPart`/`variantBranch`, nestable, `()` allowed, trailing `;` optional; the tag is a field; branch fields are members (`PascalMembers` sees through the wrappers) |
| `type`/`const` sections inside a class body | ✅ | ✅ | ✅ | ◐ | — | ✅ | done (1.30.0) — `typeSection`/`constSection` as `memberDecl`; `constSection` looks ahead for `=`/`:` so a visibility word after it stays a visibility word. A nested constant resolves as a member (`TFPList.DefaultCapacity`); a nested type used as a qualified type name (`TFPList.TDirection`) does not yet |
| `array of const` (open array of variants, parameters) | ✅ | ✅ | ✅ | — | — | ✅ | done (1.31.0) — `arrayType … OF (typeRef | CONST)` |
| `class property` | ✅ | ✅ | ✅ | ◐ | ◐ | ✅ | done (1.31.0) — `propertyDecl` takes a leading CLASS; resolution/completion as an ordinary property |
| dead conditional branches | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | **1.31.0, ADR-0002** — a branch the configuration proves dead is one `INACTIVE_CODE` leaf for the parser (comment group); the live branch parses alone, so a conditional inside a construct parses. Undecidable branches: both sides parsed, as before |
| `string[N]`, `AnsiString(CP)` (short string with length, codepage string) | ✅ | ✅ | ✅ | — | — | ✅ | done (1.32.0) — suffixes of `simpleType` |
| global `property` at unit level | ✅ | ✅ | ✅ | ◐ | ◐ | ✅ | done (1.32.0) — `propertyDecl` is a `declaration` (`property cmdline: PChar read get_cmdline;` in `system.pp`) |
| bracketed routine directives `[public, alias: '…'];` | ✅ | ✅ | ✅ | — | — | ✅ | done (1.32.0) — a `routineDirective` alternative |
| juxtaposed string literals `'a'#13#10'b'` | ✅ | ✅ | ✅ | — | — | ✅ | done (1.36.0) — one `literal` of several tokens |
| `absolute` clause; variable directives `cvar; public name '…';` | ✅ | ✅ | ✅ | — | — | ✅ | done (1.36.0) — `absoluteClause`/`variableDirective` nodes (public, so the variable keeps its name) |
| compound assignments `+=` `-=` `*=` `/=` | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done (1.36.0) — new tokens; `PascalTokenSets.ASSIGNMENT_OPERATORS` is what formatter, data flow and expected type read |
| calling convention after a procedural type or variable `TProc = procedure; cdecl;`, `Hook: procedure; cdecl;` | ✅ | ✅ | ✅ | — | — | ✅ | done (1.36.0) — `callingConvention` node: a known convention word followed by `;`, so no type name is ever taken for one |
| assigned enumeration values with `:=` (`mBase := 200`) | ✅ | ✅ | ✅ | ✅ | ✅ | ✅ | done (1.36.0) — alongside `=` |
| hint directives on declarations (`deprecated 'msg'`, `platform`, `experimental`, `unimplemented`, `library`) | ✅ | ✅ | ✅ | — | — | ✅ | done (1.29.0) — on `const`, `type`, `var` and fields, stackable; a public `hintDirective` node, so the directive's word is never mistaken for the declared name. On routine headings they were already read as a `routineDirective`. Same release: `recordType` tolerates a stray `;` between members like `classBody`, so a broken field costs the field, not the record. Not yet interpreted: no "deprecated symbol" inspection |

## Dialect scope reminder (CLAUDE.md §3.1)

Priority: FPC `{$mode objfpc}` → `{$mode delphi}` → common Object Pascal → widespread FPC
extensions → Delphi source compatibility that needs no proprietary SDK/designer. Ambiguous
semantics get a differential test against FPC before being marked supported (see `docs/TESTING.md`).

**Pascal Server Pages (1.48.0).** A `.psp` page is read with the same grammar — no rule was added for it —
and then narrowed to what the server's page interpreter compiles by `PspScriptSubsetAnnotator`. The matrix above is therefore
not the matrix of a page: the measured list of what a page may contain is `PspScriptSubsetTest`.

---

# Appendice — il piano di copertura originale

Da `CLAUDE.md` §21: le tranche A–E e il criterio per dire che un costrutto è "supportato".

> Numerazione storica: le sezioni conservano il numero che avevano in `CLAUDE.md`, perché
> circa 150 commenti nel codice le citano per numero. La mappa completa è in `CLAUDE.md`.

# 21. Grammar coverage plan

Tenere `docs/GRAMMAR-COVERAGE.md` come matrice:

| Costrutto | Lexer | Parser | PSI | Resolve | Completion | Tests | Stato |
|---|---|---|---|---|---|---|---|
| program | sì | sì | sì | n/a | n/a | sì | done |
| unit | sì | sì | sì | sì | sì | sì | in progress |
| class helper | sì | sì | sì | no | no | parziale | planned |

## 21.1 Sequenza raccomandata

### Tranche A

- program/unit;
- uses;
- const/type/var;
- routines;
- begin/end;
- chiamate e riferimenti semplici.

### Tranche B

- class/record/interface;
- fields/methods/properties;
- inheritance;
- visibility.

### Tranche C

- control flow;
- exceptions;
- with;
- nested routines.

### Tranche D

- generics;
- helpers;
- operator overload;
- advanced directives.

### Tranche E

- asm;
- packages;
- exports;
- rare dialect extensions.

## 21.2 Criterio di “supportato”

Un costrutto è supportato soltanto se:

- tokenizza;
- parsa codice valido;
- recupera codice incompleto;
- produce PSI utile;
- ha test positivo e negativo;
- non rompe formatter;
- è indicato correttamente nella matrice.
