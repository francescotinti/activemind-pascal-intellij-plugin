package com.activemind.intellij.pascal.generate

/**
 * The generated Pascal, verbatim.
 *
 * Every indent here is hard-coded rather than computed, and that is deliberate. The formatter already
 * produces exactly these widths — `IMPLEMENTATION_SECTION`, `CLASS_TYPE` and `BLOCK` are indenting
 * parents with `INDENT_SIZE = 2`, and `begin`/`end` are framing keywords that take no indent of their
 * own — so emitting pre-indented text makes a later *Reformat Code* a no-op. `PascalAccessorTextTest`
 * pins the strings and `testReformatIsANoOp` pins the agreement with the formatter, so a change to
 * either side fails rather than silently drifting.
 *
 * Nothing here touches PSI, so the required output is testable without a file, a tree or an editor.
 */
internal object PascalAccessorText {

    /** Members live inside a type declaration, itself inside a type section: 2 + 2. */
    const val MEMBER_INDENT: String = "    "

    /** Routines in the implementation section: one level in. */
    private const val ROUTINE_INDENT = "  "

    /** Statements inside a routine body: one level further. */
    private const val BODY_INDENT = "    "

    /** The visibility marker sits at the type-declaration level, one level out from its members. */
    private const val MARKER_INDENT = "  "

    /** A plain field: the one line a `private` section gains. */
    fun fieldDecl(name: String, type: String): String =
        "${MEMBER_INDENT}$name: $type;"

    fun getterDecl(name: String, type: String): String =
        "${MEMBER_INDENT}function Get$name: $type;"

    /**
     * The parameter is named after the property, not `Value`.
     *
     * This follows the convention in the code this feature was designed against
     * (`procedure SetImporto(Importo: Currency);`), not the Delphi habit. The name shows up in
     * parameter info and in the generated body, so matching the surrounding code matters more than
     * matching a different ecosystem's default.
     */
    fun setterDecl(name: String, type: String): String =
        "${MEMBER_INDENT}procedure Set$name($name: $type);"

    fun propertyDecl(name: String, type: String): String =
        "${MEMBER_INDENT}property $name: $type read Get$name write Set$name;"

    fun marker(keyword: String): String = "$MARKER_INDENT$keyword"

    /**
     * A complete getter: no empty body, no placeholder.
     *
     * The whole point of the feature is that `function GetImporto: Currency; begin end;` — which
     * returns an undefined value and which the user's own hand-written code was full of — can no
     * longer happen.
     */
    fun getterBody(owner: String, name: String, type: String, field: String): String =
        buildString {
            append(ROUTINE_INDENT).append("function $owner.Get$name: $type;").append('\n')
            append(ROUTINE_INDENT).append("begin").append('\n')
            append(BODY_INDENT).append("Result := $field;").append('\n')
            append(ROUTINE_INDENT).append("end;")
        }

    /** A complete setter: the assignment is the body, not a comment promising one. */
    fun setterBody(owner: String, name: String, type: String, field: String): String =
        buildString {
            append(ROUTINE_INDENT).append("procedure $owner.Set$name($name: $type);").append('\n')
            append(ROUTINE_INDENT).append("begin").append('\n')
            append(BODY_INDENT).append("$field := $name;").append('\n')
            append(ROUTINE_INDENT).append("end;")
        }
}
