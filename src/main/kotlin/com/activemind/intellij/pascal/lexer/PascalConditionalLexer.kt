package com.activemind.intellij.pascal.lexer

import com.activemind.intellij.pascal.directives.PascalConditionalBranches
import com.activemind.intellij.pascal.directives.PascalConditionalConfiguration
import com.intellij.lexer.Lexer
import com.intellij.lexer.LexerBase
import com.intellij.openapi.util.TextRange
import com.intellij.psi.tree.IElementType

/**
 * The parser's lexer: the ordinary token stream, with every provably inactive conditional branch collapsed
 * into one [PascalInactiveCode.TOKEN] (ADR-0002).
 *
 * The ranges come from [PascalConditionalBranches.inactiveRangesIn] on the whole buffer — the same evaluator
 * the annotator and the stub builder use, under the same [configuration], so what the parser skips is exactly
 * what the editor greys out and the index leaves out. A range runs from the end of the directive that opens
 * the dead branch to the start of the one that closes it; both directives stay ordinary tokens, and so does
 * everything the evaluator cannot prove dead. Collapsing is a merge of whole tokens: a range boundary is
 * always a directive boundary, so no token straddles one.
 *
 * Only the parser gets this lexer. The highlighting lexer stays the plain [PascalLexerAdapter]: dead code keeps
 * its colours and its brace matching, and the inactive-branch annotator paints it grey on top.
 */
class PascalConditionalLexer(
    private val delegate: Lexer,
    private val configuration: PascalConditionalConfiguration,
) : LexerBase() {

    private var ranges: List<TextRange> = emptyList()
    private var rangeIndex = 0
    private var tokenType: IElementType? = null
    private var tokenStart = 0
    private var tokenEnd = 0

    /** True when the delegate already stands on the token after the current one (after a collapse). */
    private var delegateAhead = false

    override fun start(buffer: CharSequence, startOffset: Int, endOffset: Int, initialState: Int) {
        delegate.start(buffer, startOffset, endOffset, initialState)
        ranges = PascalConditionalBranches.inactiveRangesIn(buffer, configuration)
            .map { it.range }
            .sortedBy { it.startOffset }
        rangeIndex = 0
        delegateAhead = false
        locate()
    }

    override fun advance() {
        if (!delegateAhead) delegate.advance()
        locate()
    }

    private fun locate() {
        delegateAhead = false
        val type = delegate.tokenType
        if (type == null) {
            tokenType = null
            tokenStart = delegate.tokenStart
            tokenEnd = tokenStart
            return
        }
        val start = delegate.tokenStart
        while (rangeIndex < ranges.size && ranges[rangeIndex].endOffset <= start) rangeIndex++
        val range = ranges.getOrNull(rangeIndex)
        if (range == null || start < range.startOffset || delegate.tokenEnd > range.endOffset) {
            tokenType = type
            tokenStart = start
            tokenEnd = delegate.tokenEnd
            return
        }
        // Inside a dead range: swallow every token up to its end as one leaf.
        tokenType = PascalInactiveCode.TOKEN
        tokenStart = start
        var end = delegate.tokenEnd
        delegate.advance()
        while (delegate.tokenType != null && delegate.tokenEnd <= range.endOffset) {
            end = delegate.tokenEnd
            delegate.advance()
        }
        tokenEnd = end
        delegateAhead = true
    }

    override fun getState(): Int = delegate.state
    override fun getTokenType(): IElementType? = tokenType
    override fun getTokenStart(): Int = tokenStart
    override fun getTokenEnd(): Int = tokenEnd
    override fun getBufferSequence(): CharSequence = delegate.bufferSequence
    override fun getBufferEnd(): Int = delegate.bufferEnd
}
