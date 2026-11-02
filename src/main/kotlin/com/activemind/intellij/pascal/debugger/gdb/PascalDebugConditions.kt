package com.activemind.intellij.pascal.debugger.gdb

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

/**
 * Breakpoint conditions the plugin evaluates itself (1.41.0).
 *
 * GDB evaluates Pascal conditions — `=`, `<>`, `and`, `or`, `not`, parentheses — but cannot compare an fpc
 * string with a literal: `'ab'` is "Unmatched single quote", `"ab"` wants `malloc` or is an "Invalid cast",
 * and a condition that fails at run time makes GDB stop regardless. So a condition with a string literal
 * stays unconditional on GDB's side and is decided here on every hit: the grammar below is split on the
 * boolean operators, a comparison with a literal on one side is answered by evaluating the other side and
 * comparing the text GDB prints (`0x… 'Rossi\000'` → `Rossi`), and every other fragment is handed to GDB
 * whole and read as `true`/`false`. No PSI here: properties were rewritten before, on the whole text.
 */
object PascalDebugConditions {

    data class Verdict(val holds: Boolean, val error: String?)

    private val STRING_LITERAL = Regex("""'(?:[^']|'')*'""")

    /** A string literal of two characters or more, or the empty one: GDB cannot compare it with an fpc string. */
    fun needsPluginSide(condition: String): Boolean =
        STRING_LITERAL.findAll(condition).any { it.value.length != 3 }

    /** Decides [condition] with [evaluate], which turns a GDB expression into the text of its value. */
    fun evaluate(condition: String, evaluate: (String) -> CompletableFuture<String>): CompletableFuture<Verdict> =
        evaluateNode(condition.trim(), evaluate)

    private fun evaluateNode(text: String, evaluate: (String) -> CompletableFuture<String>): CompletableFuture<Verdict> {
        val trimmed = text.trim()
        if (trimmed.isEmpty()) return CompletableFuture.completedFuture(Verdict(true, null))

        splitTopLevel(trimmed, "or")?.let { parts ->
            return anyOf(parts, evaluate)
        }
        splitTopLevel(trimmed, "and")?.let { parts ->
            return allOf(parts, evaluate)
        }
        leadingWord(trimmed, "not")?.let { rest ->
            return evaluateNode(rest, evaluate).thenApply { Verdict(!it.holds, it.error) }
        }
        if (isWrappedInParentheses(trimmed)) {
            return evaluateNode(trimmed.substring(1, trimmed.length - 1), evaluate)
        }
        stringComparison(trimmed)?.let { (expression, literal, equal) ->
            return evaluate(expression).handle { value, error ->
                if (error != null) Verdict(false, messageOf(error))
                else {
                    val text = PascalGdbValues.cleanString(value.trim()) ?: value.trim().removeSurrounding("'")
                    Verdict((text == literal) == equal, null)
                }
            }
        }
        return evaluate(trimmed).handle { value, error ->
            if (error != null) Verdict(false, messageOf(error)) else truthOf(value.trim())
        }
    }

    private fun anyOf(parts: List<String>, evaluate: (String) -> CompletableFuture<String>): CompletableFuture<Verdict> {
        var chain = CompletableFuture.completedFuture(Verdict(false, null))
        for (part in parts) {
            chain = chain.thenCompose { sofar ->
                if (sofar.holds) CompletableFuture.completedFuture(sofar)
                else evaluateNode(part, evaluate).thenApply { Verdict(it.holds, it.error ?: sofar.error) }
            }
        }
        return chain
    }

    private fun allOf(parts: List<String>, evaluate: (String) -> CompletableFuture<String>): CompletableFuture<Verdict> {
        var chain = CompletableFuture.completedFuture(Verdict(true, null))
        for (part in parts) {
            chain = chain.thenCompose { sofar ->
                if (!sofar.holds) CompletableFuture.completedFuture(sofar)
                else evaluateNode(part, evaluate).thenApply { Verdict(it.holds, it.error ?: sofar.error) }
            }
        }
        return chain
    }

