package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.parser.PascalParser
import com.activemind.intellij.pascal.parser.PascalParserUtil
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lang.ASTNode
import com.intellij.lang.ParserDefinition
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiBuilderFactory
import com.intellij.lang.PsiParser
import com.intellij.lang.parser.GeneratedParserUtilBase
import com.intellij.lexer.Lexer
import com.intellij.openapi.project.Project
import com.intellij.psi.FileViewProvider
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.tree.IFileElementType
import com.intellij.psi.tree.TokenSet

/** The Pascal tree of a page: a [PascalFile] under [PspLanguage]. */
class PspFile(viewProvider: FileViewProvider) : PascalFile(viewProvider, PspLanguage) {
    override fun getFileType(): com.intellij.openapi.fileTypes.FileType = PspFileType
    override fun toString(): String = "Pascal Server Page"

    /** The compiler of a page is the server's page interpreter, whatever the project compiles its units with. */
    override val ownCompiler: com.activemind.intellij.pascal.resolve.PascalFileCompiler
        get() = PspScriptCompiler
}

class PspParserDefinition : ParserDefinition {

    /** The page as it is written. This is the lexer the HTML tree is cut with, so `%>` is never a `;` here. */
    override fun createLexer(project: Project?): Lexer = PspLexer(forParser = false)

    override fun createParser(project: Project?): PsiParser = PascalParser()

    override fun getFileNodeType(): IFileElementType = FILE

    override fun getWhitespaceTokens(): TokenSet = PspTokenTypes.SKIPPED

    override fun getCommentTokens(): TokenSet = PascalTokenSets.COMMENTS

    override fun getStringLiteralElements(): TokenSet = PascalTokenSets.STRINGS

    override fun createElement(node: ASTNode): PsiElement = PascalTypes.Factory.createElement(node)

    override fun createFile(viewProvider: FileViewProvider): PsiFile = PspFile(viewProvider)

    companion object {
        val FILE: IFileElementType = PspFileElementType()
    }
}

/**
 * The root of a page: declarations and statements in the order they are written, as children of the file.
 *
 * The server moves every `<%! %>` block before the `begin` of the one script and puts everything else
 * inside it. The editor does not move text: it reads a declaration where a declaration starts and a
 * statement list everywhere else, which gives the same names the same scope — the file — wherever on the
 * page they are declared. The grammar's own rules do the reading (`declaration`, `statementList`), entered
 * the way `PascalFileElementType` enters `expr` for a debugger fragment: no rule of `Pascal.bnf` knows
 * about pages, so no Pascal file parses differently and the stub version does not move.
 *
 * Known limits: a statement written in a `<%! %>` block is accepted here and refused by the server; a
 * `<%! %>` block in the middle of a statement that spans blocks is accepted by the server and an error here.
 */
class PspFileElementType : IFileElementType("PSP_FILE", PspLanguage) {

    override fun doParseContents(chameleon: ASTNode, psi: PsiElement): ASTNode? {
        val project = psi.project
        val builder = PsiBuilderFactory.getInstance().createBuilder(project, chameleon, PspLexer(forParser = true), language, chameleon.chars)
        PascalParserUtil.setDialect(builder, PascalDialect.FREE_PASCAL)
        val adapted = GeneratedParserUtilBase.adapt_builder_(this, builder, PascalParser(), PascalParser.EXTENDS_SETS_)
        val root = GeneratedParserUtilBase.enter_section_(adapted, 0, GeneratedParserUtilBase._COLLAPSE_, null)
        while (!adapted.eof()) {
            val before = adapted.rawTokenIndex()
            if (adapted.tokenType === PspLexer.DECLARATIONS_END && adapted.tokenText == "%>") {
                adapted.advanceLexer()
                continue
            }
            if (adapted.tokenType in DECLARATION_STARTS) {
                PascalParser.declaration(adapted, 1)
            } else {
                PascalParser.statementList(adapted, 1)
                if (adapted.tokenType === PascalTypes.SEMI) adapted.advanceLexer()
            }
            if (adapted.rawTokenIndex() == before) skipOne(adapted)
        }
        GeneratedParserUtilBase.exit_section_(adapted, 0, root, this, true, true, GeneratedParserUtilBase.TRUE_CONDITION)
        return adapted.treeBuilt.firstChildNode
    }

    /** A token no rule takes — an `end` with no `begin` on the page — is one error, and the page goes on. */
    private fun skipOne(builder: PsiBuilder) {
        val mark = builder.mark()
        val text = builder.tokenText
        builder.advanceLexer()
        mark.error(com.activemind.intellij.pascal.PascalBundle.message("parser.psp.unexpected", text.orEmpty()))
    }

    private companion object {
        val DECLARATION_STARTS: TokenSet = TokenSet.create(
            PascalTypes.VAR, PascalTypes.TYPE, PascalTypes.CONST, PascalTypes.PROCEDURE, PascalTypes.FUNCTION, PascalTypes.LABEL,
            // The body of a constructor of a class the page declares (1.52.0); a destructor, so that it is named as refused.
            PascalTypes.CONSTRUCTOR, PascalTypes.DESTRUCTOR,
        )
    }
}
