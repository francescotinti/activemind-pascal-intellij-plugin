package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lexer.LexerBase
import com.intellij.psi.tree.IElementType

/**
 * A page as tokens: HTML, the delimiters, and inside a block the tokens of the Pascal lexer.
 *
 * It follows the server's translator (`psptranslate.pas`) to the letter where the two could disagree: a
 * block opens at `<%` and ends at the **first** `%>` in the text, whatever Pascal token that falls in —
 * the translator searches the text, so a `%>` inside a string or a comment ends the block there too.
 *
 * The server's page interpreter reads classic Pascal (it is written in Blaise and does not read Blaise's
 * dialect), so the blocks are lexed in the Free Pascal dialect whatever the project's compiler is.
 *
 * @param forParser the parser's view, which differs in two closing delimiters. The `%>` of
 *   `<%= expression %>` is a `;`: the translator writes `Write(expression);` for such a block, the grammar
 *   already takes an expression as a statement, so the only thing missing between two of them is the
 *   separator. The `%>` of `<%! declarations %>` is [DECLARATIONS_END].
 */
class PspLexer(private val forParser: Boolean) : LexerBase() {

    private val pascal = PascalLexerAdapter(PascalDialect.FREE_PASCAL)
    private var buffer: CharSequence = ""
    private var bufferEnd = 0
    private var position = 0

    /** The block the current token is in: [OUTSIDE] for HTML and for an opening delimiter. */
    private var kind = OUTSIDE
    private var kindAfter = OUTSIDE
    private var close = 0

    private var type: IElementType? = null
    private var start = 0
    private var end = 0
    private var stateAtToken = 0

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        this.buffer = buffer
        bufferEnd = endOffset
        position = startOffset
        kind = initialState and KIND_MASK
        if (kind != OUTSIDE) enterBlock(initialState shr KIND_BITS)
        locate()
    }

    private fun enterBlock(pascalState: Int) {
        close = closeFrom(position)
        pascal.start(buffer, position, close, pascalState)
    }

    private fun closeFrom(from: Int): Int {
        var index = from
        while (index + 1 < bufferEnd) {
            if (buffer[index] == '%' && buffer[index + 1] == '>') return index
            index++
        }
        return bufferEnd
    }

    private fun openFrom(from: Int): Int {
        var index = from
        while (index + 1 < bufferEnd) {
            if (buffer[index] == '<' && buffer[index + 1] == '%') return index
            index++
        }
        return bufferEnd
    }

    private fun locate() {
        if (kind == OUTSIDE) {
            stateAtToken = OUTSIDE
            if (position >= bufferEnd) {
                type = null
                return
            }
            start = position
            if (openFrom(position) == position) {
                val mark = if (position + 2 < bufferEnd) buffer[position + 2] else ' '
                kindAfter = when (mark) {
                    '=' -> EXPRESSION
                    '!' -> DECLARATIONS
                    else -> CODE
                }
                end = position + if (kindAfter == CODE) 2 else 3
                type = when (kindAfter) {
                    EXPRESSION -> PspTokenTypes.EXPR_OPEN
                    DECLARATIONS -> PspTokenTypes.DECL_OPEN
                    else -> PspTokenTypes.OPEN
                }
            } else {
                kindAfter = OUTSIDE
                end = openFrom(position)
                type = PspTokenTypes.HTML
            }
            return
        }
        val pascalType = pascal.tokenType
        when {
            pascalType != null -> {
                type = pascalType
                start = pascal.tokenStart
                end = pascal.tokenEnd
                stateAtToken = kind or (pascal.state shl KIND_BITS)
                kindAfter = kind
            }
            close < bufferEnd -> {
                type = when {
                    kind == EXPRESSION -> if (forParser) PascalTypes.SEMI else PspTokenTypes.EXPR_CLOSE
                    kind == DECLARATIONS && forParser -> DECLARATIONS_END
                    else -> PspTokenTypes.CLOSE
                }
                start = close
                end = close + 2
                stateAtToken = kind
                kindAfter = OUTSIDE
            }
            else -> {
                // An unclosed block: the code ran to the end of the page.
                kind = OUTSIDE
                position = bufferEnd
                stateAtToken = OUTSIDE
                type = null
            }
        }
    }

    override fun advance() {
        if (type == null) return
        position = end
        when {
            kind == OUTSIDE -> if (kindAfter != OUTSIDE) {
                kind = kindAfter
                enterBlock(0)
            }
            kindAfter == OUTSIDE -> kind = OUTSIDE
            else -> pascal.advance()
        }
        locate()
    }

    override fun getState(): Int = stateAtToken
    override fun getTokenType(): IElementType? = type
    override fun getTokenStart(): Int = start
    override fun getTokenEnd(): Int = end
    override fun getBufferSequence(): CharSequence = buffer
    override fun getBufferEnd(): Int = bufferEnd

    companion object {
        /**
         * What the parser is given where a `<%! %>` block ends: the token of the word `implementation`.
         * Every recovery predicate of the grammar's declarations (`declarationRecover`, `memberRecover`)
         * skips tokens until one of a fixed set, and a page's first statement is not in it — `var I:
         * Integer; %><% for I := …` lost its `for`. This one is in every such set, a page has no use for
         * the word itself, and the page's root steps over it (`PspFileElementType`).
         */
        val DECLARATIONS_END: IElementType = PascalTypes.IMPLEMENTATION

        private const val OUTSIDE = 0
        private const val CODE = 1
        private const val DECLARATIONS = 2
        private const val EXPRESSION = 3
        private const val KIND_BITS = 2
        private const val KIND_MASK = 3
    }
}
