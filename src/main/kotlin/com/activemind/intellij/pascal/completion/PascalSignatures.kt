package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes

/**
 * How a routine's signature reads (CLAUDE.md §13.2, §13.3).
 *
 * One implementation, used by both completion and Parameter Info. They answer the same question at
 * different moments — what does this routine take, and what does it give back — and two renderings of
 * it would eventually disagree about something as visible as whether `const` is shown.
 *
 * The modifiers are part of the answer, not decoration: `var` and `out` decide whether the caller's
 * variable is written to, which is exactly what someone choosing between two routines needs to know
 * before choosing.
 */
object PascalSignatures {

    /** `(const Value: AnsiString; var Count: Integer)`, or the empty string when there are none. */
    fun parameters(routine: PascalRoutineDecl): String {
        val parameters = routine.routineHeading?.parameterList?.parameterList.orEmpty()
        if (parameters.isEmpty()) return ""
        return parameters.joinToString("; ", prefix = "(", postfix = ")", transform = ::render)
    }

    /**
     * The result type of a function; null for a procedure, which has none.
     *
     * Read from the heading's own `typeRef`. `routineResult` is a private rule, so it contributes no
     * node of its own and its type lands directly under the heading — where a parameter's type never
     * does, being nested inside the parameter list.
     */
    fun returnType(routine: PascalRoutineDecl): String? =
        routine.routineHeading?.typeRef?.text?.trim()?.takeIf { it.isNotEmpty() }

    /** `(A: Integer): AnsiString` — everything after the name. */
    fun signature(routine: PascalRoutineDecl): String =
        parameters(routine) + (returnType(routine)?.let { ": $it" } ?: "")

    /**
     * One parameter, with its passing mode and default value.
     *
     * A group declares several names at once — `A, B: Integer` — and is rendered as written rather
     * than split, because that is how the declaration reads and how the caller counts arguments.
     */
    fun render(parameter: PascalParameter): String = buildString {
        parameter.node.getChildren(null)
            .firstOrNull { it.elementType in MODIFIERS }
            ?.let { append(it.text).append(' ') }

        append(parameter.identifierList?.text ?: parameter.name ?: "?")
        parameter.typeRef?.let { append(": ").append(it.text.trim()) }
        parameter.expr?.let { append(" = ").append(it.text.trim()) }
    }

    private val MODIFIERS = com.intellij.psi.tree.TokenSet.create(
        PascalTypes.CONST, PascalTypes.VAR, PascalTypes.OUT, PascalTypes.CONSTREF,
    )
}
