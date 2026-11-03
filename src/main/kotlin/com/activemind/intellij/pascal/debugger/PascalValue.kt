package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbChild
import com.activemind.intellij.pascal.debugger.gdb.GdbClient
import com.activemind.intellij.pascal.debugger.gdb.GdbContainers
import com.activemind.intellij.pascal.debugger.gdb.GdbValueInfo
import com.activemind.intellij.pascal.debugger.gdb.GdbValues
import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues
import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues.Shape
import com.intellij.icons.AllIcons
import com.intellij.xdebugger.frame.XCompositeNode
import com.intellij.xdebugger.frame.XNamedValue
import com.intellij.xdebugger.XExpression
import com.intellij.xdebugger.frame.XValueChildrenList
import com.intellij.xdebugger.frame.XValueModifier
import com.intellij.xdebugger.frame.XValueNode
import com.intellij.xdebugger.frame.XValuePlace
import com.intellij.xdebugger.frame.presentation.XNumericValuePresentation
import com.intellij.xdebugger.frame.presentation.XRegularValuePresentation
import com.intellij.xdebugger.frame.presentation.XStringValuePresentation
import com.intellij.xdebugger.frame.presentation.XValuePresentation
import java.util.concurrent.CompletableFuture
import javax.swing.Icon

/**
 * A node of the Variables tree, Evaluate or a watch (1.37.0; expandable since 1.39.0).
 *
 * Every node knows the GDB [expression] that reaches it (`Dog`, `Dog.Pos`, `Numbers[1]`), never a variable
 * object name: a variable object lives for one question (`GdbValues`), so the tree survives a resume and
 * reads any frame with `--thread`/`--frame`. A scalar that arrived with its value (`--simple-values`) is a
 * leaf and costs nothing more; everything else is described once (`-var-create`) when shown, and its
 * fields or elements are asked for when expanded. Ancestors are flattened into the object; a `nil`
 * object, a string, a set and an enum are leaves; an array shows a page of a hundred elements at a time.
 */
