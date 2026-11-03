package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbFrame
import com.intellij.icons.AllIcons
import com.intellij.xdebugger.frame.XExecutionStack
import com.intellij.xdebugger.frame.XStackFrame
import com.intellij.xdebugger.frame.XSuspendContext

/** One stop of the program: one thread in 1.37.0 (fpc programs are single-threaded until they are not). */
class PascalSuspendContext(private val stack: PascalExecutionStack) : XSuspendContext() {

    override fun getActiveExecutionStack(): XExecutionStack = stack

    override fun getExecutionStacks(): Array<XExecutionStack> = arrayOf(stack)
}

/**
 * The call stack as GDB lists it. The top frame comes with the stop event; the rest is asked for only
 * when the Frames view wants it, with `--thread` so the question is stateless.
 */
class PascalExecutionStack(
    private val process: PascalDebugProcess,
    private val threadId: String,
    private val topFrame: PascalStackFrame,
    /** GDB frames above [topFrame] that are not shown: the RTL's raise routine on an exception stop (1.42.0). */
    private val hiddenTopFrames: Int = 0,
) : XExecutionStack(PascalBundle.message("debug.thread.main"), AllIcons.Debugger.ThreadCurrent) {

    override fun getTopFrame(): XStackFrame = topFrame

    override fun computeStackFrames(firstFrameIndex: Int, container: XStackFrameContainer) {
        process.client.send("-stack-list-frames --thread $threadId").whenComplete { result, error ->
            if (error != null) {
                container.errorOccurred(error.message ?: error.javaClass.simpleName)
                return@whenComplete
            }
            val frames = result.results.list("stack")?.tuples().orEmpty()
                .map(GdbFrame::from)
                .map { PascalStackFrame(process, threadId, it) }
            container.addStackFrames(frames.drop(hiddenTopFrames + firstFrameIndex), true)
        }
    }
}
