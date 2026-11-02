package com.activemind.intellij.pascal.debugger.mi

/**
 * A value in a GDB/MI output record (1.37.0; GDB manual, "GDB/MI Output Syntax").
 *
 *     value ::= const | tuple | list
 *     const ::= c-string
 *     tuple ::= "{}" | "{" result ( "," result )* "}"
 *     list  ::= "[]" | "[" value ( "," value )* "]" | "[" result ( "," result )* "]"
 *
 * Order is kept and duplicate keys are allowed: mi3 reports a multi-location breakpoint as a `locations`
 * list, and a `stack` is a list of results all named `frame`.
 */
sealed interface MiValue {

    /** A c-string with its escapes already resolved. */
    data class Const(val text: String) : MiValue

    data class Tuple(val results: List<MiResult>) : MiValue {
        operator fun get(name: String): MiValue? = results.firstOrNull { it.variable == name }?.value
        fun string(name: String): String? = (get(name) as? Const)?.text
        fun int(name: String, radix: Int = 10): Int? = string(name)?.toIntOrNull(radix)
        fun tuple(name: String): Tuple? = get(name) as? Tuple
        fun list(name: String): ListValue? = get(name) as? ListValue

        companion object {
            val EMPTY = Tuple(emptyList())
        }
    }

    /** `[v, v]` fills [values]; `[r=v, r=v]` fills [results]. [tuples] reads either shape. */
    data class ListValue(val values: List<MiValue>, val results: List<MiResult>) : MiValue {
        fun tuples(): List<Tuple> =
            values.filterIsInstance<Tuple>() + results.map { it.value }.filterIsInstance<Tuple>()

        companion object {
            val EMPTY = ListValue(emptyList(), emptyList())
        }
    }
}

data class MiResult(val variable: String, val value: MiValue)

enum class MiResultClass { DONE, RUNNING, CONNECTED, ERROR, EXIT }

/** `~` console, `@` target, `&` log. */
enum class MiStreamKind { CONSOLE, TARGET, LOG }

/** One line of GDB/MI output, classified by its first character. */
sealed interface MiRecord {

    /** `token^class,results` — the answer to one command. */
    data class Result(val token: Int?, val resultClass: MiResultClass, val results: MiValue.Tuple) : MiRecord {
        val errorMessage: String? get() = results.string("msg")
    }

    /** `*stopped`, `*running` — the inferior changed state. */
    data class ExecAsync(val token: Int?, val asyncClass: String, val results: MiValue.Tuple) : MiRecord

    /** `=thread-group-exited`, `=breakpoint-modified`, … — something changed in GDB. */
    data class NotifyAsync(val asyncClass: String, val results: MiValue.Tuple) : MiRecord

    /** `+download`, … — progress. */
    data class StatusAsync(val asyncClass: String, val results: MiValue.Tuple) : MiRecord

    data class Stream(val kind: MiStreamKind, val text: String) : MiRecord

    /** The `(gdb)` line that ends every response. */
    object Prompt : MiRecord {
        override fun toString() = "Prompt"
    }

    /** Not MI at all: the program's own output when it shares GDB's stdout (the no-pty fallback). */
    data class Unparsed(val line: String) : MiRecord
}
