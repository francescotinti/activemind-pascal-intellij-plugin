package com.activemind.intellij.pascal.debugger.gdb

import java.util.concurrent.CompletableFuture

/**
 * Reading an RTL container through GDB (1.44.0): its run-time class when the declared type does not say,
 * its count, and its elements one page at a time, each with the expression that reaches it alone — the
 * same stateless rule as `GdbValues`.
 */
class GdbContainers(private val client: GdbClient) {

    /** A container found behind [expression]: how to reach its fields, and how many elements it has. */
    data class Found(val container: PascalRtlContainers.Container, val base: String, val count: Int)

    /** Null when [declaredType] is no container and the VMT does not say otherwise, or the count is unreadable. */
    fun find(threadId: String, frameLevel: Int, expression: String, declaredType: String?): CompletableFuture<Found?> {
        val static = PascalRtlContainers.of(declaredType)
        val resolved: CompletableFuture<PascalRtlContainers.Container?> = when {
            static != null -> CompletableFuture.completedFuture(static)
            PascalRtlContainers.mayBeDynamic(declaredType) ->
                GdbObjects.className(client, threadId, frameLevel, expression).thenApply { PascalRtlContainers.of(it) }
            else -> CompletableFuture.completedFuture(null)
        }
        return resolved.thenCompose { container ->
            if (container == null) return@thenCompose CompletableFuture.completedFuture<Found?>(null)
            val base = PascalRtlContainers.base(expression, declaredType, container)
            GdbObjects.evaluate(client, threadId, frameLevel, PascalRtlContainers.countExpression(base, container))
                .handle { value, _ -> value?.trim()?.toIntOrNull()?.let { Found(container, base, it) } }
        }
    }

    /** Elements [from, from + limit) of [found], as children a `PascalValue` can show and expand. */
    fun elements(threadId: String, frameLevel: Int, found: Found, from: Int, limit: Int): CompletableFuture<List<GdbChild>> {
        val last = minOf(found.count - 1, from + limit - 1)
        var chain: CompletableFuture<List<GdbChild>> = CompletableFuture.completedFuture(emptyList())
        for (index in from..last) {
            val expression = PascalRtlContainers.elementExpression(found.base, found.container, index)
            chain = chain.thenCompose { collected -> element(threadId, frameLevel, found.container, expression, index).thenApply { collected + it } }
        }
        return chain
    }

    private fun element(threadId: String, frameLevel: Int, container: PascalRtlContainers.Container, expression: String, index: Int): CompletableFuture<GdbChild> {
        val label = "[$index]"
        return when (container.kind) {
            // The printed record carries the text; the node expands into FSTRING and FOBJECT only when an object is attached.
            PascalRtlContainers.Kind.STRINGS -> GdbObjects.evaluate(client, threadId, frameLevel, expression).handle { printed, error ->
                if (error != null) GdbChild(label, expression, null, PascalRtlContainers.STRING_ITEM_TYPE, 2)
                else GdbChild(label, expression, printed, PascalRtlContainers.STRING_ITEM_TYPE, if (PascalRtlContainers.stringItemHasObject(printed)) 2 else 0)
            }
            PascalRtlContainers.Kind.POINTERS -> GdbObjects.evaluate(client, threadId, frameLevel, expression).handle { printed, _ ->
                GdbChild(label, expression, printed?.trim(), "POINTER", 0)
            }
            PascalRtlContainers.Kind.OBJECTS -> GdbObjects.evaluate(client, threadId, frameLevel, expression).thenCompose { printed ->
                val pointer = printed.trim()
                if (pointer == "0x0") CompletableFuture.completedFuture(GdbChild(label, expression, "0x0", "TOBJECT", 1))
                else GdbObjects.className(client, threadId, frameLevel, expression).thenCompose { name ->
                    if (name == null) CompletableFuture.completedFuture(GdbChild(label, expression, pointer, "POINTER", 0))
                    else {
                        // `^TThing(ptr)` is an object like any other: described once so the node knows what it expands into.
                        val cast = "^$name($expression)"
                        GdbValues(client).describe(threadId, frameLevel, cast).handle { info, _ ->
                            if (info == null) GdbChild(label, expression, pointer, "POINTER", 0)
                            else GdbChild(label, cast, info.value ?: pointer, info.type ?: name, info.numChildren)
                        }
                    }
                }
            }.handle { child, error -> child ?: GdbChild(label, expression, null, "POINTER", 0).also { if (error != null) Unit } }
        }
    }
}
