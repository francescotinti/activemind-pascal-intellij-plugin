package com.activemind.intellij.pascal.psi

import com.activemind.intellij.pascal.lang.PascalFileType
import com.intellij.lang.ASTNode
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.util.PsiTreeUtil

/**
 * Creates PSI by parsing throwaway snippets, never by string surgery — so anything produced here
 * is guaranteed to be a well-formed node of the real grammar.
 */
object PascalElementFactory {

    fun isValidIdentifier(name: String): Boolean =
        name.isNotEmpty() && (name[0].isLetter() || name[0] == '_') &&
            name.all { it.isLetterOrDigit() || it == '_' }

    /** An IDENTIFIER leaf node carrying [name]. */
    fun createIdentifierNode(project: Project, name: String): ASTNode? {
        if (!isValidIdentifier(name)) return null
        val file = PsiFileFactory.getInstance(project)
            .createFileFromText("dummy.pas", PascalFileType, "var $name: Integer;")
        return PsiTreeUtil.collectElements(file) { it.node?.elementType == PascalTypes.IDENTIFIER }
            .firstOrNull()
            ?.node
    }
}
