package com.activemind.intellij.pascal.debugger

import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.breakpoints.XBreakpointType

/**
 * Where a Pascal breakpoint may go (1.37.0).
 *
 * The type is obtained from the extension point, not constructed: a type that is not registered is not a
 * type the gutter knows about (the 1.10.0 lesson — test the object the platform sees).
 */
class PascalLineBreakpointTypeTest : BasePlatformTestCase() {

    private fun registeredType(): PascalLineBreakpointType {
        val fromUtil = XDebuggerUtil.getInstance().findBreakpointType(PascalLineBreakpointType::class.java)
        assertNotNull("the breakpoint type must be registered in plugin.xml", fromUtil)
        assertTrue(
            "the extension point lists it",
            XBreakpointType.EXTENSION_POINT_NAME.extensionList.any { it is PascalLineBreakpointType },
        )
        return fromUtil
    }

    fun testTheTypeIsRegisteredWithItsId() {
        assertEquals(PascalLineBreakpointType.ID, registeredType().id)
    }

    fun testABreakpointGoesOnCodeLinesOnly() {
        val file = myFixture.configureByText(
            "demo.pas",
            """
            program demo;
            var I: Integer;

            // a comment
            begin
              I := 1;
            end.
            """.trimIndent(),
        )
        val type = registeredType()
        val virtualFile = file.virtualFile
        assertTrue("program header", type.canPutAt(virtualFile, 0, project))
        assertTrue("a statement", type.canPutAt(virtualFile, 5, project))
        assertTrue("begin", type.canPutAt(virtualFile, 4, project))
        assertFalse("a blank line", type.canPutAt(virtualFile, 2, project))
        assertFalse("a line comment", type.canPutAt(virtualFile, 3, project))
        assertFalse("past the end", type.canPutAt(virtualFile, 99, project))
    }

    fun testOtherFileTypesAreRefused() {
        val text = myFixture.configureByText("notes.txt", "begin\n  I := 1;\nend.\n")
        assertFalse(registeredType().canPutAt(text.virtualFile, 1, project))
    }
}
