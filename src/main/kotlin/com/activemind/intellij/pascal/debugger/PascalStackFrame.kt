package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbExceptions
import com.activemind.intellij.pascal.debugger.gdb.GdbFrame
import com.activemind.intellij.pascal.debugger.gdb.GdbVariable
import com.activemind.intellij.pascal.debugger.gdb.PascalGdbValues
import com.intellij.icons.AllIcons
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ReadAction
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.ui.ColoredTextContainer
import com.intellij.ui.SimpleTextAttributes
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.evaluation.XDebuggerEvaluator
import com.intellij.xdebugger.frame.XCompositeNode
import com.intellij.xdebugger.frame.XStackFrame
import com.intellij.xdebugger.frame.XValueChildrenList
import java.nio.file.Path

/**
 * One frame of GDB's stack (1.37.0).
 *
 * The source position comes from the DWARF `fullname`; a frame whose file is not on this machine (the RTL
 * as built by the distribution) is shown greyed with its function name and cannot be navigated to. The
 * variables are asked for with `--thread` and `--frame`, so the Variables view of a frame other than the
 * top one reads that frame without selecting it in GDB — nothing to desynchronise.
 */
class PascalStackFrame(
    private val process: PascalDebugProcess,
    private val threadId: String,
    val frame: GdbFrame,
    /** The exception the program stopped on, when this is the frame of an exception stop (1.42.0). */
    private val raised: GdbExceptions.Raised? = null,
) : XStackFrame() {

    override fun getSourcePosition(): XSourcePosition? {
        val fullName = frame.fullName ?: return null
        val path = runCatching { Path.of(fullName) }.getOrNull() ?: return null
        val file = LocalFileSystem.getInstance().findFileByNioFile(path) ?: return null
        // GDB counts lines from 1, the platform from 0.
        return XDebuggerUtil.getInstance().createPosition(file, ((frame.line ?: 1) - 1).coerceAtLeast(0))
    }

    override fun getEqualityObject(): Any = "${frame.function}@${frame.fullName}:${frame.level}"

    override fun customizePresentation(component: ColoredTextContainer) {
        val function = frame.function?.removePrefix("$") ?: "0x${frame.address.orEmpty()}"
        val hasSource = getSourcePosition() != null
        val attributes = if (hasSource) SimpleTextAttributes.REGULAR_ATTRIBUTES else SimpleTextAttributes.GRAYED_ATTRIBUTES
        component.append(function, attributes)
        val location = when {
            frame.file != null && frame.line != null -> "  ${frame.file}:${frame.line}"
            frame.file != null -> "  ${frame.file}"
            else -> "  " + PascalBundle.message("debug.frame.noSource")
        }
        component.append(location, SimpleTextAttributes.GRAYED_ATTRIBUTES)
        component.setIcon(AllIcons.Debugger.Frame)
    }

    /**
     * Locals and arguments from GDB, named as the source names them, then the file's globals as a group
     * (1.39.0). The PSI is read under a blocking read action on a pooled thread: the platform may call this
     * from the EDT, and neither the read nor the round trip to GDB belongs there.
     */
    override fun computeChildren(node: XCompositeNode) {
        val position = getSourcePosition()
        ApplicationManager.getApplication().executeOnPooledThread {
            val context = ReadAction.computeBlocking<PascalFrameContext, RuntimeException> {
                PascalFrameContexts.of(process.session.project, position)
            }
            process.client.send("-stack-list-variables --thread $threadId --frame ${frame.level} --simple-values")
                .whenComplete { result, error ->
                    if (error != null) {
                        node.setErrorMessage(error.message ?: error.javaClass.simpleName)
                        return@whenComplete
                    }
                    val locals = PascalGdbValues.visibleVariables(GdbVariable.listFrom(result), frame.function)
                    val children = XValueChildrenList()
                    raised?.let { exception ->
                        children.add(
                            PascalValue(
                                process, threadId, frame.level,
                                name = exception.className ?: PascalBundle.message("debug.exception.unknownClass"),
                                expression = exception.expression,
                                type = null, rawValue = null, numChildren = null,
                                icon = AllIcons.Nodes.ExceptionClass,
                            )
                        )
                    }
                    locals.forEach { variable ->
                        val name = context.localNames[variable.name.lowercase()] ?: PascalGdbValues.displayName(variable.name)
                        children.add(
                            PascalValue(
                                process, threadId, frame.level, name,
                                expression = variable.name,
                                type = variable.type,
                                rawValue = variable.value,
                                // `--simple-values` gives a value to scalars only: those are settled leaves.
                                numChildren = if (variable.value != null) 0 else null,
                                icon = if (variable.isArgument) AllIcons.Nodes.Parameter else AllIcons.Nodes.Variable,
                            )
                        )
                    }
                    if (context.globals.isNotEmpty()) {
                        children.addBottomGroup(PascalGlobalsGroup(process, threadId, frame.level, context.globals, autoExpand = locals.isEmpty()))
                    }
                    node.addChildren(children, true)
                }
        }
    }

    override fun getEvaluator(): XDebuggerEvaluator = PascalDebugEvaluator(process, threadId, frame.level, getSourcePosition())
}
