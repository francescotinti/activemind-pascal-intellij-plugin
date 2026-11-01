package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.psi.PsiElement
import com.intellij.psi.tree.IElementType

/**
 * What actually leaves the tree when a declaration is deleted.
 *
 * The platform deletes with `PsiElement.delete()`, one element at a time, and a Pascal declaration is
 * never the whole story of its own text. A unit-level routine, type, constant or variable sits inside a
 * `declaration` wrapper; a class member sits inside a `memberDecl` wrapper; a constant sits inside a
 * `const` section that is nothing but the keyword once its last constant is gone. Deleting the named
 * node alone would leave `const` standing on its own line, or a wrapper with nothing in it — code that
 * no longer compiles and looks like the plugin did it, which it did.
 *
 * So the unit of deletion is computed here, once, and `delete()` on a stub-backed named element defers
 * to it. The trailing `;` needs no care: the grammar puts it inside the declaration node.
 */
object PascalDeletion {

    fun unitOf(element: PsiElement): PsiElement {
        val parent = element.parent ?: return element
        val parentType = parent.node?.elementType

        if (parentType == PascalTypes.DECLARATION || parentType == PascalTypes.MEMBER_DECL) return parent

        if (parentType in SECTIONS && parent.children.size == 1) {
            // The last declaration of its section: the section goes, keyword included — and the
            // section's own wrapper with it, when it has one.
            return unitOf(parent).takeIf { it !== parent } ?: parent
        }

        return element
    }

    private val SECTIONS: Set<IElementType> = setOf(
        PascalTypes.CONST_SECTION,
        PascalTypes.TYPE_SECTION,
        PascalTypes.VAR_SECTION,
        PascalTypes.THREAD_VAR_SECTION,
        PascalTypes.CLASS_VAR_SECTION,
    )
}
