package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.lexer.PascalLexerAdapter
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiFile
import com.intellij.psi.TokenType

/** Why a branch is inactive: what the annotator says, and what a reader of the indices could be told. */
sealed interface PascalInactiveReason {
    data class SymbolUndefined(val symbol: String) : PascalInactiveReason
    data class SymbolDefined(val symbol: String) : PascalInactiveReason
    data class ConditionFalse(val expression: String) : PascalInactiveReason
    data object EarlierBranchTaken : PascalInactiveReason
    /** Blaise: an `{$ELSE}` no conditional opened; the compiler skips from it to the next `{$ENDIF}`. */
    data object ElseWithoutOpener : PascalInactiveReason
}

/** A stretch of source that a conditional directive excludes, given the configuration. */
data class PascalInactiveBranch(val range: TextRange, val reason: PascalInactiveReason)

/** A compiler directive found by lexing, with where it sits in the text. */
data class PascalDirectiveToken(
    val startOffset: Int,
    val endOffset: Int,
    val directive: PascalDirective,
    /** Written `{$…}` rather than `(*$…*)`: the second is a comment to Blaise. */
    val braces: Boolean = true,
)

/**
 * Evaluates the conditional directives of a file against a [PascalConditionalConfiguration] and reports
 * the ranges that are provably inactive (CLAUDE.md §20.4).
 *
 * **Nothing is removed from the PSI.** §20.4 is explicit that an inactive branch stays parsed and stays
 * editable; this only reports which ranges are inactive, for the annotator to grey out and, from 1.28.0,
 * for the stub builder to leave out of the indices.
 *
 * Works on **text**, by lexing: the stub builder runs on a file whose PSI is a throwaway copy, the
 * annotator runs on every highlighting pass, and walking the whole tree for a handful of comment leaves
 * (what 1.25.0 did) allocated a list of every element in the file each time. The lexer already knows a
 * directive from a comment and from an apostrophe inside a string; a regular expression would not
 * (Appendix E).
 *
 * Three-valued: a condition is DEFINED, UNDEFINED or UNKNOWN ([PascalDefineState]), and only an UNDEFINED
 * branch is reported. Every conditional opens a frame — `{$IF}`, `{$IFOPT}` and `{$ELSEIF}` included, which
 * before 1.26.0 opened none and so let their `{$ENDIF}` close the *enclosing* `{$IFDEF}`. A `{$DEFINE}` is
 * honoured only when every open frame is DEFINED; under an UNDEFINED frame it is dead code, under an
 * UNKNOWN frame the symbol becomes unknown itself. `{$MODE X}` defines `FPC_X` and undefines the other mode
 * symbols, as the compiler does.
 */
object PascalConditionalBranches {

    fun inactiveRangesIn(file: PsiFile, configuration: PascalConditionalConfiguration): List<PascalInactiveBranch> =
        inactiveRangesIn(file.text, configuration)

    fun inactiveRangesIn(text: CharSequence, configuration: PascalConditionalConfiguration): List<PascalInactiveBranch> {
        val directives = directivesIn(text)
        if (directives.isEmpty()) return emptyList()
        return Evaluation(configuration).run(directives)
    }

    /** Every compiler directive of [text] in source order, found by lexing rather than by walking a tree. */
    fun directivesIn(text: CharSequence): List<PascalDirectiveToken> {
        val lexer = PascalLexerAdapter()
        lexer.start(text)
        val found = mutableListOf<PascalDirectiveToken>()
        while (lexer.tokenType != null) {
            if (lexer.tokenType == PascalTypes.COMPILER_DIRECTIVE) {
                PascalDirective.parse(text.subSequence(lexer.tokenStart, lexer.tokenEnd).toString())
                    ?.let { found += PascalDirectiveToken(lexer.tokenStart, lexer.tokenEnd, it, braces = text[lexer.tokenStart] == '{') }
            }
            lexer.advance()
        }
        return found
    }

