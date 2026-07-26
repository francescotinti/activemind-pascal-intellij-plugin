package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.resolve.PascalTypeNameReferences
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

    override fun getReference(): PsiReference? = PascalTypeNameReferences.lastSegmentOf(this)
}
