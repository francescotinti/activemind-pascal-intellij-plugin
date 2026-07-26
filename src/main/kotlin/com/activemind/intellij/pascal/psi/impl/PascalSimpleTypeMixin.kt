package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiReference

/**
 * A type mention such as `X: TId`.
 *
 * Type references travel through `simpleType`/`qualifiedName`, not through `referenceExpr`, so
 * they need their own reference or Ctrl+Click on a type would do nothing.
 */
abstract class PascalSimpleTypeMixin(node: ASTNode) : ASTWrapperPsiElement(node) {

    override fun getReference(): PsiReference? {
        val qualified = node.findChildByType(PascalTypes.QUALIFIED_NAME) ?: return null
        // For a dotted name only the last segment names the type; earlier segments are the unit.
        val identifier = qualified.getChildren(null)
            .lastOrNull { it.elementType == PascalTypes.IDENTIFIER } ?: return null
        val offset = identifier.psi.textOffset - textOffset
        return PascalIdentifierReference(this, offset, identifier.textLength)
    }
}
