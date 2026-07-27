package com.activemind.intellij.pascal.psi.impl

import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lang.ASTNode
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFileFactory
import com.intellij.util.IncorrectOperationException

/**
 * Naming behaviour shared by the AST-backed and stub-backed named-element bases.
 *
 * Extracted rather than duplicated: a stubbed declaration needs a base class that extends
 * `StubBasedPsiElementBase`, which cannot also extend `ASTWrapperPsiElement`, so there are
 * necessarily two bases. Keeping the logic here means renaming a unit and renaming a local behave
 * identically by construction.
 */
internal object PascalNamedElementSupport {

    /**
     * The identifier that carries the declared name.
     *
     * For `qualifiedName`-headed declarations (a routine such as `TPerson.Describe`) the LAST
     * identifier is the member name; the earlier segments name the owner.
     */
    fun nameIdentifierOf(node: ASTNode): PsiElement? {
        node.findChildByType(PascalTypes.IDENTIFIER)?.psi?.let { return it }

        // A declaration list takes its FIRST name; a qualified name takes its LAST.
        //
        // The two rules differ because the parts mean different things: in `A, B: Integer` both names are
        // declared and the first is simply the primary one, whereas in `TPerson.Describe` the earlier
        // segments name an OWNER and only the last is declared here.
        //
        // First-for-lists also makes the AST agree with the stub, which stores names in document order.
        // While they disagreed, a field's name depended on whether its file happened to be parsed — the
        // hardest class of bug to reproduce.
        node.findChildByType(PascalTypes.IDENTIFIER_LIST)?.let { list ->
            return list.getChildren(null)
                .firstOrNull { it.elementType == PascalTypes.IDENTIFIER }
                ?.psi
        }

        val qualified = node.findChildByType(PascalTypes.QUALIFIED_NAME)
            ?: node.findChildByType(PascalTypes.ROUTINE_HEADING)
                ?.findChildByType(PascalTypes.QUALIFIED_NAME)
        return qualified?.getChildren(null)
            ?.lastOrNull { it.elementType == PascalTypes.IDENTIFIER }
            ?.psi
    }

    fun rename(element: PsiElement, identifier: PsiElement?, newName: String): PsiElement {
        val target = identifier
            ?: throw IncorrectOperationException("cannot rename a declaration without a name")
        val replacement = createIdentifier(element, newName)
            ?: throw IncorrectOperationException("'$newName' is not a valid Pascal identifier")
        target.node.treeParent.replaceChild(target.node, replacement.node)
        return element
    }

    /** Builds a fresh identifier by parsing a throwaway file — never by string surgery. */
    private fun createIdentifier(context: PsiElement, name: String): PsiElement? {
        if (!isValidPascalIdentifier(name)) return null
        val file = PsiFileFactory.getInstance(context.project).createFileFromText(
            "dummy.pas",
            PascalFileType,
            "var $name: Integer;",
        )
        return file.node.findLeafElementAt(4)?.psi
    }

    private fun isValidPascalIdentifier(name: String): Boolean =
        name.isNotEmpty() && (name[0].isLetter() || name[0] == '_') &&
            name.all { it.isLetterOrDigit() || it == '_' }
}
