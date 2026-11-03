# Resolution

How a name in Pascal source becomes a declaration. This is the part of the plugin most likely to be
wrong in a way users notice, so it is written down in the order the code actually tries things.

`CLAUDE.md` §12 is the specification; `docs/ARCHITECTURE.md` covers the surrounding structure.

## The pipeline

For a bare name at some position, in order — the first hit wins:

| Step | Where | Notes |
|---|---|---|
| 1. Names introduced by the innermost node, walking outwards | `resolve/PascalScopes.kt` — `visibleDeclarations` | parameters, locals, nested routines, and the members a `with` injects |
| 2. Members of the enclosing type — lexically, or as the implicit `Self` of a qualified method body | `types/PascalMembers.kt` via the scope walk (`CLASS_TYPE`/`RECORD_TYPE` are see-through); `resolve/PascalMethodOwners.kt` for `procedure TFoo.Bar;` | helpers first, then declared, then inherited |
| 3. Declarations of the current file | same walk, sections are see-through | const/type/var/interface/implementation wrappers are transparent |
| 4. Interface-visible declarations of the units in `uses` — **and of the fragments they include** | `resolve/PascalImportedSymbols.kt` → stub indices, scoped to the units plus `PascalIncludes.transitiveIncludesCached` | keyed lookup, not a scan; the fragments are where most of the RTL's interface lives (1.28.1) |
| 4-bis. The implicit units — `System` always, `ObjPas` in `objfpc`/`delphi` mode | `resolve/PascalImplicitUnits.kt`, appended to the used units by `PascalImportedSymbols` | after the explicit units, as the compiler inserts them; a class without an ancestor clause inherits `TObject`'s members (`PascalMembers`, both paths; the stub records the type's `kind`) (1.32.0) |
| 5. Compiler builtins | `resolve/PascalBuiltins.kt` | `WriteLn`, `Integer`, `Result`, … |

**Dead branches do not exist (1.28.0).** Before any of the steps above, a declaration inside a conditional
branch the project's configuration proves dead is invisible: the stub factories refuse it a stub
(`shouldCreateStub`), so steps 4 and every index-backed feature never see it, and the PSI enumerations of
steps 1–3 (`PascalScopes.declarationsDirectlyIn`, `PascalMembers.declaredMembersOf`,
`PascalImportedSymbols.publicDeclarationsOf`) skip it through the same predicate, `PascalInactiveRanges.
isInactive`. "Proves dead" is three-valued (`directives/`): a symbol the configuration does not mention is
undefined in a project unit and unknown — both branches stay — in a library file or an include fragment.
From 1.31.0 (ADR-0002) the parser itself skips the proven-dead range: there is no PSI inside it to skip, and
the predicate above is what keeps the stub builder and the annotator in agreement with the tree.

**A forward declaration never wins (1.31.0).** `TStream = class;` and `TStream = class(TObject) … end;` share a
name; every lookup by name — the scope walk, `PascalImportedSymbols.resolve`, the overload candidates — goes
through `PascalForwardDeclarations.preferComplete`, which drops the body-less declarations unless nothing else
is left. From a stub, `declaresBody` is false for a forward (it has a classType but no `end`).

**The walk stops at the file.** Climbing past it reaches the `PsiDirectory`, whose children are the
sibling *files*, and asking each for its element type loads its AST — so one unresolved name used to
parse every Pascal file in the directory, on every highlighting pass. Anything beyond the file arrives
through `uses`, via indices. There is a regression test whose canary is an unrelated unit staying
stub-backed.

**The implicit `Self` (1.21.0).** A method body in the implementation section has the unit above it, not
the class, so the lexical walk alone never met its members: `FCount := 1` inside `procedure TFoo.Bar;`
resolved to nothing until 1.21.0, which is why a field used only by its own methods had no usages and Safe
Delete removed it silently. `PascalMethodOwners` resolves the heading's qualifier — the reference the
routine declaration already carries — to the owner type and, when the walk reaches a qualified routine,
injects `PascalMembers.membersOf(owner)` right after its parameters and locals. The filter is the Pascal
one, not the "from outside" one: everything the owner declares, and from an ancestor everything but
`strict private`, with `private` only when the ancestor is in the same unit. Nested routines of a method
see the same members. The injection is skipped while resolving from the heading itself, because the
owner's name is resolved through this very walk.

