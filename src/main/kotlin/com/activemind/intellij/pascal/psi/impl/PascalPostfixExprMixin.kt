package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalElementFactory
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalMemberResolution
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiReferenceBase
import com.intellij.util.IncorrectOperationException

/**
 * `receiver.member` — the member part gets its own reference so Ctrl+Click lands on the field or
 * method, not on the receiver.
 *
 * Only the LAST `.identifier` is referenced here; the receiver keeps its own reference, which is
 * what makes a chain like `a.b.c` navigable segment by segment.
 */
abstract class PascalPostfixExprMixin(node: ASTNode) : ASTWrapperPsiElement(node) {

    override fun getReference(): PsiReference? {
        val children = node.getChildren(null)
        val dotIndex = children.indexOfLast { it.elementType == PascalTypes.DOT }
        if (dotIndex < 0) return null

        val member = children.drop(dotIndex + 1)
            .firstOrNull { it.elementType == PascalTypes.IDENTIFIER } ?: return null
        val receiver = children.take(dotIndex).lastOrNull { it.psi != null }?.psi ?: return null

        val start = member.psi.textOffset - textOffset
        return MemberReference(this, TextRange(start, start + member.textLength), receiver)
    }
}

private class MemberReference(
    element: PsiElement,
    range: TextRange,
    private val receiver: PsiElement,
) : PsiReferenceBase<PsiElement>(element, range) {

    override fun resolve(): PsiElement? =
        PascalMemberResolution.resolveMember(receiver, value) as? PsiElement

    override fun getVariants(): Array<Any> = emptyArray() // completion is the contributor's job

    override fun handleElementRename(newElementName: String): PsiElement {
        val children = element.node.getChildren(null)
        val dotIndex = children.indexOfLast { it.elementType == PascalTypes.DOT }
        val member = children.drop(dotIndex + 1)
            .firstOrNull { it.elementType == PascalTypes.IDENTIFIER } ?: return element

        val replacement = PascalElementFactory.createIdentifierNode(element.project, newElementName)
            ?: throw IncorrectOperationException("'$newElementName' is not a valid Pascal identifier")

        member.treeParent.replaceChild(member, replacement)
        return element
    }
}
