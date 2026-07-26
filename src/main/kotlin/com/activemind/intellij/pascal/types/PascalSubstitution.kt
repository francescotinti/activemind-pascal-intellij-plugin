package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypeParam
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.util.PsiTreeUtil

/**
 * A binding of type parameters to type arguments.
 *
 * Needed because the PSI of a generic's members is **shared** by every specialization: `Item: T` is
 * one declaration, and only the substitution tells `TBox<TPerson>.Item` apart from
 * `TBox<TCar>.Item`.
 *
 * Keys are normalised with `toPascalKey()`, like every other name in the plugin.
 */
@JvmInline
value class PascalSubstitution(private val bindings: Map<String, PascalType>) {

    val isEmpty: Boolean get() = bindings.isEmpty()

    /** Replaces type parameters inside [type], descending into pointers and arrays. */
    fun apply(type: PascalType): PascalType {
        if (bindings.isEmpty()) return type
        return when (type) {
            is PascalType.TypeParameter -> bindings[type.name.toPascalKey()] ?: type
            is PascalType.Pointer -> PascalType.Pointer(apply(type.target))
            is PascalType.Array -> PascalType.Array(apply(type.element))
            // A name that failed to resolve may still BE a parameter, when the mention could not be
            // linked to its declaration; matching by name is the honest best effort here.
            is PascalType.UnresolvedNamed ->
                bindings[type.name.toPascalKey()] ?: type
            else -> type
        }
    }

    companion object {
        val EMPTY = PascalSubstitution(emptyMap())

        /**
         * Pairs the parameters declared by [generic] with [arguments], in order.
         *
         * A count mismatch binds only what can be paired instead of failing: half a substitution is
         * still useful in an editor, and reporting `Error` for code the user is still typing would
         * be a false positive.
         */
        fun of(generic: PascalTypeDecl, arguments: List<PascalType>): PascalSubstitution {
            val parameters = parametersOf(generic)
            if (parameters.isEmpty() || arguments.isEmpty()) return EMPTY

            val bindings = LinkedHashMap<String, PascalType>()
            parameters.zip(arguments).forEach { (parameter, argument) ->
                parameter.name?.toPascalKey()?.let { bindings[it] = argument }
            }
            return PascalSubstitution(bindings)
        }

        /** Type parameters declared by [generic], in declaration order. */
        fun parametersOf(generic: PascalTypeDecl): List<PascalTypeParam> {
            val list = generic.typeParamList ?: return emptyList()
            return PsiTreeUtil.findChildrenOfType(list, PascalTypeParam::class.java).toList()
        }
    }
}
