package com.activemind.intellij.pascal.debugger.gdb

import com.intellij.openapi.util.SystemInfo
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files

/**
 * The program's own pseudo-terminal (1.37.0).
 *
 * A platform test because `KillableProcessHandler` needs the application's process service to destroy a
 * tree. What can be asserted headless: the holder reports a real device, stays alive while the session
 * needs it, and goes away when closed. That its output reaches the console and its input the program is
 * the `runIde` checklist's business.
 */
class PascalInferiorTtyTest : BasePlatformTestCase() {

    fun testTheHolderReportsADeviceAndClosesCleanly() {
        if (SystemInfo.isWindows) return
        val directory = Files.createTempDirectory("inferior-tty")
        try {
            val tty = PascalInferiorTty.open(directory) ?: run {
                // Without /dev/ptmx (a bare container) the fallback path is the contract; with it, a null is a defect.
                if (Files.exists(java.nio.file.Path.of("/dev/ptmx"))) fail("a pty should be available on this machine")
                return
            }
            try {
                assertTrue(tty.devicePath, Regex("""^/dev/(pts/\d+|tty\w+)$""").matches(tty.devicePath))
                assertTrue(Files.exists(java.nio.file.Path.of(tty.devicePath)))
                assertFalse("the holder must stay alive while the session runs", tty.handler.isProcessTerminated)
            } finally {
                tty.close()
                assertTrue(tty.handler.waitFor(10_000))
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
