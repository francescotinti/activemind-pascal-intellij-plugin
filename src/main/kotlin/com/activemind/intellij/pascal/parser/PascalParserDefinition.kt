package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lang.ASTNode
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiParser
import com.intellij.lexer.Lexer
import com.intellij.openapi.project.Project
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet

class PascalParserDefinition : ParserDefinition {

    /** Not the lexer files are parsed with — that is `PascalFileElementType`'s — but in the same dialect. */
    override fun createLexer(project: Project?): Lexer = PascalLexerAdapter(
        project?.let { com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(it).dialect() }
            ?: com.activemind.intellij.pascal.lang.PascalDialect.FREE_PASCAL,
    )

    override fun createParser(project: Project?): PsiParser = PascalParser()

    override fun getFileNodeType(): IFileElementType = FILE

    override fun getCommentTokens(): TokenSet = PascalTokenSets.COMMENTS

    override fun getStringLiteralElements(): TokenSet = PascalTokenSets.STRINGS

    override fun createElement(node: ASTNode): PsiElement = PascalTypes.Factory.createElement(node)

    override fun createFile(viewProvider: FileViewProvider): PsiFile = PascalFile(viewProvider)

    companion object {
        val FILE: IFileElementType = PascalFileElementType()
    }
}
