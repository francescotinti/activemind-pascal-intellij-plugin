package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.debugger.gdb.FakeGdb
import com.intellij.execution.impl.ConsoleViewImpl
import com.intellij.execution.process.ProcessOutputTypes
import com.intellij.testFramework.PlatformTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The debug console listens to the program's handler (1.40.1). The platform's default console does not
 * attach itself on 2026.2; this test fails with it, which is the report: `WriteLn` lines never shown.
 */
class PascalDebugConsoleTest : BasePlatformTestCase() {

    fun testWhatTheHandlerEmitsReachesTheConsole() {
        val handler = FakeGdb() // any ProcessHandler that can emit text will do
        handler.startNotify()
        val console = PascalDebugConsole.create(project, handler, null)
        try {
            console.component // the console's editor exists only once its component is built, as in the tab
            handler.emit("Hello from the program")
            waitFor { consoleText(console).contains("Hello from the program") }
            assertTrue(consoleText(console), consoleText(console).contains("Hello from the program"))
        } finally {
            handler.terminate(0)
            com.intellij.openapi.util.Disposer.dispose(console)
        }
    }

    private fun consoleText(console: com.intellij.execution.ui.ConsoleView): String {
        (console as? ConsoleViewImpl)?.flushDeferredText()
        PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
        return (console as? ConsoleViewImpl)?.text.orEmpty()
    }

    private fun waitFor(condition: () -> Boolean) {
        val deadline = System.currentTimeMillis() + 5_000
        while (!condition() && System.currentTimeMillis() < deadline) {
            PlatformTestUtil.dispatchAllEventsInIdeEventQueue()
            Thread.sleep(20)
        }
    }
}
