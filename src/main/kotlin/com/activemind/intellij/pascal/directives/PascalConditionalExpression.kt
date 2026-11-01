package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.util.toPascalKey

/**
 * Evaluates the argument of `{$IF …}` / `{$ELSEIF …}` to a [PascalDefineState] (CLAUDE.md §20.4 phase 3).
 *
 * The grammar is the one the FPC RTL actually uses, found by surveying it: `defined(X)`, `undefined(X)`, a
 * bare symbol, `not`/`and`/`or`/`xor`, parentheses, `true`/`false`, and comparisons between numbers and
 * the numeric macros (`FPC_FULLVERSION >= 30000`). `declared(…)`, `sizeof(…)` and `option(…)` would need
 * the compiler's own symbol table or its switches, so they evaluate to UNKNOWN — and an UNKNOWN operand
 * then combines by Kleene's rules, so `declared(X) or defined(LINUX)` is still true on Linux.
 *
 * Anything this grammar cannot read is UNKNOWN as a whole, never false: a condition the plugin misreads
 * must not turn into a greyed-out, un-indexed branch. Pure text, no platform.
 */
object PascalConditionalExpression {

    fun evaluate(text: String, configuration: PascalConditionalConfiguration): PascalDefineState =
        try {
            val parser = Parser(tokenize(text), configuration)
            val value = parser.parseExpression()
            parser.expectEnd()
            value.asState(configuration)
        } catch (_: Unreadable) {
            PascalDefineState.UNKNOWN
        }

    // ---------------------------------------------------------------- tokens

    private sealed interface Token {
        data class Ident(val text: String) : Token
        data class Number(val value: Long) : Token
        data object Str : Token
        data class Symbol(val text: String) : Token
        data object End : Token
    }

    private class Unreadable : RuntimeException() {
        override fun fillInStackTrace(): Throwable = this
    }

