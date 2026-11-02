package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.GdbVariable
import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues
import com.intellij.icons.AllIcons
import com.intellij.xdebugger.frame.XNamedValue
import com.intellij.xdebugger.frame.XValueNode
import com.intellij.xdebugger.frame.XValuePlace
import com.intellij.xdebugger.frame.presentation.XNumericValuePresentation
import com.intellij.xdebugger.frame.presentation.XRegularValuePresentation
import com.intellij.xdebugger.frame.presentation.XStringValuePresentation
import com.intellij.xdebugger.frame.presentation.XValuePresentation
import javax.swing.Icon

/**
 * A variable in the Variables view (1.37.0).
 *
 * Scalars arrive with their value; aggregates (records, arrays, objects) come without one from
 * `--simple-values` and are evaluated on demand, by name, in their own frame. Strings are shown as text,
 * numbers as numbers, everything else as GDB prints it with its type beside it — a record reads
 * `{X = 3, Y = 4}`, an object `0x7ffff7fef140` of type `TANIMAL`. Children (the fields themselves) are
 * the next release's `-var-create`.
 */
class PascalValue(
    private val process: PascalDebugProcess,
    private val threadId: String,
    private val frameLevel: Int,
    private val variable: GdbVariable,
) : XNamedValue(PascalGdbValues.displayName(variable.name)) {

    override fun computePresentation(node: XValueNode, place: XValuePlace) {
        val raw = variable.value
        if (raw != null) {
            show(node, raw)
            return
        }
        process.client.send("-data-evaluate-expression --thread $threadId --frame $frameLevel ${GdbClient.quote(variable.name)}")
            .whenComplete { result, error ->
                if (error != null) {
                    val text = PascalBundle.message("debug.value.unavailable", error.message ?: "")
                    node.setPresentation(icon, XRegularValuePresentation(text, variable.type), false)
                } else {
                    show(node, result.results.string("value") ?: "")
                }
            }
    }

    private fun show(node: XValueNode, raw: String) {
        val presentation: XValuePresentation = when (val kind = PascalGdbValues.classify(variable.type, raw)) {
            is PascalGdbValues.Kind.Str -> XStringValuePresentation(kind.text)
            is PascalGdbValues.Kind.Number -> XNumericValuePresentation(kind.text)
            is PascalGdbValues.Kind.Plain -> XRegularValuePresentation(kind.text, kind.type)
        }
        node.setPresentation(icon, presentation, false)
    }

    private val icon: Icon
        get() = if (variable.isArgument) AllIcons.Nodes.Parameter else AllIcons.Nodes.Variable
}
