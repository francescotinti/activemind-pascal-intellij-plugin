package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.types.PascalVisibility

/**
 * The virtual methods of `TObject`, as Free Pascal 3.2.2 declares them in `rtl/inc/objpash.inc`.
 *
 * A table, because the PSI cannot reach them: `System` is never named in a `uses` clause, so a class
 * declared `class(TObject)` — or just `class` — has no resolvable base, and the dialog would be empty
 * for exactly the classes whose `Destroy` gets overridden most. The entries are offered **only** when
 * the ancestor chain ends in an unresolved `TObject`, and are labelled as built in, so what the user
 * sees is a stated source and not a guess.
 *
 * Kept to the methods a descendant plausibly overrides. `Dispatch`, `NewInstance`, `FreeInstance` and
 * `SafeCallException` exist and are virtual too, but overriding them is RTL work, not application
 * code, and listing them would bury `Destroy`.
 */
internal object PascalWellKnownVirtuals {

    val TOBJECT: List<PascalOverridable> = listOf(
        entry(PascalRoutineKind.DESTRUCTOR, "Destroy"),
        entry(PascalRoutineKind.PROCEDURE, "AfterConstruction"),
        entry(PascalRoutineKind.PROCEDURE, "BeforeDestruction"),
        entry(PascalRoutineKind.FUNCTION, "ToString", returnType = "AnsiString"),
        entry(PascalRoutineKind.FUNCTION, "Equals", parameters = "(Obj: TObject)", arguments = "Obj", returnType = "Boolean"),
        entry(PascalRoutineKind.FUNCTION, "GetHashCode", returnType = "PtrInt"),
        entry(PascalRoutineKind.PROCEDURE, "DefaultHandler", parameters = "(var Message)", arguments = "Message"),
    )

    private fun entry(
        kind: PascalRoutineKind,
        name: String,
        parameters: String = "",
        arguments: String = "",
        returnType: String? = null,
    ) = PascalOverridable(
        ownerName = "TObject",
        name = name,
        arity = if (arguments.isEmpty()) 0 else arguments.count { it == ',' } + 1,
        kind = kind,
        isClassMethod = false,
        isAbstract = false,
        visibility = PascalVisibility.PUBLIC,
        parametersText = parameters,
        argumentsText = arguments,
        returnType = returnType,
        wellKnown = true,
    )
}
