package com.activemind.intellij.pascal.debugger.gdb

import java.util.concurrent.CompletableFuture

/**
 * Stopping on a raised exception (1.42.0).
 *
 * fpc raises every exception through one RTL routine, `fpc_raiseexception(Obj: TObject; AnAddr, AFrame:
 * Pointer)`, so a breakpoint on [RAISE_ROUTINE] is "break on any exception" — the same hook Lazarus uses.
 * GDB has no `catch` for Pascal. At the stop, frame 0 is the RTL's and frame 1 is the `raise`; the object is
 * the routine's first argument, `OBJ` in the installed RTL's debug information, `$rdi` where the RTL has
 * none (first integer argument of the x86-64 ABI, and the breakpoint is at the routine's entry).
 *
 * Measured on GDB 18.1 / fpc 3.2.3 (`exc.pas`, `exc2.pas`): `^EXCEPTION(addr)^.FMESSAGE` prints the message
 * of any `Exception` descendant, from any frame — `EXCEPTION` is found by GDB's global lookup even in the
 * RTL's frame — and prints `0x7 <error: Cannot access memory …>` for an object that is not one (`raise
 * TPlain.Create`), which [PascalGdbValues.cleanString] rejects. The class name is in the VMT: the VMT
 * pointer is the object's first word, the class name a `PShortString` at VMT offset 24 on 64-bit; the
 * ShortString is read with `-data-read-memory-bytes` because GDB's `SHORTSTRING` type misreads it
 * (`'EMi\000\000'`). The address is written in decimal: GDB's Pascal mode does not read `0x…`.
 */
object GdbExceptions {

    const val RAISE_ROUTINE = "FPC_RAISEEXCEPTION"

    /** `-f`: a program that links no exception support has no such routine, and the breakpoint stays pending. */
    const val INSERT_COMMAND = "-break-insert -f $RAISE_ROUTINE"

    /** The raised object: where it is, what it is, and what it says (null when it is not an `Exception`). */
    data class Raised(val address: String, val className: String?, val message: String?) {
        /** The object as an expression any frame can evaluate and expand. */
        val expression: String get() = if (message != null) "^EXCEPTION($address)^" else "^TOBJECT($address)^"
    }

    /** Describes the exception the program is stopped on in [RAISE_ROUTINE]; never fails, degrades to nulls. */
    fun describe(client: GdbClient, threadId: String): CompletableFuture<Raised> =
        evaluate(client, threadId, "OBJ")
            .handle { value, _ -> value }
            .thenCompose { obj ->
                if (obj != null) CompletableFuture.completedFuture(obj)
                else evaluate(client, threadId, "\$rdi").handle { value, _ -> value }
            }
            .thenCompose { raw ->
                val address = raw?.let { GdbEvaluation.pascalLiteral(it.substringBefore(' ')) }
                    ?.takeIf { it.all(Char::isDigit) && it != "0" }
                if (address == null) {
                    CompletableFuture.completedFuture(Raised("0", null, null))
                } else {
                    className(client, threadId, address).thenCombine(message(client, threadId, address)) { name, text ->
                        Raised(address, name, text)
                    }
                }
            }

    private fun className(client: GdbClient, threadId: String, address: String): CompletableFuture<String?> =
        evaluate(client, threadId, "^POINTER(^POINTER($address)^+$CLASS_NAME_OFFSET)^")
            .thenCompose { pointer ->
                val namePointer = pointer.substringBefore(' ')
                client.send("-data-read-memory-bytes $namePointer 256").thenApply { result ->
                    result.results.list("memory")?.tuples()?.firstOrNull()?.string("contents")?.let(::classNameFrom)
                }
            }
            .handle { name, _ -> name }

    private fun message(client: GdbClient, threadId: String, address: String): CompletableFuture<String?> =
        evaluate(client, threadId, "^EXCEPTION($address)^.FMESSAGE")
            .handle { value, _ -> value?.let { PascalGdbValues.cleanString(it.trim()) } }

    /** A ShortString's bytes as `-data-read-memory-bytes` prints them: the length, then that many characters. */
    fun classNameFrom(hex: String): String? {
        if (hex.length < 2) return null
        val length = hex.substring(0, 2).toIntOrNull(16) ?: return null
        if (length == 0 || hex.length < 2 + 2 * length) return null
        val bytes = ByteArray(length) { i -> hex.substring(2 + 2 * i, 4 + 2 * i).toInt(16).toByte() }
        val name = String(bytes, Charsets.ISO_8859_1)
        return name.takeIf { it.all { c -> c.isLetterOrDigit() || c == '_' || c == '.' || c == '$' } }
    }

    private fun evaluate(client: GdbClient, threadId: String, expression: String): CompletableFuture<String> =
        client.send("-data-evaluate-expression --thread $threadId --frame 0 ${GdbClient.quote(expression)}")
            .thenApply { it.results.string("value") ?: throw GdbException("no value for $expression") }

    /** `vClassName` in fpc's VMT on a 64-bit target: after `vInstanceSize`, `vInstanceSize2` and `vParent`. */
    private const val CLASS_NAME_OFFSET = 24
}
