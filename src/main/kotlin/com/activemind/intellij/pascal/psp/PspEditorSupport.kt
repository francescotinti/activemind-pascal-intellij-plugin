package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.editor.highlighting.PascalSyntaxHighlighter
import com.activemind.intellij.pascal.lang.PascalDialect
import com.intellij.formatting.Block
import com.intellij.formatting.FormattingContext
import com.intellij.formatting.FormattingModel
import com.intellij.formatting.FormattingModelBuilder
import com.intellij.formatting.FormattingModelProvider
import com.intellij.formatting.Indent
import com.intellij.formatting.Spacing
import com.intellij.lang.ASTNode
import com.intellij.lang.html.HTMLLanguage
import com.intellij.lexer.Lexer
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.colors.EditorColorsScheme
import com.intellij.openapi.editor.colors.TextAttributesKey
import com.intellij.openapi.editor.ex.util.LayerDescriptor
import com.intellij.openapi.editor.ex.util.LayeredLexerEditorHighlighter
import com.intellij.openapi.editor.highlighter.EditorHighlighter
import com.intellij.openapi.fileTypes.EditorHighlighterProvider
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.fileTypes.SyntaxHighlighterBase
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.formatter.common.AbstractBlock
import com.intellij.psi.tree.IElementType

/** Pascal's colours inside the blocks, the template colour on the delimiters; the HTML is a layer of its own. */
class PspSyntaxHighlighter : SyntaxHighlighterBase() {

    private val pascal = PascalSyntaxHighlighter(PascalDialect.FREE_PASCAL)

    override fun getHighlightingLexer(): Lexer = PspLexer(forParser = false)

    override fun getTokenHighlights(tokenType: IElementType): Array<TextAttributesKey> = when {
        PspTokenTypes.DELIMITERS.contains(tokenType) -> DELIMITER_KEYS
        tokenType === PspTokenTypes.HTML -> TextAttributesKey.EMPTY_ARRAY
        else -> pascal.getTokenHighlights(tokenType)
    }

    private companion object {
        val DELIMITER: TextAttributesKey =
            TextAttributesKey.createTextAttributesKey("PSP_DELIMITER", DefaultLanguageHighlighterColors.TEMPLATE_LANGUAGE_COLOR)
        val DELIMITER_KEYS: Array<TextAttributesKey> = arrayOf(DELIMITER)
    }
}

class PspSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter = PspSyntaxHighlighter()
}

/** The editor's lexer highlighting: the page's own tokens, with every stretch of HTML handed to HTML's highlighter. */
class PspEditorHighlighterProvider : EditorHighlighterProvider {
    override fun getEditorHighlighter(project: Project?, fileType: FileType, virtualFile: VirtualFile?, colors: EditorColorsScheme): EditorHighlighter {
        val highlighter = LayeredLexerEditorHighlighter(PspSyntaxHighlighter(), colors)
        val html = SyntaxHighlighterFactory.getSyntaxHighlighter(HTMLLanguage.INSTANCE, project, virtualFile)
        if (html != null) highlighter.registerLayer(PspTokenTypes.HTML, LayerDescriptor(html, ""))
        return highlighter
    }
}

/**
 * Reformat leaves a page as it is. A dialect inherits its base language's formatter, and Pascal's would
 * lay out the statements of a page as if the HTML between them were blank space; formatting two
 * interleaved languages is a feature of its own, not delivered.
 */
class PspFormattingModelBuilder : FormattingModelBuilder {

    override fun createModel(formattingContext: FormattingContext): FormattingModel =
        FormattingModelProvider.createFormattingModelForPsiFile(
            formattingContext.containingFile,
            WholePage(formattingContext.containingFile.node),
            formattingContext.codeStyleSettings,
        )

    private class WholePage(node: ASTNode) : AbstractBlock(node, null, null) {
        override fun buildChildren(): List<Block> = emptyList()
        override fun getSpacing(child1: Block?, child2: Block): Spacing? = null
        override fun getIndent(): Indent = Indent.getNoneIndent()
        override fun isLeaf(): Boolean = true
    }
}
