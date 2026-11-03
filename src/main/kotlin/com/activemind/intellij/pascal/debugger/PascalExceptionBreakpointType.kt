package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.icons.AllIcons
import com.intellij.xdebugger.breakpoints.XBreakpoint
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XBreakpointType
import javax.swing.Icon

/**
 * "Pascal Exceptions" in the Breakpoints dialog (1.42.0): one entry, created by default and enabled, that
 * stops the program where an exception is raised — caught or not. There is nothing to configure per class
 * in this slice; the entry can be disabled, or set to log instead of suspending.
 */
class PascalExceptionBreakpointType :
    XBreakpointType<XBreakpoint<XBreakpointProperties<*>>, XBreakpointProperties<*>>(ID, PascalBundle.message("debug.exception.title")) {

    override fun getDisplayText(breakpoint: XBreakpoint<XBreakpointProperties<*>>): String =
        PascalBundle.message("debug.exception.displayText")

    override fun getEnabledIcon(): Icon = AllIcons.Debugger.Db_exception_breakpoint

    override fun getDisabledIcon(): Icon = AllIcons.Debugger.Db_disabled_exception_breakpoint

    /** The platform creates a default breakpoint disabled; this one is on until the user turns it off. */
    override fun createDefaultBreakpoint(creator: XBreakpointCreator<XBreakpointProperties<*>>): XBreakpoint<XBreakpointProperties<*>> =
        creator.createBreakpoint(null).also { it.isEnabled = true }

    companion object {
        const val ID = "pascal-exception"
    }
}
