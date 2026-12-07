package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.psi.impl.PascalIdentifierReference
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference

/**
 * Builds the reference for an element whose text is a (possibly dotted) type name.
 *
 * Only the LAST segment names the type — earlier segments are the unit. Shared by type mentions
 * and by ancestor references so the two cannot drift apart.
 */
object PascalTypeNameReferences {

    /**
     * The **first** segment of a routine's qualified name — the type a method belongs to.
     *
     * `procedure TPerson.Describe;` mentions `TPerson`, and until this existed that mention was not a
     * reference to anything: Ctrl+Click did nothing and renaming the class left the implementation
     * pointing at a type that no longer existed.
     *
     * Only when the name really is qualified; a plain `procedure Describe;` refers to no type.
     */
    fun ownerSegmentOf(element: PsiElement): PsiReference? {
        // On a routine declaration the name sits one level down, inside the heading.
        // Through the heading's own reading of its name: `TList<T>.Get` is two segments although its
        // `qualifiedName` holds one (`PascalRoutineNames`).
        val identifiers = element.node.findChildByType(PascalTypes.ROUTINE_HEADING)
            ?.let(com.activemind.intellij.pascal.psi.impl.PascalRoutineNames::segmentsOf)
            ?: element.node.findChildByType(PascalTypes.QUALIFIED_NAME)
                ?.getChildren(null)?.filter { it.elementType == PascalTypes.IDENTIFIER }
            ?: return null
        if (identifiers.size < 2) return null

        val owner = identifiers.first()
        // `textRange.startOffset`, not `textOffset`: on a *named* element the latter points at the name,
        // so a reference range computed from it comes out negative — which is how a routine declaration
        // asked for the range (-8, -1).
        val offset = owner.psi.textRange.startOffset - element.textRange.startOffset
        return PascalIdentifierReference(element, offset, owner.textLength)
    }

    fun lastSegmentOf(element: PsiElement): PsiReference? {
        val qualified = element.node.findChildByType(PascalTypes.QUALIFIED_NAME) ?: return null
        val identifier = qualified.getChildren(null)
            .lastOrNull { it.elementType == PascalTypes.IDENTIFIER } ?: return null
        val offset = identifier.psi.textRange.startOffset - element.textRange.startOffset
        return PascalIdentifierReference(element, offset, identifier.textLength)
    }
}