    /** The symbols a `{$MODE}` chooses between; one is defined, the others undefined. */
    private val MODE_SYMBOLS = PascalPredefinedSymbols.MODE_SYMBOLS

    /**
     * Whether [text] is a whole compilation unit — its first token past comments and directives is `unit`,
     * `program` or `library` — as opposed to an include fragment. Decides the strict/lenient reading
     * (`PascalDefinesSettings`): a fragment does not know the defines of the file that includes it.
     */
    fun declaresUnitOrProgram(text: CharSequence): Boolean {
        val lexer = PascalLexerAdapter()
        lexer.start(text)
        while (lexer.tokenType != null) {
            val type = lexer.tokenType
            if (type !in TRIVIA) return type == PascalTypes.UNIT || type == PascalTypes.PROGRAM || type == PascalTypes.LIBRARY
            lexer.advance()
        }
        return false
    }

    private val TRIVIA = setOf(
        TokenType.WHITE_SPACE, TokenType.BAD_CHARACTER,
        PascalTypes.LINE_COMMENT, PascalTypes.BLOCK_COMMENT, PascalTypes.COMPILER_DIRECTIVE,
    )

    private class Frame(
        var branchStart: Int,
        var current: PascalDefineState,
        var reason: PascalInactiveReason,
        /** Some branch of this frame so far was DEFINED: every later one is dead. */
        var anyTaken: Boolean,
        /** Some branch of this frame so far was UNKNOWN: a later one cannot be proven taken. */
        var anyUnknown: Boolean,
        /** An enclosing branch is UNDEFINED and already reported; this frame's ranges would be inside it. */
        val coveredByDeadOuter: Boolean,
    )

    private class Evaluation(private var configuration: PascalConditionalConfiguration) {
        private val stack = ArrayDeque<Frame>()
        private val inactive = mutableListOf<PascalInactiveBranch>()

        fun run(directives: List<PascalDirectiveToken>): List<PascalInactiveBranch> {
            directives.forEach { token ->
                val argument = token.directive.argument.trim()
                if (configuration.symbolConditionalsOnly) {
                    // Not one of the six: no frame opens, none closes, nothing is defined (BlaiseDirectives).
                    if (!BlaiseDirectives.reads(token)) return@forEach
                    if (token.directive.kind == PascalDirectiveKind.ELSE_BRANCH && stack.isEmpty()) {
                        open(token, PascalDefineState.UNDEFINED, PascalInactiveReason.ElseWithoutOpener)
                        return@forEach
                    }
                }
                when (token.directive.kind) {
                    PascalDirectiveKind.DEFINE -> redefine(listOf(symbolOf(argument))) { it.withDefined(symbolOf(argument)) }
                    PascalDirectiveKind.UNDEFINE -> redefine(listOf(symbolOf(argument))) { it.withUndefined(symbolOf(argument)) }
                    PascalDirectiveKind.MODE -> {
                        val chosen = "FPC_" + symbolOf(argument).uppercase()
                        redefine(MODE_SYMBOLS + chosen) { configuration ->
                            MODE_SYMBOLS.fold(configuration) { c, mode -> c.withUndefined(mode) }.withDefined(chosen)
                        }
                    }

                    PascalDirectiveKind.IF_DEFINED -> {
                        val symbol = symbolOf(argument)
                        open(token, configuration.stateOf(symbol), PascalInactiveReason.SymbolUndefined(symbol))
                    }
                    PascalDirectiveKind.IF_NOT_DEFINED -> {
                        val symbol = symbolOf(argument)
                        open(token, !configuration.stateOf(symbol), PascalInactiveReason.SymbolDefined(symbol))
                    }
                    PascalDirectiveKind.IF_EXPRESSION ->
                        open(token, PascalConditionalExpression.evaluate(argument, configuration), PascalInactiveReason.ConditionFalse(argument))
                    // An option switch (`{$IFOPT H+}`) depends on compiler state the plugin does not track.
                    PascalDirectiveKind.IF_OPTION ->
                        open(token, PascalDefineState.UNKNOWN, PascalInactiveReason.ConditionFalse(argument))

                    PascalDirectiveKind.ELSE_IF ->
                        switchBranch(token, PascalConditionalExpression.evaluate(argument, configuration), PascalInactiveReason.ConditionFalse(argument))
                    PascalDirectiveKind.ELSE_BRANCH ->
                        switchBranch(token, PascalDefineState.DEFINED, PascalInactiveReason.EarlierBranchTaken)

                    PascalDirectiveKind.END_IF -> {
                        val frame = stack.removeLastOrNull() ?: return@forEach
                        closeBranch(frame, token.startOffset)
                    }

                    PascalDirectiveKind.INCLUDE, PascalDirectiveKind.OTHER -> Unit
                }
            }
            return inactive
        }

