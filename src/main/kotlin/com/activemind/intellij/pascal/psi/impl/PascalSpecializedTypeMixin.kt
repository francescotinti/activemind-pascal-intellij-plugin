package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.resolve.PascalTypeNameReferences
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiReference

/**
 * `specialize TList<Integer>` used as a type.
 *
 * The reference covers only the generic's name; each type argument is a `typeRef` of its own and
 * carries its own reference, so Ctrl+Click works on `TList` and on `Integer` independently.
 */
abstract class PascalSpecializedTypeMixin(node: ASTNode) : ASTWrapperPsiElement(node) {

    override fun getReference(): PsiReference? = PascalTypeNameReferences.lastSegmentOf(this)
}