**`inherited` (1.22.0).** `inheritedStatement` and `inheritedExpr` carry a reference
(`psi/impl/PascalInheritedMixin.kt`) on the last identifier of their qualified name, resolved by
`resolve/PascalInheritedResolution.kt`: the enclosing method's owner, its base class, then
`PascalMembers.membersOf` on that base — which already lists the chain nearest-first — filtered by name,
**one candidate per arity** (the nearest override hides the farther one, as the compiler sees it), then
narrowed by the call's argument count when the ancestor overloads. A bare `inherited;` has no word for the
usage index, so its reference covers the keyword: Ctrl+Click reaches the overridden method, usage search
does not need to find it, and a rename leaves it alone. The reference is on these two nodes and not on
`qualifiedName`, which also spells every declared name. A `PsiReferenceContributor` was not an option:
`PsiElementBase.getReferences()` consults only `getReference()`; providers are asked by `PsiCommentImpl`
alone (verified on the 2026.2 bytecode).

For `receiver.member`, the entry point is `resolve/PascalMemberReference.kt` instead: the receiver's type
is inferred, then the member is looked up on that type. A chain `a.b.c` is one flat `postfixExpr`, so the
receiver of `.c` is the *member* `b`, typed through its own receiver rather than through the lexical
scope.

## Every name a declaration introduces

`A, B: Integer` is **one** PSI element declaring **two** names, and `getName()` can only return one.
Comparing against that single name meant exactly one of the two resolved — and *which* one depended on
how `getName()` picked, so the answer differed between the AST and the stub.

`resolve/PascalDeclaredNames.kt` answers "every name this declaration introduces", reading the stub where
there is one. Resolution and completion both use it. This was found by the unresolved-reference
inspection reporting `B` in `function Add(A, B: Integer)` — a perfectly correct program.

## Visibility

Two independent rules, enforced in different places.

**Unit visibility (§12.2).** Only a unit's `interface` section is public; its `implementation` is private
to it and must never leak to an importer. Enforced twice over: each declaration stub records
`interfaceVisible`, and every imported-symbol query filters on it. Implementation-section declarations
*are* still indexed — Go to Symbol is the author asking about their own project, where a unit-private
declaration is a legitimate destination — so it is importers, not the index, that filter.

**Member visibility.** `private`/`protected`/`public`/… markers are **contextual keywords**: plain
identifiers to the lexer, recognised by position. A member's visibility is the last marker preceding it
in the body. Because that requires the body, it is stored in the member's stub — otherwise the choice
would be between parsing the declaring unit on every member lookup and silently offering private members
to importers. `types/PascalVisibility.kt` reads the stub first and falls back to the body scan.

Resolution deliberately ignores visibility while *navigating*: Ctrl+Click reaches a private member, so
the user can read the code in front of them. Visibility filters **completion**, where offering an
inaccessible member would suggest code that cannot compile.

## Inheritance and heritage

`TFoo = class(TBar, IBaz)` gives one syntax to two different things. `types/PascalHeritage.kt`
classifies without guessing: for an `interface` every ancestor is a parent interface; for a class the
first ancestor is the base class only if it actually resolves to a class-like type. Anything unresolvable
lands in `unclassified` and contributes nothing — **never** in `baseClass`.

A class inherits from its base class only. The interfaces it lists are contracts: injecting their members
would offer methods the class may never have implemented.

Member enumeration answers from stubs when the type declares a body and inherits nothing — its member
stubs are direct children of its own stub, because `classType` is not stubbed. When there *are* ancestors
it falls back to the PSI, because walking an ancestor needs it resolved and §11.5 forbids resolution
while building stubs.

## Helpers

A helper grafts members onto a type declared elsewhere. Three facts, all verified with fpc 3.2.3:

- **Only one helper is in effect per type** — with two helpers for the same class, only the last is
  usable, and a call into the earlier one does not compile. Merging them would offer members the compiler
  rejects.
- Helpers on an ancestor and on a descendant apply **independently**.
- A derived helper must extend a subclass of its base helper's type, which is why the per-level ancestor
  walk already contributes the base helper's members and no helper-heritage traversal is needed.

Discovery is a keyed lookup on `PascalHelperIndex`, keyed by the type a helper **extends** — the only
question ever asked of helpers. Scope is the current file plus the used units: a helper only applies where
its declaration is visible. Local beats imported; among equals, the last declared wins.

