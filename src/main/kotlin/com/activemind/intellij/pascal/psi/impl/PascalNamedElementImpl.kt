package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.extapi.psi.ASTWrapperPsiElement
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.util.IncorrectOperationException

/**
 * Shared behaviour for named declarations. Grammar-Kit mixes this into the generated PSI classes
 * via the `mixin` attribute, so no generated class is edited by hand (CLAUDE.md §9.4).
 */
abstract class PascalNamedElementImpl(node: ASTNode) : ASTWrapperPsiElement(node), PascalNamedElement {

    /**
     * The first identifier of the declaration. For `qualifiedName`-headed declarations (a routine
     * such as `TPerson.Describe`) the LAST identifier is the declared member name.
     */
    override fun getNameIdentifier(): PsiElement? {
        val direct = node.findChildByType(PascalTypes.IDENTIFIER)?.psi
        if (direct != null) return direct

        val qualified = node.findChildByType(PascalTypes.QUALIFIED_NAME)
            ?: node.findChildByType(PascalTypes.ROUTINE_HEADING)
                ?.findChildByType(PascalTypes.QUALIFIED_NAME)
            ?: node.findChildByType(PascalTypes.IDENTIFIER_LIST)
        return qualified?.getChildren(null)
            ?.lastOrNull { it.elementType == PascalTypes.IDENTIFIER }
            ?.psi
    }

    override fun getName(): String? = nameIdentifier?.text

    override fun setName(name: String): PsiElement {
        val identifier = nameIdentifier
            ?: throw IncorrectOperationException("cannot rename a declaration without a name")
        val replacement = createIdentifier(name)
            ?: throw IncorrectOperationException("'$name' is not a valid Pascal identifier")
        identifier.node.treeParent.replaceChild(identifier.node, replacement.node)
        return this
    }

    override fun getTextOffset(): Int = nameIdentifier?.textOffset ?: super.getTextOffset()

    /** Builds a fresh identifier by parsing a throwaway file — never by string surgery. */
    private fun createIdentifier(name: String): PsiElement? {
        if (!isValidPascalIdentifier(name)) return null
        val file = com.intellij.psi.PsiFileFactory.getInstance(project).createFileFromText(
            "dummy.pas",
            com.activemind.intellij.pascal.lang.PascalFileType,
            "var $name: Integer;",
        )
        return file.node.findLeafElementAt(4)?.psi
    }

    private fun isValidPascalIdentifier(name: String): Boolean =
        name.isNotEmpty() && (name[0].isLetter() || name[0] == '_') &&
            name.all { it.isLetterOrDigit() || it == '_' }
}
