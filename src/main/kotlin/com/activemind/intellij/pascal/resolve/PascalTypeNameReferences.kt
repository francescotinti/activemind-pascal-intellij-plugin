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

    fun lastSegmentOf(element: PsiElement): PsiReference? {
        val qualified = element.node.findChildByType(PascalTypes.QUALIFIED_NAME) ?: return null
        val identifier = qualified.getChildren(null)
            .lastOrNull { it.elementType == PascalTypes.IDENTIFIER } ?: return null
        val offset = identifier.psi.textOffset - element.textOffset
        return PascalIdentifierReference(element, offset, identifier.textLength)
    }
}