        /** `{$IFDEF X}`'s symbol is the first identifier of the argument; whatever follows is noise. */
        private fun symbolOf(argument: String): String = argument.takeWhile { it.isLetterOrDigit() || it == '_' }

        private fun open(token: PascalDirectiveToken, state: PascalDefineState, reason: PascalInactiveReason) {
            stack.addLast(
                Frame(
                    branchStart = token.endOffset,
                    current = state,
                    reason = reason,
                    anyTaken = state == PascalDefineState.DEFINED,
                    anyUnknown = state == PascalDefineState.UNKNOWN,
                    coveredByDeadOuter = stack.any { it.coveredByDeadOuter || it.current == PascalDefineState.UNDEFINED },
                )
            )
        }

        /**
         * `{$ELSE}` / `{$ELSEIF}`: the branch so far ends, another begins in the same frame. It is taken only
         * when no earlier branch was, and when its own condition holds; an earlier UNKNOWN branch makes a
         * later DEFINED one unknowable, but a later UNDEFINED one is dead regardless.
         */
        private fun switchBranch(token: PascalDirectiveToken, condition: PascalDefineState, reason: PascalInactiveReason) {
            val frame = stack.lastOrNull() ?: return
            closeBranch(frame, token.startOffset)
            val next = when {
                frame.anyTaken -> PascalDefineState.UNDEFINED
                condition == PascalDefineState.UNDEFINED -> PascalDefineState.UNDEFINED
                frame.anyUnknown -> PascalDefineState.UNKNOWN
                else -> condition
            }
            frame.branchStart = token.endOffset
            frame.current = next
            frame.reason = if (frame.anyTaken) PascalInactiveReason.EarlierBranchTaken else reason
            frame.anyTaken = frame.anyTaken || next == PascalDefineState.DEFINED
            frame.anyUnknown = frame.anyUnknown || next == PascalDefineState.UNKNOWN
        }

        private fun closeBranch(frame: Frame, endOffset: Int) {
            if (frame.current != PascalDefineState.UNDEFINED || frame.coveredByDeadOuter) return
            if (endOffset <= frame.branchStart) return
            inactive += PascalInactiveBranch(TextRange(frame.branchStart, endOffset), frame.reason)
        }

        /**
         * A `{$DEFINE}`/`{$UNDEF}`/`{$MODE}` counts only where the compiler would read it: under frames that
         * are all DEFINED. Under a dead frame it is dead text. Under an UNKNOWN frame the plugin cannot say
         * whether it ran, so the symbol it names becomes unknown rather than being guessed either way.
         */
        private fun redefine(
            touched: List<String>,
            change: (PascalConditionalConfiguration) -> PascalConditionalConfiguration,
        ) {
            when {
                stack.all { it.current == PascalDefineState.DEFINED } -> configuration = change(configuration)
                stack.any { it.current == PascalDefineState.UNDEFINED } -> Unit
                else -> configuration = touched.fold(configuration) { c, symbol -> c.withUnknown(symbol) }
            }
        }
    }
}
