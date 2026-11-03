package com.activemind.intellij.pascal.debugger

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.xdebugger.XDebuggerManager
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.breakpoints.XBreakpointType

/**
 * The exception breakpoint as the platform sees it (1.42.0): registered, with a default entry the user finds
 * already enabled in the Breakpoints dialog.
 */
class PascalExceptionBreakpointTypeTest : BasePlatformTestCase() {

    private fun registeredType(): PascalExceptionBreakpointType {
        val type = XDebuggerUtil.getInstance().findBreakpointType(PascalExceptionBreakpointType::class.java)
        assertNotNull("the breakpoint type must be registered in plugin.xml", type)
        assertTrue(XBreakpointType.EXTENSION_POINT_NAME.extensionList.any { it is PascalExceptionBreakpointType })
        return type
    }

    fun testTheTypeIsRegisteredWithItsId() {
        assertEquals(PascalExceptionBreakpointType.ID, registeredType().id)
    }

    fun testADefaultBreakpointExistsAndIsEnabled() {
        val type = registeredType()
        val defaults = XDebuggerManager.getInstance(project).breakpointManager.getDefaultBreakpoints(type)
        assertEquals(1, defaults.size)
        assertTrue("stopping on exceptions is on until the user turns it off", defaults.single().isEnabled)
        assertEquals("Any exception raised", type.getDisplayText(defaults.single()))
    }
}
