package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.icons.AllIcons
import com.intellij.xdebugger.frame.XCompositeNode
import com.intellij.xdebugger.frame.XValueChildrenList
import com.intellij.xdebugger.frame.XValueGroup
import javax.swing.Icon

/**
 * The file's global variables, as a group under the locals (1.39.0).
 *
 * `-stack-list-variables` lists locals only, and a `program`'s variables are globals: without this group
 * the Variables view of a program's main body is empty. The names come from the PSI
 * (`PascalFrameContext.globals`); each is described by GDB only when it is actually shown.
 */
class PascalGlobalsGroup(
    private val process: PascalDebugProcess,
    private val threadId: String,
    private val frameLevel: Int,
    private val names: List<String>,
    private val autoExpand: Boolean,
) : XValueGroup(PascalBundle.message("debug.group.globals")) {

    override fun getIcon(): Icon = AllIcons.Nodes.Static

    override fun isAutoExpand(): Boolean = autoExpand

    override fun computeChildren(node: XCompositeNode) {
        val children = XValueChildrenList()
        names.forEach { name ->
            children.add(PascalValue(process, threadId, frameLevel, name, expression = name, type = null, rawValue = null, numChildren = null))
        }
        node.addChildren(children, true)
    }
}