    private fun truthOf(value: String): Verdict = when (value.lowercase()) {
        "true", "1" -> Verdict(true, null)
        "false", "0" -> Verdict(false, null)
        else -> Verdict(false, "not a boolean: $value")
    }

    private fun messageOf(error: Throwable): String =
        ((error as? CompletionException)?.cause ?: error).message ?: error.javaClass.simpleName

    /**
     * `a op b` where one side is a string literal of two characters or more (or empty) and `op` is `=` or `<>`.
     * Returns the other side's expression, the literal's text and whether equality is asked.
     */
    private fun stringComparison(text: String): Triple<String, String, Boolean>? {
        val operator = topLevelComparison(text) ?: return null
        val (index, token) = operator
        val left = text.substring(0, index).trim()
        val right = text.substring(index + token.length).trim()
        val equal = token == "="
        literalText(right)?.let { return Triple(left, it, equal) }
        literalText(left)?.let { return Triple(right, it, equal) }
        return null
    }

    private fun literalText(side: String): String? {
        if (!STRING_LITERAL.matches(side) || side.length == 3) return null
        return side.substring(1, side.length - 1).replace("''", "'")
    }

    /** The position of a top-level `<>` or `=` (not `<=`, `>=`, `:=`), outside parentheses and quotes. */
    private fun topLevelComparison(text: String): Pair<Int, String>? {
        var depth = 0
        var inQuote = false
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\'' -> inQuote = !inQuote
                inQuote -> Unit
                c == '(' || c == '[' -> depth++
                c == ')' || c == ']' -> depth--
                depth == 0 && c == '<' && text.getOrNull(i + 1) == '>' -> return i to "<>"
                depth == 0 && c == '=' && text.getOrNull(i - 1).let { it != '<' && it != '>' && it != ':' } -> return i to "="
            }
            i++
        }
        return null
    }

    /** Splits on a top-level boolean [word] (case-insensitive, whole word, outside parentheses and quotes). */
    private fun splitTopLevel(text: String, word: String): List<String>? {
        val parts = mutableListOf<String>()
        var depth = 0
        var inQuote = false
        var start = 0
        var i = 0
        while (i < text.length) {
            val c = text[i]
            when {
                c == '\'' -> inQuote = !inQuote
                inQuote -> Unit
                c == '(' || c == '[' -> depth++
                c == ')' || c == ']' -> depth--
                depth == 0 && isWordAt(text, i, word) -> {
                    parts.add(text.substring(start, i))
                    i += word.length
                    start = i
                    continue
                }
            }
            i++
        }
        if (parts.isEmpty()) return null
        parts.add(text.substring(start))
        return parts.map { it.trim() }.filter { it.isNotEmpty() }
    }

    private fun leadingWord(text: String, word: String): String? =
        if (isWordAt(text, 0, word)) text.substring(word.length) else null

    private fun isWordAt(text: String, index: Int, word: String): Boolean {
        if (!text.regionMatches(index, word, 0, word.length, ignoreCase = true)) return false
        val before = text.getOrNull(index - 1)
        val after = text.getOrNull(index + word.length)
        return (before == null || !before.isLetterOrDigit() && before != '_') &&
            (after == null || !after.isLetterOrDigit() && after != '_')
    }

    private fun isWrappedInParentheses(text: String): Boolean {
        if (!text.startsWith("(") || !text.endsWith(")")) return false
        var depth = 0
        var inQuote = false
        for ((i, c) in text.withIndex()) {
            when {
                c == '\'' -> inQuote = !inQuote
                inQuote -> Unit
                c == '(' -> depth++
                c == ')' -> { depth--; if (depth == 0 && i < text.length - 1) return false }
            }
        }
        return depth == 0
    }
}
