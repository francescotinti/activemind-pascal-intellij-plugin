package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.lexer.PascalConditionalLexer
import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.lang.ASTNode
import com.intellij.lang.LanguageParserDefinitions
import com.intellij.lang.PsiBuilder
import com.intellij.lang.PsiBuilderFactory
import com.intellij.lang.PsiParser
import com.intellij.lang.parser.GeneratedParserUtilBase
import com.intellij.psi.PsiElement
import com.intellij.psi.tree.IFileElementType

/**
 * The file node type, parsing through [PascalConditionalLexer] (ADR-0002).
 *
 * The platform's default `doParseContents` asks the parser definition for a lexer, which knows the project
 * and nothing else. The conditional configuration is a property of the *file* — strict for a unit of the
 * project, lenient for a library file or a fragment (`PascalDefinesSettings.configurationFor`) — so the
 * lexer has to be built here, where the file is known. So is the dialect (ADR-0005). Everything else is what the default does: the same
 * builder factory, the same parser. The configuration is read from the view provider's contents, never from
 * `file.text`, which would parse the file to parse the file.
 */
class PascalFileElementType : IFileElementType(PascalLanguage) {

    override fun doParseContents(chameleon: ASTNode, psi: PsiElement): ASTNode? {
        val project = psi.project
        val settings = PascalDefinesSettings.getInstance(project)
        val configuration = settings.configurationFor(psi.containingFile)
        // The dialect goes to both halves (ADR-0005): the lexer for the tokens only Blaise has, the builder
        // for the rules of `Pascal.bnf` that `<<blaiseDialect>>` guards.
        val dialect = settings.dialect()
        val lexer = PascalConditionalLexer(PascalLexerAdapter(dialect), configuration)
        val builder = PsiBuilderFactory.getInstance().createBuilder(project, chameleon, lexer, language, chameleon.chars)
        PascalParserUtil.setDialect(builder, dialect)
        val parser = LanguageParserDefinitions.INSTANCE.forLanguage(language).createParser(project)
        if ((psi.containingFile as? PascalFile)?.isDebuggerFragment == true) return parseExpression(builder, parser)
        return parser.parse(this, builder).firstChildNode
    }

    /**
     * A debugger fragment is one expression (1.43.0). The grammar's roots are files — `N + 1` at file level is
     * "<statement> expected" with its tokens loose under the error — so the fragment takes the public `expr`
     * rule as its root, through the generated parser's own entry steps (`adapt_builder_`, the collapsed
     * root section) exactly as `parseLight` does them; what follows the expression is one error element.
     * No grammar change, no `extraRoot`, no new stub version.
     */
    private fun parseExpression(builder: PsiBuilder, parser: PsiParser): ASTNode? {
        val adapted = GeneratedParserUtilBase.adapt_builder_(this, builder, parser, PascalParser.EXTENDS_SETS_)
        val root = GeneratedParserUtilBase.enter_section_(adapted, 0, GeneratedParserUtilBase._COLLAPSE_, null)
        val parsed = PascalParser.expr(adapted, 0)
        if (!adapted.eof()) {
            val trailing = adapted.mark()
            while (!adapted.eof()) adapted.advanceLexer()
            trailing.error(PascalBundle.message("parser.fragment.trailing"))
        }
        GeneratedParserUtilBase.exit_section_(adapted, 0, root, this, parsed, true, GeneratedParserUtilBase.TRUE_CONDITION)
        return adapted.treeBuilt.firstChildNode
    }
}
