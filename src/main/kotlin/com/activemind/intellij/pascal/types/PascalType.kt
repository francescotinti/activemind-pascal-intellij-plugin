package com.activemind.intellij.pascal.types

import com.intellij.psi.PsiElement

/**
 * Minimal type model (CLAUDE.md §20.2).
 *
 * Only what member resolution and completion need today. The distinction between [Unknown] and
 * [Error] is deliberate and load-bearing: "we could not work it out" must never be reported to
 * the user as "this is wrong".
 */
sealed interface PascalType {

    val presentableName: String

    /** Information is simply not available (incomplete code, unsupported construct). */
    data object Unknown : PascalType {
        override val presentableName: String get() = "?"
    }

    /** A genuinely invalid construction. */
    data object Error : PascalType {
        override val presentableName: String get() = "<error>"
    }

    /** A built-in scalar such as Integer or string. */
    data class Primitive(val name: String) : PascalType {
        override val presentableName: String get() = name
    }

    /**
     * A named type whose declaration was found. [declaration] points at the `typeDecl`, and
     * [body] at the class/record body when the type has members.
     */
    data class Named(
        val name: String,
        val declaration: PsiElement,
        val body: PsiElement?,
    ) : PascalType {
        override val presentableName: String get() = name
    }

    /** A name that looks like a type but could not be resolved. */
    data class UnresolvedNamed(val name: String) : PascalType {
        override val presentableName: String get() = name
    }

    /** A generic's own parameter (`T`), before any substitution is applied. */
    data class TypeParameter(val name: String, val declaration: PsiElement) : PascalType {
        override val presentableName: String get() = name
    }

    /**
     * A generic type with its arguments bound: `specialize TList<Integer>`.
     *
     * [generic] carries the shared declaration and member bodies; [substitution] is what makes two
     * specializations of the same generic behave as different types.
     */
    data class Specialized(
        val generic: Named,
        val substitution: PascalSubstitution,
        val arguments: List<PascalType>,
    ) : PascalType {
        override val presentableName: String
            get() = generic.name + arguments.joinToString(", ", "<", ">") { it.presentableName }
    }

    data class Pointer(val target: PascalType) : PascalType {
        override val presentableName: String get() = "^" + target.presentableName
    }

    data class Array(val element: PascalType) : PascalType {
        override val presentableName: String get() = "array of " + element.presentableName
    }
}
