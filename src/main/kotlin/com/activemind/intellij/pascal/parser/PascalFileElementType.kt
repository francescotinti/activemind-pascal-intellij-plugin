package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.lexer.PascalConditionalLexer
import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.intellij.lang.ASTNode
import com.intellij.lang.LanguageParserDefinitions
import com.intellij.lang.PsiBuilderFactory
import com.intellij.psi.PsiElement
import com.intellij.psi.tree.IFileElementType

/**
 * The file node type, parsing through [PascalConditionalLexer] (ADR-0002).
 *
 * The platform's default `doParseContents` asks the parser definition for a lexer, which knows the project
 * and nothing else. The conditional configuration is a property of the *file* — strict for a unit of the
 * project, lenient for a library file or a fragment (`PascalDefinesSettings.configurationFor`) — so the
 * lexer has to be built here, where the file is known. Everything else is what the default does: the same
 * builder factory, the same parser. The configuration is read from the view provider's contents, never from
 * `file.text`, which would parse the file to parse the file.
 */
class PascalFileElementType : IFileElementType(PascalLanguage) {

    override fun doParseContents(chameleon: ASTNode, psi: PsiElement): ASTNode? {
        val project = psi.project
        val configuration = PascalDefinesSettings.getInstance(project).configurationFor(psi.containingFile)
        val lexer = PascalConditionalLexer(PascalLexerAdapter(), configuration)
        val builder = PsiBuilderFactory.getInstance().createBuilder(project, chameleon, lexer, language, chameleon.chars)
        val parser = LanguageParserDefinitions.INSTANCE.forLanguage(language).createParser(project)
        return parser.parse(this, builder).firstChildNode
    }
}
