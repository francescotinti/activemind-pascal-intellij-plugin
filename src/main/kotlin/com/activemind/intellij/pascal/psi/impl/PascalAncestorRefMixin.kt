package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.resolve.PascalTypeNameReferences
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiReference

/**
 * A base class or implemented interface in `TFoo = class(TBar, IBaz)`.
 *
 * Giving ancestors their own reference is what makes cross-unit inheritance work: before this,
 * ancestors were bare `qualifiedName` nodes with no reference, so member lookup silently fell back
 * to searching the current file only.
 *
 * The mixin is deliberately on `ancestorRef` and NOT on `qualifiedName`: the latter also carries
 * every declaration name, which would create self-references and corrupt Find Usages.
 */
abstract class PascalAncestorRefMixin(node: ASTNode) : ASTWrapperPsiElement(node) {

    override fun getReference(): PsiReference? = PascalTypeNameReferences.lastSegmentOf(this)

    fun resolveTypeDeclaration(): PascalTypeDecl? = reference?.resolve() as? PascalTypeDecl
}
