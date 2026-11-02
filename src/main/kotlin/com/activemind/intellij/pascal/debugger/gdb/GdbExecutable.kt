package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.toolchain.PascalExecutables
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import java.nio.file.Files
import java.nio.file.Path

/**
 * Which gdb the debugger runs (1.37.0).
 *
 * The setting wins when it names an executable; otherwise the `gdb` on PATH, found the way every other
 * toolchain program is found. A setting that names a file that is not executable is ignored rather than
 * reported here: the runner reports "GDB was not found" with the setting's location, which is where the
 * user fixes either case.
 */
object GdbExecutable {

    const val PROGRAM_NAME = "gdb"

    fun resolve(state: PascalToolchainState): Path? =
        configured(state) ?: PascalExecutables.findOnPath(PROGRAM_NAME)

    private fun configured(state: PascalToolchainState): Path? =
        state.gdbExecutablePath.trim()
            .takeIf { it.isNotEmpty() }
            ?.let { runCatching { Path.of(it) }.getOrNull() }
            ?.takeIf { Files.isExecutable(it) }
}
