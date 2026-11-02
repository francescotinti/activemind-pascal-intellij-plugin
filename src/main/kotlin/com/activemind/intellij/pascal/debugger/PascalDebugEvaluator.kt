package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.GdbVariable
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator

/**
 * Evaluate and watches, as far as GDB's Pascal expression parser goes (1.37.0).
 *
 * Variables, fields (`P.X`, `Dog^.Name` or `Dog.Name`), indexing and arithmetic work, case-insensitively.
 * What GDB cannot do is reported as its own error: properties (`List.Count` — "no component named Count")
 * and intrinsics (`Length(S)` — "No symbol Length"), because neither exists in the DWARF.
 */
class PascalDebugEvaluator(
    private val process: PascalDebugProcess,
    private val threadId: String,
    private val frameLevel: Int,
) : XDebuggerEvaluator() {

    override fun evaluate(expression: String, callback: XEvaluationCallback, expressionPosition: XSourcePosition?) {
        val text = expression.trim()
        if (text.isEmpty()) {
            callback.errorOccurred("")
            return
        }
        process.client.send("-data-evaluate-expression --thread $threadId --frame $frameLevel ${GdbClient.quote(text)}")
            .whenComplete { result, error ->
                if (error != null) {
                    callback.errorOccurred(error.message ?: error.javaClass.simpleName)
                } else {
                    val value = result.results.string("value") ?: ""
                    callback.evaluated(PascalValue(process, threadId, frameLevel, GdbVariable(text, false, null, value)))
                }
            }
    }
}
