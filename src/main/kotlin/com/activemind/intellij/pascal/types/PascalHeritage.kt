package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalAncestorRef
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.impl.PascalAncestorRefMixin
import com.intellij.psi.PsiElement

enum class PascalTypeKind { CLASS, OBJECT, INTERFACE, RECORD, UNKNOWN }

/**
 * Ancestors of a class, classified.
 *
 * Anything that cannot be *proved* to be a class or an interface lands in [unclassified] — it is
 * never assumed to be the base class. Guessing here would inject a wrong type's members into
 * completion, which is worse than contributing nothing.
 */
data class PascalHeritage(
    val baseClass: PascalAncestorRef?,
    val interfaces: List<PascalAncestorRef>,
    val unclassified: List<PascalAncestorRef>,
)

object PascalHeritageResolver {

    private const val MAX_DEPTH = 20

    /** The declared kind of a class/record body, read from its own keyword. */
    fun kindOf(body: PsiElement): PascalTypeKind {
        if (body.node?.elementType == PascalTypes.RECORD_TYPE) return PascalTypeKind.RECORD
        val keyword = body.node?.getChildren(null)?.firstOrNull {
            it.elementType == PascalTypes.CLASS ||
                it.elementType == PascalTypes.OBJECT ||
                it.elementType == PascalTypes.INTERFACE
        }
        return when (keyword?.elementType) {
            PascalTypes.CLASS -> PascalTypeKind.CLASS
            PascalTypes.OBJECT -> PascalTypeKind.OBJECT
            PascalTypes.INTERFACE -> PascalTypeKind.INTERFACE
            else -> PascalTypeKind.UNKNOWN
        }
    }

    /** The kind a type declaration ultimately denotes, following aliases. */
    fun kindOfDeclaration(declaration: PascalTypeDecl, depth: Int = 0): PascalTypeKind {
        if (depth > MAX_DEPTH) return PascalTypeKind.UNKNOWN
        val typeRef = declaration.typeRef ?: return PascalTypeKind.UNKNOWN

        typeRef.classType?.let { return kindOf(it) }
        typeRef.recordType?.let { return PascalTypeKind.RECORD }

        val aliased = typeRef.simpleType?.reference?.resolve() as? PascalTypeDecl
        return aliased?.let { kindOfDeclaration(it, depth + 1) } ?: PascalTypeKind.UNKNOWN
    }

    /**
     * Splits the ancestor list.
     *
     * For an `interface` every ancestor is a parent interface — no resolution needed. For a
     * class/object the first ancestor is the base class only if it actually resolves to a
     * class-like type; otherwise it is an interface or unclassified.
     */
    fun heritageOf(classType: PascalClassType): PascalHeritage {
        val ancestors = classType.classHeritage?.ancestorRefList.orEmpty()
        if (ancestors.isEmpty()) return PascalHeritage(null, emptyList(), emptyList())

        if (kindOf(classType) == PascalTypeKind.INTERFACE) {
            return PascalHeritage(null, ancestors, emptyList())
        }

        var baseClass: PascalAncestorRef? = null
        val interfaces = mutableListOf<PascalAncestorRef>()
        val unclassified = mutableListOf<PascalAncestorRef>()

        ancestors.forEachIndexed { index, ancestor ->
            val declaration = (ancestor as? PascalAncestorRefMixin)?.resolveTypeDeclaration()
            when (declaration?.let { kindOfDeclaration(it) }) {
                PascalTypeKind.CLASS, PascalTypeKind.OBJECT ->
                    if (index == 0 && baseClass == null) baseClass = ancestor else unclassified += ancestor

                PascalTypeKind.INTERFACE -> interfaces += ancestor

                else -> unclassified += ancestor
            }
        }
        return PascalHeritage(baseClass, interfaces, unclassified)
    }
}
