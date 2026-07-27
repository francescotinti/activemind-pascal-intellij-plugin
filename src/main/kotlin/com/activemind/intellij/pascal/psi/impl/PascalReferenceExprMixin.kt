package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalElementFactory
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalOverloads
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiElementResolveResult
import com.intellij.psi.PsiPolyVariantReferenceBase
import com.intellij.psi.ResolveResult
import com.intellij.util.IncorrectOperationException

/** A bare identifier used as an expression; resolves through the lexical scope chain. */
abstract class PascalReferenceExprMixin(node: ASTNode) : ASTWrapperPsiElement(node) {

    override fun getReference(): PsiReference? {
        val identifier = node.findChildByType(PascalTypes.IDENTIFIER) ?: return null
        return PascalIdentifierReference(this, identifier.psi.startOffsetInParent, identifier.textLength)
    }
}

/**
 * Poly-variant on purpose: an overload set has several legitimate targets, and
 * `PsiReferenceBase` has no channel to expose them — it would silently return the first.
 * `resolve()` still yields a single element when the set narrows to one (the platform's default
 * behaviour), so ordinary Ctrl+Click is unchanged.
 */
class PascalIdentifierReference(
    element: PsiElement,
    offsetInElement: Int,
    length: Int,
) : PsiPolyVariantReferenceBase<PsiElement>(element, TextRange(offsetInElement, offsetInElement + length)) {

    override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> {
        val candidates = PascalOverloads.candidates(element, value)
        if (candidates.isEmpty()) {
            // Fall back to the plain scope walk, which also covers non-declaration targets.
            val single = PascalScopes.resolve(element, value) ?: return ResolveResult.EMPTY_ARRAY
            return arrayOf(PsiElementResolveResult(single as PsiElement))
        }
        return PascalOverloads.filterByCallSite(candidates, element)
            .map { PsiElementResolveResult(it as PsiElement) }
            .toTypedArray()
    }

    /**
     * Intentionally empty: completion is served by `PascalCompletionContributor`.
     *
     * Returning variants here as well made every declaration appear twice in the lookup, because
     * the platform merges reference variants with contributor results. The contributor is the
     * current mechanism and the only one that also supplies keywords and type text.
     */
    override fun getVariants(): Array<Any> = emptyArray()

    /** The IDENTIFIER leaf the reference range points at, wherever it sits in the subtree. */
    private fun identifierAtRange(): com.intellij.lang.ASTNode? {
        val start = element.textRange.startOffset + rangeInElement.startOffset
        return com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(element, com.intellij.psi.PsiElement::class.java)
            .asSequence()
            .map { it.node }
            .filter { it != null && it.elementType == PascalTypes.IDENTIFIER }
            .firstOrNull { it.textRange.startOffset == start }
    }


    /**
     * Updates the text of THIS reference when its target is renamed.
     *
     * The identifier is located by the reference's own **range**, not by taking the first one under the
     * element. That distinction is load-bearing: on `procedure TPerson.Describe;` the reference covers
     * the qualifier, which is neither the first identifier the old search reached nor a direct child of
     * anything it looked at — so renaming the class silently changed nothing at all.
     *
     * The identifier is replaced with a freshly parsed node, so the tree stays well formed. Only the
     * identifier inside the range is touched — comments and string literals holding the same word are
     * never rewritten.
     */
    override fun handleElementRename(newElementName: String): PsiElement {
        val identifier = identifierAtRange()
            ?: element.node.findChildByType(PascalTypes.IDENTIFIER)
            ?: element.node.getChildren(null)
                .firstNotNullOfOrNull { it.findChildByType(PascalTypes.IDENTIFIER) }
            ?: return element

        val replacement = PascalElementFactory.createIdentifierNode(element.project, newElementName)
            ?: throw IncorrectOperationException("'\$newElementName' is not a valid Pascal identifier")

        identifier.treeParent.replaceChild(identifier, replacement)
        return element
    }
}