    private fun tokenize(text: String): List<Token> {
        val tokens = mutableListOf<Token>()
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c.isWhitespace() -> i++
                c.isLetter() || c == '_' -> {
                    val start = i
                    while (i < text.length && (text[i].isLetterOrDigit() || text[i] == '_')) i++
                    tokens += Token.Ident(text.substring(start, i))
                }
                c.isDigit() -> {
                    val start = i
                    while (i < text.length && text[i].isDigit()) i++
                    tokens += Token.Number(text.substring(start, i).toLongOrNull() ?: throw Unreadable())
                }
                c == '$' -> {
                    val start = ++i
                    while (i < text.length && (text[i].isDigit() || text[i].lowercaseChar() in 'a'..'f')) i++
                    tokens += Token.Number(text.substring(start, i).toLongOrNull(16) ?: throw Unreadable())
                }
                c == '\'' -> {
                    val close = text.indexOf('\'', i + 1)
                    if (close < 0) throw Unreadable()
                    tokens += Token.Str
                    i = close + 1
                }
                c == '(' || c == ')' || c == '=' -> { tokens += Token.Symbol(c.toString()); i++ }
                c == '<' || c == '>' -> {
                    val two = text.substring(i, minOf(i + 2, text.length))
                    if (two == "<>" || two == "<=" || two == ">=") { tokens += Token.Symbol(two); i += 2 }
                    else { tokens += Token.Symbol(c.toString()); i++ }
                }
                else -> throw Unreadable()
            }
        }
        tokens += Token.End
        return tokens
    }

    // ---------------------------------------------------------------- values

    private sealed interface Value {
        data class Bool(val state: PascalDefineState) : Value
        data class Num(val value: Long) : Value
        /** A bare name: a symbol when read as a condition, a macro when compared. */
        data class Name(val name: String) : Value
        data object Unknown : Value

        fun asState(configuration: PascalConditionalConfiguration): PascalDefineState = when (this) {
            is Bool -> state
            is Name -> configuration.stateOf(name)
            is Num, Unknown -> PascalDefineState.UNKNOWN
        }

        fun asNumber(configuration: PascalConditionalConfiguration): Long? = when (this) {
            is Num -> value
            is Name -> configuration.numericValueOf(name)
            is Bool, Unknown -> null
        }
    }

    // ---------------------------------------------------------------- the parser

    private class Parser(private val tokens: List<Token>, private val configuration: PascalConditionalConfiguration) {
        private var position = 0

        private fun peek(): Token = tokens[position]

        private fun next(): Token = tokens[position++]

        private fun peekKeyword(vararg words: String): String? =
            (peek() as? Token.Ident)?.text?.toPascalKey()?.takeIf { it in words }

        private fun expectSymbol(text: String) {
            if ((next() as? Token.Symbol)?.text != text) throw Unreadable()
        }

        fun expectEnd() {
            if (peek() != Token.End) throw Unreadable()
        }

        fun parseExpression(): Value = parseOr()

        private fun parseOr(): Value {
            var left = parseXor()
            while (peekKeyword("or") != null) {
                next()
                val right = parseXor()
                left = Value.Bool(left.asState(configuration) or right.asState(configuration))
            }
            return left
        }

        private fun parseXor(): Value {
            var left = parseAnd()
            while (peekKeyword("xor") != null) {
                next()
                val right = parseAnd()
                left = Value.Bool(left.asState(configuration) xor right.asState(configuration))
            }
            return left
        }

        private fun parseAnd(): Value {
            var left = parseNot()
            while (peekKeyword("and") != null) {
                next()
                val right = parseNot()
                left = Value.Bool(left.asState(configuration) and right.asState(configuration))
            }
            return left
        }

        private fun parseNot(): Value {
            if (peekKeyword("not") != null) {
                next()
                return Value.Bool(!parseNot().asState(configuration))
            }
            return parseComparison()
        }

        private fun parseComparison(): Value {
            val left = parsePrimary()
            val operator = (peek() as? Token.Symbol)?.text?.takeIf { it in COMPARISONS } ?: return left
            next()
            val right = parsePrimary()
            val a = left.asNumber(configuration) ?: return Value.Unknown
            val b = right.asNumber(configuration) ?: return Value.Unknown
            val holds = when (operator) {
                "=" -> a == b
                "<>" -> a != b
                "<" -> a < b
                ">" -> a > b
                "<=" -> a <= b
                else -> a >= b
            }
            return Value.Bool(PascalDefineState.of(holds))
        }

        private fun parsePrimary(): Value = when (val token = next()) {
            is Token.Symbol -> {
                if (token.text != "(") throw Unreadable()
                val inner = parseExpression()
                expectSymbol(")")
                inner
            }
            is Token.Number -> Value.Num(token.value)
            is Token.Str -> Value.Unknown
            is Token.Ident -> when (token.text.toPascalKey()) {
                "true" -> Value.Bool(PascalDefineState.DEFINED)
                "false" -> Value.Bool(PascalDefineState.UNDEFINED)
                "defined" -> Value.Bool(configuration.stateOf(parseSingleArgument()))
                "undefined" -> Value.Bool(!configuration.stateOf(parseSingleArgument()))
                in UNKNOWABLE -> { skipArguments(); Value.Unknown }
                else -> Value.Name(token.text)
            }
            Token.End -> throw Unreadable()
        }

        private fun parseSingleArgument(): String {
            expectSymbol("(")
            val name = (next() as? Token.Ident)?.text ?: throw Unreadable()
            expectSymbol(")")
            return name
        }

        /** Skips a balanced `( … )` whose content the plugin does not try to read. */
        private fun skipArguments() {
            expectSymbol("(")
            var depth = 1
            while (depth > 0) {
                when (val token = next()) {
                    Token.End -> throw Unreadable()
                    is Token.Symbol -> when (token.text) {
                        "(" -> depth++
                        ")" -> depth--
                    }
                    else -> Unit
                }
            }
        }
    }

    private val COMPARISONS = setOf("=", "<>", "<", ">", "<=", ">=")

    /** Functions whose answer lives in the compiler, not in a list of symbols. */
    private val UNKNOWABLE = setOf("declared", "undeclared", "sizeof", "option", "high", "low", "ord")
}
