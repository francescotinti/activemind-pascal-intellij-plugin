package com.activemind.intellij.pascal.generate

/**
 * The Pascal an override is written as, verbatim.
 *
 * Same hard-coded widths as [PascalAccessorText], for the same reason: the formatter produces exactly
 * these, so *Reformat Code* on the result changes nothing, and `PascalOverrideMethodsTest` pins that.
 */
internal object PascalOverrideText {

    private const val ROUTINE_INDENT = "  "
    private const val BODY_INDENT = "    "

    /**
     * `    procedure Foo(A: Integer); override;` — with `overload;` first when the class already
     * declares another `Foo`, which Delphi mode requires and objfpc mode accepts.
     */
    fun declaration(member: PascalOverridable, overload: Boolean): String = buildString {
        append(PascalAccessorText.MEMBER_INDENT).append(member.headingText).append(';')
        if (overload) append(" overload;")
        append(" override;")
    }

    /**
     * The body, complete.
     *
     * A procedure, constructor or destructor calls `inherited` with the same arguments; a function
     * assigns its result. An **abstract** ancestor gets an empty body instead: `inherited` on an
     * abstract method compiles and aborts at run time with error 211, and generating it would be
     * generating a crash.
     */
    fun body(owner: String, member: PascalOverridable): String = buildString {
        append(ROUTINE_INDENT)
        if (member.isClassMethod) append("class ")
        append(member.kind.keyword).append(' ').append(owner).append('.').append(member.name)
        append(member.parametersText)
        member.returnType?.let { append(": ").append(it) }
        append(";\n")
        append(ROUTINE_INDENT).append("begin\n")
        if (member.isAbstract) {
            append('\n')
        } else {
            append(BODY_INDENT)
            if (member.kind == PascalRoutineKind.FUNCTION) append("Result := ")
            append("inherited ").append(member.name)
            if (member.argumentsText.isNotEmpty()) append('(').append(member.argumentsText).append(')')
            append(";\n")
        }
        append(ROUTINE_INDENT).append("end;")
    }
}
