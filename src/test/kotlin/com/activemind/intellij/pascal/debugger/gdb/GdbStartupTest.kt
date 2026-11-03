package com.activemind.intellij.pascal.debugger.gdb

import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Path

/**
 * The startup list is what ships (`PascalDebugLauncher`) and what the integration test configures GDB with;
 * these are the properties of the list itself that a defect has already depended on.
 */
class GdbStartupTest {

    private val commands = GdbStartup.commands(Path.of("/tmp/demo"), Path.of("/tmp"), "", null).map { it.text }

    /**
     * 1.41.3: in `language auto` GDB parses a breakpoint condition in the language of the enclosing block,
     * which for an fpc program is not Pascal — `Pos = 3` became an assignment that stopped on every hit with
     * `Pos` forced to 3. The language is pinned to Pascal before any breakpoint can be registered, and the
     * command is required: without it every GDB-side condition is wrong.
     */
    @Test
    fun theLanguageIsPinnedToPascalBeforeTheProgramIsLoaded() {
        val language = commands.indexOf("-gdb-set language pascal")
        val file = commands.indexOfFirst { it.startsWith("-file-exec-and-symbols") }
        assertTrue(commands.toString(), language >= 0)
        assertTrue("pinned before the program is loaded", language < file)
        assertTrue(GdbStartup.commands(Path.of("/tmp/demo"), Path.of("/tmp"), "", null).first { it.text == "-gdb-set language pascal" }.required)
    }
}
