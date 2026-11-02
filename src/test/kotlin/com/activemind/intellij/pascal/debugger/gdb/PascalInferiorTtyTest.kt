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

                // What a program writes to the device must reach whoever listens to the holder's handler —
                // that listener is the debug console (the 1.40.x report: WriteLn output missing).
                val received = StringBuilder()
                val seen = java.util.concurrent.CountDownLatch(1)
                tty.handler.addProcessListener(object : com.intellij.execution.process.ProcessListener {
                    override fun onTextAvailable(event: com.intellij.execution.process.ProcessEvent, outputType: com.intellij.openapi.util.Key<*>) {
                        synchronized(received) { received.append(event.text) }
                        if (received.contains("hello from the program")) seen.countDown()
                    }
                })
                val writer = ProcessBuilder("/bin/sh", "-c", "echo 'hello from the program' > ${tty.devicePath}").start()
                assertEquals(0, writer.waitFor())
                assertTrue("the console never saw the program's line; got '$received'", seen.await(5, java.util.concurrent.TimeUnit.SECONDS))
            } finally {
                tty.close()
                assertTrue(tty.handler.waitFor(10_000))
            }
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
