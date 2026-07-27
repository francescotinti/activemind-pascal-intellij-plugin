package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalUnitResolver
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import com.intellij.psi.PsiReferenceBase
import com.intellij.psi.search.GlobalSearchScope

/** A unit name inside a `uses` clause; navigates to the file that declares that unit. */
abstract class PascalUsesItemMixin(node: ASTNode) : ASTWrapperPsiElement(node) {

    override fun getReference(): PsiReference? {
        val qualified = node.findChildByType(PascalTypes.QUALIFIED_NAME) ?: return null
        return UnitReference(this, TextRange(qualified.psi.startOffsetInParent, qualified.textLength))
    }
}

private class UnitReference(element: PsiElement, range: TextRange) :
    PsiReferenceBase<PsiElement>(element, range) {

    override fun resolve(): PsiElement? =
        PascalUnitResolver.findUnit(element.project, value, GlobalSearchScope.allScope(element.project))

    /**
     * Intentionally empty: unit-name completion is served by `PascalCompletionContributor`.
     *
     * The platform merges reference variants with contributor results, so returning them here as well
     * put every unit name in the popup twice. This is the same conclusion already reached for
     * `PascalIdentifierReference`, and for the same reason: the contributor is the mechanism that can
     * also scope the suggestions and label them.
     */
    override fun getVariants(): Array<Any> = emptyArray()
}
