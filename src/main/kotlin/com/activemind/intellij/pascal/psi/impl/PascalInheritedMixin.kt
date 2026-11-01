package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalElementFactory
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalInheritedResolution
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiElementResolveResult
import com.intellij.psi.PsiPolyVariantReferenceBase
import com.intellij.psi.PsiReference
import com.intellij.psi.ResolveResult
import com.intellij.util.IncorrectOperationException

/**
 * `inherited Foo(x)` as a statement and `inherited Foo` as an expression: both name the ancestor's `Foo`.
 *
 * The reference sits on the **last** identifier of the qualified name, so Find Usages — which looks up
 * the word and then asks the elements above it for references — finds the call, and a rename of the
 * ancestor's method rewrites it. A bare `inherited;` has no word to index, so its reference covers the
 * keyword instead: navigation works, usage search does not need to, and a rename leaves it alone.
 *
 * On these two nodes rather than on `qualifiedName`, which also spells every declared name and would
 * turn each declaration into a reference to itself.
 */
abstract class PascalInheritedMixin(node: ASTNode) : ASTWrapperPsiElement(node) {

    override fun getReference(): PsiReference? {
        val qualified = node.findChildByType(PascalTypes.QUALIFIED_NAME)
        val identifier = qualified?.getChildren(null)?.lastOrNull { it.elementType == PascalTypes.IDENTIFIER }
        if (identifier != null) {
            val offset = identifier.startOffset - node.startOffset
            return PascalInheritedReference(this, TextRange(offset, offset + identifier.textLength), identifier.text)
        }
        val keyword = node.findChildByType(PascalTypes.INHERITED) ?: return null
        val offset = keyword.startOffset - node.startOffset
        return PascalInheritedReference(this, TextRange(offset, offset + keyword.textLength), null)
    }
}

/** Poly-variant like [PascalIdentifierReference]: the ancestor may overload the name. */
class PascalInheritedReference(
    element: PsiElement,
    range: TextRange,
    private val name: String?,
) : PsiPolyVariantReferenceBase<PsiElement>(element, range) {

    override fun multiResolve(incompleteCode: Boolean): Array<ResolveResult> =
        PascalInheritedResolution.candidates(element, name)
            .map { PsiElementResolveResult(it) }
            .toTypedArray()

    override fun getVariants(): Array<Any> = emptyArray()

    override fun handleElementRename(newElementName: String): PsiElement {
        if (name == null) return element // `inherited;` carries no name to rewrite

        val start = element.textRange.startOffset + rangeInElement.startOffset
        val identifier = com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(element, PsiElement::class.java)
            .asSequence()
            .map { it.node }
            .firstOrNull { it != null && it.elementType == PascalTypes.IDENTIFIER && it.textRange.startOffset == start }
            ?: return element

        val replacement = PascalElementFactory.createIdentifierNode(element.project, newElementName)
            ?: throw IncorrectOperationException("'$newElementName' is not a valid Pascal identifier")
        identifier.treeParent.replaceChild(identifier, replacement)
        return element
    }
}
