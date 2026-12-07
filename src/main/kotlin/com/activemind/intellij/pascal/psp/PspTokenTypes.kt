package com.activemind.intellij.pascal.psp

import com.intellij.psi.TokenType
import com.intellij.psi.templateLanguages.TemplateDataElementType
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.OuterLanguageElementType
import com.intellij.psi.tree.TokenSet

/** What a page has besides Pascal tokens: the HTML and the delimiters of its three kinds of block. */
object PspTokenTypes {
    val HTML: IElementType = IElementType("PSP_HTML", PspLanguage)
    val OPEN: IElementType = IElementType("PSP_OPEN", PspLanguage)
    val EXPR_OPEN: IElementType = IElementType("PSP_EXPR_OPEN", PspLanguage)
    val DECL_OPEN: IElementType = IElementType("PSP_DECL_OPEN", PspLanguage)
    val CLOSE: IElementType = IElementType("PSP_CLOSE", PspLanguage)

    /** The `%>` of `<%= … %>` as the highlighter sees it; the parser is given a `;` in its place. */
    val EXPR_CLOSE: IElementType = IElementType("PSP_EXPR_CLOSE", PspLanguage)

    val DELIMITERS: TokenSet = TokenSet.create(OPEN, EXPR_OPEN, DECL_OPEN, CLOSE, EXPR_CLOSE)

    /**
     * What the Pascal parser steps over. The delimiters too: a statement runs across blocks
     * (`<% for … do begin %> … <% end; %>`), so to the parser a block boundary is nothing.
     */
    val SKIPPED: TokenSet = TokenSet.create(TokenType.WHITE_SPACE, HTML, OPEN, EXPR_OPEN, DECL_OPEN, CLOSE, EXPR_CLOSE)

    /** In the HTML tree, everything that is not HTML. */
    val OUTER: IElementType = OuterLanguageElementType("PSP_OUTER", PspLanguage)

    /** The content of the HTML tree: the [HTML] tokens joined, the rest put back as [OUTER] elements. */
    val HTML_DATA: IElementType = TemplateDataElementType("PSP_HTML_DATA", PspLanguage, HTML, OUTER)
}