Member order is therefore: **helper → declared → inherited**, at every level of the hierarchy. That is
what makes a helper hide a same-named member of the type it extends while a member of a derived class
still beats a helper on its ancestor.

## Overloads

Only **routines** overload. A variable, constant or type sharing a name is *shadowed* — the innermost
wins and the outer ones are invisible. Treating shadowing as ambiguity turns correct code into a false
multi-target, which an earlier version did.

`resolve/PascalOverloads.kt` is one collector shared by reference resolution and Parameter Info, so the
two cannot disagree about what a call might target. Arity counts declared **identifiers** (`A, B: Integer`
is arity 2) and treats defaulted parameters as a range. When the set does not narrow to one,
`multiResolve` returns all of it and `resolve()` returns null — §12.6 forbids picking arbitrarily.
Parameter Info deliberately does *not* filter by arity: while typing, the argument list is incomplete and
the full set is what the user needs.

## Units

`PascalUnitResolver` resolves a `uses` entry through `PascalUnitIndex`, keyed on the name written in
`unit X;`. That is authoritative in a way a file name is not: `unit Models.Person;` declares the unit
"Models.Person", the **whole** dotted string, and no amount of inspecting `models.person.pas` reveals
where the namespace ends. A file-name fallback remains for files that declare no unit and for dumb mode,
where content-based indices are unavailable by design.

## Generics

Two spellings, one PSI shape (`qualifiedName` + `typeArguments`), so resolution and substitution work for
both dialects with no extra code. `types/PascalSubstitution.kt` binds parameters to arguments because a
generic's members are **one** set of declarations shared by every specialization — only the substitution
separates `TBox<TPerson>.Item` from `TBox<TCar>.Item`. It is applied at the single point where a member's
type is computed (`typeOfMemberIn`), not threaded through the member API. An arity mismatch binds what it
can rather than failing.

Delphi's bracket syntax carries one **documented residual ambiguity**: `Foo(A < B, C > (D))` — which fpc
compiles as two comparisons — is structurally identical to the generic call `Max<Integer>(3, 7)`.
Separating them needs to know whether `Foo` is generic, which a parser must not ask. There is no parse
error, so nothing is flagged as invalid; only that expression's structure is wrong. A test pins it so a
future tightening announces itself.

## Dumb mode

Content-based indices are unavailable while the IDE is indexing. Unit resolution and imported-symbol
resolution both fall back to their pre-index behaviour rather than returning nothing: degrading to slower
is right, degrading to broken navigation during every re-index is not.

Note that `FileTypeIndex` is *not* in this category — it answers in dumb mode, because file-type data
comes from the VFS rather than from parsed content. That was measured, after a plan asserted otherwise.

## Debugger fragments (1.43.0)

The text of Evaluate, a watch or a breakpoint condition is a `PascalFile` of its own, parsed with the `expr` rule as
its root and marked with two copyable user data: `DEBUGGER_FRAGMENT` and `FRAGMENT_CONTEXT`, a smart pointer to the
leaf of the real file at the frame's line (`PascalExpressionFragments`). Nothing here reads `getContext()`: the walk
climbs parents and stops at the file, so the fragment **hops to its host explicitly**, once, in `PascalScopes.
visibleDeclarations` — from there on the context is the access site for every visibility check — and wherever a
question is asked of the origin's file (`PascalImportedSymbols`, `PascalHelpers`, `PascalMembers.accessibleMembersOf`,
`PascalMethodOwners.enclosingMethodOf`) through `hostElement()`/`hostFile()` (`resolve/PascalFragmentHosts.kt`), which are the
identity for an ordinary file. A fragment without a context resolves nothing but builtins. The library completion, the
"add unit to uses" fix and the postfix templates stand down in a fragment: each would write into the field, or into
the user's source.

## What resolution does not do

- No defines of the *includer* inside an include fragment: a fragment is evaluated on its own, leniently,
  so a `{$IFDEF INTERFACE}` guarded by the includer's `{$DEFINE INTERFACE}` keeps both branches rather than
  being decided. Anything reasoning about absence therefore still stands down in files using directives
  (`PascalInspectionGuards`), until that guard is relaxed on purpose.
- The include *index* records an `{$I}` in a dead branch; the resolver does not follow it.
- No binary symbol sources: no PPU parsing, no DCU. Builtins are a documented minimal table, versioned so
  a provider reading the configured toolchain's RTL can replace it.
