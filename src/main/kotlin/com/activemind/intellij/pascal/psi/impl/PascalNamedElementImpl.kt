package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement

/**
 * Shared behaviour for named declarations. Grammar-Kit mixes this into the generated PSI classes
 * via the `mixin` attribute, so no generated class is edited by hand (CLAUDE.md §9.4).
 *
 * The naming logic itself lives in [PascalNamedElementSupport], shared with the stub-backed base.
 */
abstract class PascalNamedElementImpl(node: ASTNode) : ASTWrapperPsiElement(node), PascalNamedElement {

    override fun getNameIdentifier(): PsiElement? = PascalNamedElementSupport.nameIdentifierOf(node)

    override fun getName(): String? = nameIdentifier?.text

    override fun setName(name: String): PsiElement =
        PascalNamedElementSupport.rename(this, nameIdentifier, name)

    override fun getTextOffset(): Int = nameIdentifier?.textOffset ?: super.getTextOffset()
}
