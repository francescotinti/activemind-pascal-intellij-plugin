package com.activemind.intellij.pascal.debugger.gdb

import java.util.concurrent.CompletableFuture
import java.util.concurrent.CompletionException

/**
 * Two-phase evaluation (1.41.1): the calls GDB cannot resolve from the frame's unit first, then the Pascal
 * expression with their values in place.
 *
 * GDB's Pascal mode finds a routine by name only inside the frame's compilation unit: `GetPosition(Stream)`
 * is "No symbol in current context" when `GetPosition` is `TStream`'s, in `classes`, although `info
 * functions` lists it. In C language mode the file-scope operator reaches it — `'classes.pp'::GetPosition(
 * Stream)` — and with `case-sensitive off` the case does not matter. The C mode must not touch the Pascal
 * text (`=` is an assignment there), so each external call is evaluated alone, in one atomic batch bracketed
 * by `-gdb-set language c` … `-gdb-set language pascal`, and its value is substituted into the Pascal text,
 * which GDB then evaluates in its own language. The bracket closes on `pascal`, the mode `GdbStartup` pins,
 * never on `auto`: in auto mode GDB is C until the first stop, and a breakpoint condition registered then
 * runs with C semantics — `=` assigns (1.41.3).
 */
object GdbEvaluation {

    /** A call to evaluate in C mode and the placeholder its value replaces. */
    data class External(val placeholder: String, val cText: String)

    /** The Pascal [text] with every placeholder replaced by its value; fails with GDB's message when a call fails. */
    fun substitute(
        client: GdbClient,
        threadId: String,
        frameLevel: Int,
        text: String,
        externals: List<External>,
    ): CompletableFuture<String> {
        if (externals.isEmpty()) return CompletableFuture.completedFuture(text)
        val commands = buildList {
            add("-gdb-set language c")
            externals.forEach { add("-data-evaluate-expression --thread $threadId --frame $frameLevel " + GdbClient.quote(it.cText)) }
            add("-gdb-set language pascal")
        }
        return client.sendBatch(commands).thenApply { outcomes ->
            var result = text
            externals.forEachIndexed { index, external ->
                val outcome = outcomes[index + 1]
                val value = outcome.result?.results?.string("value")
                    ?: throw CompletionException(GdbException(outcome.error ?: "no value for ${external.cText}"))
                result = result.replace(external.placeholder, pascalLiteral(value))
            }
            result
        }
    }

    /** Evaluates [text] in the frame after substituting the [externals]. */
    fun evaluate(
        client: GdbClient,
        threadId: String,
        frameLevel: Int,
        text: String,
        externals: List<External>,
    ): CompletableFuture<String> =
        substitute(client, threadId, frameLevel, text, externals).thenCompose { pascal ->
            client.send("-data-evaluate-expression --thread $threadId --frame $frameLevel ${GdbClient.quote(pascal)}")
                .thenApply { it.results.string("value") ?: "" }
        }

    private val HEX = Regex("""^0x([0-9a-fA-F]+)$""")

    /** A value GDB printed in C mode, written so GDB's Pascal mode reads it back: hex becomes decimal. */
    fun pascalLiteral(value: String): String {
        HEX.matchEntire(value.trim())?.let { return it.groupValues[1].toULong(16).toString() }
        return value.trim()
    }
}
