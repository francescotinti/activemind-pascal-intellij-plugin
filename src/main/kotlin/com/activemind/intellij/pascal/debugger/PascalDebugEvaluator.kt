package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.GdbVariable
import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiManager
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator
import com.intellij.xdebugger.frame.XNamedValue
import com.intellij.xdebugger.frame.XValueNode
import com.intellij.xdebugger.frame.XValuePlace
import com.intellij.xdebugger.frame.presentation.XValuePresentation

/**
 * Evaluate and watches (1.37.0; rewritten through the PSI in 1.38.0).
 *
 * The expression is first turned into what GDB can evaluate ([PascalDebugExpressions]): properties into
 * their fields or getter calls, `Self` into `this`, and calls GDB must not make into a refusal. The PSI is
 * read under a blocking read action on a pooled thread — the platform may call `evaluate` from the EDT,
 * and neither the read nor the round trip to GDB belongs there.
 *
 * A refused call still answers when its arguments can be evaluated: `IntToStr(Anagrafica.IdAnagrafica)`
 * shows the value of `Anagrafica.IdAnagrafica`, with the reason beside it. What GDB then says it cannot
 * do — an intrinsic, a name it does not have — is reported as its own error.
 */
class PascalDebugEvaluator(
    private val process: PascalDebugProcess,
    private val threadId: String,
    private val frameLevel: Int,
    private val framePosition: XSourcePosition?,
) : XDebuggerEvaluator() {

    override fun evaluate(expression: String, callback: XEvaluationCallback, expressionPosition: XSourcePosition?) {
        val text = expression.trim()
        if (text.isEmpty()) {
            callback.errorOccurred("")
            return
        }
        ApplicationManager.getApplication().executeOnPooledThread {
            val rewritten = ReadAction.computeBlocking<PascalDebugExpressions.Result, RuntimeException> {
                PascalDebugExpressions.rewrite(process.session.project, text, anchorFor(expressionPosition ?: framePosition))
            }
            when (rewritten) {
                is PascalDebugExpressions.Result.Gdb -> query(rewritten.text).whenComplete { value, error ->
                    if (error != null) callback.errorOccurred(error.message ?: error.javaClass.simpleName)
                    else callback.evaluated(PascalValue(process, threadId, frameLevel, GdbVariable(text, false, null, value)))
                }

                is PascalDebugExpressions.Result.Refused -> {
                    val argument = rewritten.arguments.firstOrNull()
                    if (argument == null) {
                        callback.errorOccurred(rewritten.reason)
                    } else {
                        query(argument).whenComplete { value, error ->
                            if (error != null) callback.errorOccurred(rewritten.reason)
                            else callback.evaluated(NotedValue(text, value, PascalBundle.message("debug.evaluate.argumentShown", argument, rewritten.reason)))
                        }
                    }
                }
            }
        }
    }

    private fun query(gdbExpression: String) =
        process.client.send("-data-evaluate-expression --thread $threadId --frame $frameLevel ${GdbClient.quote(gdbExpression)}")
            .thenApply { it.results.string("value") ?: "" }

    /** An element at the frame's line in the real file: the scope the names are resolved from. */
    private fun anchorFor(position: XSourcePosition?): PsiElement? {
        val file = position?.file ?: return null
        val project = process.session.project
        val psiFile = PsiManager.getInstance(project).findFile(file) ?: return null
        val document = PsiDocumentManager.getInstance(project).getDocument(psiFile) ?: return null
        if (position.line < 0 || position.line >= document.lineCount) return null
        val offset = document.getLineEndOffset(position.line).let { end ->
            // The last non-blank character of the line, so the leaf sits inside the statement, not after it.
            var o = end
            while (o > document.getLineStartOffset(position.line) && document.charsSequence[o - 1].isWhitespace()) o--
            (o - 1).coerceAtLeast(document.getLineStartOffset(position.line))
        }
        return psiFile.findElementAt(offset)
    }

    /**
     * The argument's value in place of a refused call, with a short grey comment after it saying so.
     *
     * Not in the type slot: the platform prints a type as `{…}` *before* the value, and a sentence there
     * reads as noise in front of the one thing the user asked for (owner's report, 1.38.1).
     */
    private class NotedValue(name: String, private val raw: String, private val note: String) : XNamedValue(name) {
        override fun computePresentation(node: XValueNode, place: XValuePlace) {
            val kind = PascalGdbValues.classify(null, raw)
            val presentation = object : XValuePresentation() {
                override fun renderValue(renderer: XValueTextRenderer) {
                    when (kind) {
                        is PascalGdbValues.Kind.Str -> renderer.renderStringValue(kind.text)
                        is PascalGdbValues.Kind.Number -> renderer.renderNumericValue(kind.text)
                        is PascalGdbValues.Kind.Plain -> renderer.renderValue(kind.text)
                    }
                    renderer.renderComment("  $note")
                }
            }
            node.setPresentation(AllIcons.Nodes.Variable, presentation, false)
        }
    }
}
