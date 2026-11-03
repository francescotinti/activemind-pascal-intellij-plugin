package com.activemind.intellij.pascal.debugger.gdb

import java.util.concurrent.CompletableFuture

/**
 * The dynamic class of an fpc object, read from its VMT (1.42.0 for exceptions, shared since 1.44.0).
 *
 * The object's first word is the VMT pointer; at [CLASS_NAME_OFFSET] the VMT holds a `PShortString` to the
 * class name — after `vInstanceSize`, `vInstanceSize2` and `vParent` on a 64-bit target. The ShortString is
 * read with `-data-read-memory-bytes` because GDB's `SHORTSTRING` type misreads it (`'EMi\000\000'`, 1.42.0).
 * The expression must yield the object's address in the frame; the answer is null for `nil`, an unreadable
 * pointer or anything that is not an identifier.
 */
object GdbObjects {

    fun className(client: GdbClient, threadId: String, frameLevel: Int, objectExpression: String): CompletableFuture<String?> =
        evaluate(client, threadId, frameLevel, "^POINTER(^POINTER($objectExpression)^+$CLASS_NAME_OFFSET)^")
            .thenCompose { pointer ->
                val namePointer = pointer.substringBefore(' ')
                client.send("-data-read-memory-bytes $namePointer 256").thenApply { result ->
                    result.results.list("memory")?.tuples()?.firstOrNull()?.string("contents")?.let(::classNameFrom)
                }
            }
            .handle { name, _ -> name }

    /** A ShortString's bytes as `-data-read-memory-bytes` prints them: the length, then that many characters. */
    fun classNameFrom(hex: String): String? {
        if (hex.length < 2) return null
        val length = hex.substring(0, 2).toIntOrNull(16) ?: return null
        if (length == 0 || hex.length < 2 + 2 * length) return null
        val bytes = ByteArray(length) { i -> hex.substring(2 + 2 * i, 4 + 2 * i).toInt(16).toByte() }
        val name = String(bytes, Charsets.ISO_8859_1)
        return name.takeIf { it.all { c -> c.isLetterOrDigit() || c == '_' || c == '.' || c == '$' } }
    }

    fun evaluate(client: GdbClient, threadId: String, frameLevel: Int, expression: String): CompletableFuture<String> =
        client.send("-data-evaluate-expression --thread $threadId --frame $frameLevel ${GdbClient.quote(expression)}")
            .thenApply { it.results.string("value") ?: throw GdbException("no value for $expression") }

    /** `vClassName` in fpc's VMT on a 64-bit target. */
    const val CLASS_NAME_OFFSET = 24
}
