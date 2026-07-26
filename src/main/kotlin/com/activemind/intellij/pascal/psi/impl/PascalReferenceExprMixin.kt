package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalElementFactory
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiReferenceBase
import com.intellij.util.IncorrectOperationException

/** A bare identifier used as an expression; resolves through the lexical scope chain. */
abstract class PascalReferenceExprMixin(node: ASTNode) : ASTWrapperPsiElement(node) {

    override fun getReference(): PsiReference? {
        val identifier = node.findChildByType(PascalTypes.IDENTIFIER) ?: return null
        return PascalIdentifierReference(this, identifier.psi.startOffsetInParent, identifier.textLength)
    }
}

class PascalIdentifierReference(
    element: PsiElement,
    offsetInElement: Int,
    length: Int,
) : PsiReferenceBase<PsiElement>(element, TextRange(offsetInElement, offsetInElement + length)) {

    override fun resolve(): PsiElement? = PascalScopes.resolve(element, value)

    /**
     * Intentionally empty: completion is served by `PascalCompletionContributor`.
     *
     * Returning variants here as well made every declaration appear twice in the lookup, because
     * the platform merges reference variants with contributor results. The contributor is the
     * current mechanism and the only one that also supplies keywords and type text.
     */
    override fun getVariants(): Array<Any> = emptyArray()

    /**
     * Updates the text of THIS reference when its target is renamed.
     *
     * The identifier is replaced with a freshly parsed node, so the tree stays well formed. Only
     * the identifier inside the reference range is touched — comments and string literals that
     * happen to contain the same word are never rewritten.
     */
    override fun handleElementRename(newElementName: String): PsiElement {
        val identifier = element.node.findChildByType(PascalTypes.IDENTIFIER)
            ?: element.node.getChildren(null)
                .firstNotNullOfOrNull { it.findChildByType(PascalTypes.IDENTIFIER) }
            ?: return element

        val replacement = PascalElementFactory.createIdentifierNode(element.project, newElementName)
            ?: throw IncorrectOperationException("'\$newElementName' is not a valid Pascal identifier")

        identifier.treeParent.replaceChild(identifier, replacement)
        return element
    }
}