class PascalValue(
    private val process: PascalDebugProcess,
    private val threadId: String,
    private val frameLevel: Int,
    name: String,
    val expression: String,
    private val type: String?,
    private val rawValue: String?,
    /** Known child count: 0 for a scalar from `--simple-values`, null when nobody has asked GDB yet. */
    private val numChildren: Int?,
    private val icon: Icon = AllIcons.Nodes.Variable,
) : XNamedValue(name) {

    private val values get() = GdbValues(process.client)

    @Volatile
    private var info: GdbValueInfo? = numChildren?.let { GdbValueInfo(rawValue, type, it) }

    @Volatile
    private var shape: Shape? = null

    /** An RTL container behind this object (1.44.0): its items are the children, its fields a group. */
    @Volatile
    private var container: GdbContainers.Found? = null

    override fun computePresentation(node: XValueNode, place: XValuePlace) {
        // What arrived with the listing is enough unless the shape needs GDB's printed text (1.44.0: a
        // record whose text is already there, or an object, is shown without another `-var-create`).
        val known = info?.takeIf { !PascalGdbValues.needsEvaluation(PascalGdbValues.shapeOf(it), it) }
        val described: CompletableFuture<GdbValueInfo> =
            if (known != null) CompletableFuture.completedFuture(known) else values.describe(threadId, frameLevel, expression)
        described.thenCompose { described2 ->
            info = described2
            val shapeNow = PascalGdbValues.shapeOf(described2)
            when {
                shapeNow == Shape.OBJECT -> GdbContainers(process.client).find(threadId, frameLevel, expression, described2.type)
                    .handle { found, _ -> found }
                    .thenApply { found -> container = found; Triple(described2, shapeNow, found?.let { containerSummary(described2, it) }) }
                PascalGdbValues.needsEvaluation(shapeNow, described2) ->
                    summaryOf().thenApply { summary -> Triple(described2, shapeNow, summary) }
                else -> CompletableFuture.completedFuture(Triple(described2, shapeNow, null))
            }
        }.whenComplete { result, error ->
            if (error != null) {
                val message = PascalBundle.message("debug.value.unavailable", error.cause?.message ?: error.message ?: "")
                node.setPresentation(icon, XRegularValuePresentation(message, type), false)
            } else {
                show(node, result.second, result.first, result.third)
            }
        }
    }

    private fun containerSummary(described: GdbValueInfo, found: GdbContainers.Found): String =
        PascalBundle.message("debug.container.summary", described.type ?: found.container.className, found.count)

    private fun summaryOf(): CompletableFuture<String?> =
        process.client.send("-data-evaluate-expression --thread $threadId --frame $frameLevel ${GdbClient.quote(expression)}")
            .handle { result, _ -> result?.results?.string("value") }

    private fun show(node: XValueNode, shapeNow: Shape, described: GdbValueInfo, summary: String?) {
        shape = shapeNow
        val kind = if (shapeNow == Shape.OBJECT && summary != null) PascalGdbValues.Kind.Plain(summary, described.type)
            else PascalGdbValues.summary(shapeNow, described, summary)
        val presentation: XValuePresentation = when (kind) {
            is PascalGdbValues.Kind.Str -> XStringValuePresentation(kind.text)
            is PascalGdbValues.Kind.Number -> XNumericValuePresentation(kind.text)
            is PascalGdbValues.Kind.Plain -> XRegularValuePresentation(kind.text, kind.type)
        }
        node.setPresentation(iconFor(shapeNow), presentation, PascalGdbValues.expands(shapeNow))
    }

    private fun iconFor(shapeNow: Shape): Icon = when (shapeNow) {
        Shape.OBJECT, Shape.NIL_OBJECT -> AllIcons.Debugger.Db_db_object
        Shape.ARRAY -> AllIcons.Debugger.Db_array
        Shape.RECORD -> AllIcons.Nodes.Record
        else -> icon
    }

    /**
     * Set Value… on a scalar (1.40.0): integers, floats, booleans, chars, enums, pointers — what `-var-assign`
     * writes in place. Strings, records, arrays and objects are not offered: an AnsiString is reference
     * counted and a record would need every field, neither of which GDB can do safely for an fpc program.
     */
    override fun getModifier(): XValueModifier? {
        val described = info ?: return null
        val shapeNow = shape ?: PascalGdbValues.shapeOf(described)
        if (shapeNow != Shape.SCALAR) return null
        return object : XValueModifier() {
            override fun getInitialValueEditorText(): String? = described.value

            override fun setValue(expression: XExpression, callback: XModificationCallback) {
                val text = expression.expression.trim()
                if (text.isEmpty()) {
                    callback.errorOccurred("")
                    return
                }
                values.assign(threadId, frameLevel, this@PascalValue.expression, text).whenComplete { newValue, error ->
                    if (error != null) {
                        callback.errorOccurred(error.cause?.message ?: error.message ?: "")
                    } else {
                        info = GdbValueInfo(newValue, described.type, 0)
                        callback.valueModified()
                    }
                }
            }
        }
    }

    override fun computeChildren(node: XCompositeNode) {
        val described = info
        val shapeNow = shape ?: described?.let(PascalGdbValues::shapeOf)
        val found = container
        when {
            described == null || shapeNow == null -> node.addChildren(XValueChildrenList.EMPTY, true)
            found != null -> addItems(node, found, from = 0)
            shapeNow == Shape.ARRAY -> addElements(node, described, from = 0)
            PascalGdbValues.expands(shapeNow) -> computeFields(node)
            else -> node.addChildren(XValueChildrenList.EMPTY, true)
        }
    }

    /** The fields as GDB lists them, ancestors flattened: an object's children, or a container's "Fields" group. */
    internal fun computeFields(node: XCompositeNode) {
        values.fields(threadId, frameLevel, expression).whenComplete { fields, error ->
            if (error != null) node.setErrorMessage(error.cause?.message ?: error.message ?: "") else {
                val children = XValueChildrenList()
                fields.forEach { children.add(child(it, AllIcons.Nodes.Field)) }
                node.addChildren(children, true)
            }
        }
    }

    /** A container's items, a page at a time, with its raw fields as a group under the first page (1.44.0). */
    private fun addItems(node: XCompositeNode, found: GdbContainers.Found, from: Int) {
        GdbContainers(process.client).elements(threadId, frameLevel, found, from, GdbValues.PAGE).whenComplete { items, error ->
            if (error != null) {
                node.setErrorMessage(error.cause?.message ?: error.message ?: "")
                return@whenComplete
            }
            val children = XValueChildrenList()
            items.forEach { children.add(child(it, AllIcons.Nodes.Variable)) }
            if (from == 0) children.addBottomGroup(PascalFieldsGroup(this))
            val shown = from + items.size
            val remaining = found.count - shown
            if (remaining > 0) {
                node.addChildren(children, false)
                node.tooManyChildren(remaining) { addItems(node, found, shown) }
            } else {
                node.addChildren(children, true)
            }
        }
    }

    private fun addElements(node: XCompositeNode, described: GdbValueInfo, from: Int) {
        val total = values.indicesOf(described).let { if (it.isEmpty()) 0 else it.last - it.first + 1 }
        values.elements(threadId, frameLevel, expression, described, from, GdbValues.PAGE).whenComplete { elements, error ->
            if (error != null) {
                node.setErrorMessage(error.cause?.message ?: error.message ?: "")
                return@whenComplete
            }
            val children = XValueChildrenList()
            elements.forEach { children.add(child(it, AllIcons.Nodes.Variable)) }
            val shown = from + elements.size
            val remaining = total - shown
            if (remaining > 0) {
                node.addChildren(children, false)
                node.tooManyChildren(remaining) { addElements(node, described, shown) }
            } else {
                node.addChildren(children, true)
            }
        }
    }

    private fun child(gdbChild: GdbChild, childIcon: Icon): PascalValue = PascalValue(
        process, threadId, frameLevel,
        name = gdbChild.label,
        expression = gdbChild.expression,
        type = gdbChild.type,
        rawValue = gdbChild.value,
        // A listed leaf (scalar, AnsiString, set) with its value is settled; a ShortString (`{...}`), an
        // aggregate or anything without a value is described when shown.
        numChildren = gdbChild.numChildren.takeIf {
            PascalGdbValues.isSettledLeaf(GdbValueInfo(gdbChild.value, gdbChild.type, it))
        },
        icon = childIcon,
    )
}
