package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.toolchain.PascalExecutables
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assume.assumeFalse
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Which gdb runs: the setting when it is usable, otherwise PATH (1.37.0). */
class GdbExecutableTest {

    @Test
    fun aConfiguredExecutableWins() {
        assumeFalse(System.getProperty("os.name").startsWith("Windows"))
        val directory = Files.createTempDirectory("gdb-executable")
        try {
            val gdb = directory.resolve("gdb")
            Files.writeString(gdb, "#!/bin/sh\nexit 0\n")
            gdb.toFile().setExecutable(true)

            val state = PascalToolchainState().apply { gdbExecutablePath = " $gdb " }
            assertEquals(gdb, GdbExecutable.resolve(state))
        } finally {
            directory.toFile().deleteRecursively()
        }
    }

    @Test
    fun anEmptySettingFallsBackToThePath() {
        val state = PascalToolchainState()
        assertEquals(PascalExecutables.findOnPath("gdb"), GdbExecutable.resolve(state))
    }

    @Test
    fun aSettingThatIsNotExecutableIsIgnored() {
        val directory = Files.createTempDirectory("gdb-executable")
        try {
            val notExecutable: Path = directory.resolve("gdb.txt")
            Files.writeString(notExecutable, "not a program")
            notExecutable.toFile().setExecutable(false)

            val state = PascalToolchainState().apply { gdbExecutablePath = notExecutable.toString() }
            val resolved = GdbExecutable.resolve(state)
            // Either the PATH's gdb or nothing — never the text file.
            if (resolved != null) assertEquals(PascalExecutables.findOnPath("gdb"), resolved) else assertNull(resolved)
        } finally {
            directory.toFile().deleteRecursively()
        }
    }
}
