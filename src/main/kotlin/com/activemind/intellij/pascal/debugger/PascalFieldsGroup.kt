package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.icons.AllIcons
import com.intellij.xdebugger.frame.XCompositeNode
import com.intellij.xdebugger.frame.XValueGroup
import javax.swing.Icon

/** The raw fields of an RTL container, under its items (1.44.0): `FCount`, `FCapacity`, the events. */
class PascalFieldsGroup(private val owner: PascalValue) : XValueGroup(PascalBundle.message("debug.group.fields")) {

    override fun getIcon(): Icon = AllIcons.Nodes.Field

    override fun computeChildren(node: XCompositeNode) = owner.computeFields(node)
}
