package com.activemind.intellij.pascal.toolchain

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Parsing Free Pascal's diagnostics (CLAUDE.md §15.8).
 *
 * Every fixture below is verbatim output from fpc 3.2.3, captured by compiling programs that provoke
 * each shape. FPC emits **three** different ones — with `(line,col)`, with `(line)` only, and with no
 * position at all — so a pattern that insists on a column silently drops the summary lines that tell
 * the user the build stopped.
 */
class PascalCompilerOutputParserTest {

    private val parser = PascalCompilerOutputParser

    @Test
    fun parsesErrorWithLineAndColumn() {
        val message = parser.parse("""errs.pas(7,11) Error: Identifier not found "Somma"""")

        assertEquals(PascalSeverity.ERROR, message?.severity)
        assertEquals("errs.pas", message?.file)
        assertEquals(7, message?.line)
        assertEquals(11, message?.column)
        assertEquals("""Identifier not found "Somma"""", message?.message)
    }

    @Test
    fun parsesWarning() {
        val message = parser.parse(
            """errs.pas(8,17) Warning: Variable "Uninit" does not seem to be initialized"""
        )
        assertEquals(PascalSeverity.WARNING, message?.severity)
        assertEquals(8, message?.line)
        assertEquals(17, message?.column)
    }

    @Test
    fun parsesNote() {
        val message = parser.parse("""nh.pas(4,3) Note: Local variable "Unused" not used""")
        assertEquals(PascalSeverity.NOTE, message?.severity)
        assertEquals(4, message?.line)
        assertEquals(3, message?.column)
    }

    /** `Fatal` with a line but NO column — the shape a column-requiring pattern loses. */
    @Test
    fun parsesFatalWithLineButNoColumn() {
        val message = parser.parse("errs.pas(10) Fatal: There were 1 errors compiling module, stopping")

        assertEquals(PascalSeverity.FATAL, message?.severity)
        assertEquals("errs.pas", message?.file)
        assertEquals(10, message?.line)
        assertNull("this shape carries no column", message?.column)
    }

    @Test
    fun parsesMessageWithNoPositionAtAll() {
        val message = parser.parse("Fatal: Compilation aborted")

        assertEquals(PascalSeverity.FATAL, message?.severity)
        assertNull(message?.file)
        assertNull(message?.line)
        assertEquals("Compilation aborted", message?.message)
    }

    @Test
    fun parsesHintWithoutPosition() {
        val message = parser.parse("Hint: Start of reading config file /etc/fpc.cfg")
        assertEquals(PascalSeverity.HINT, message?.severity)
        assertEquals("Start of reading config file /etc/fpc.cfg", message?.message)
    }

    /** The driver's own failure line, which mentions a path but is not a source diagnostic. */
    @Test
    fun parsesDriverError() {
        val message = parser.parse("Error: /usr/bin/ppcx64 returned an error exitcode")
        assertEquals(PascalSeverity.ERROR, message?.severity)
        assertNull("no source position, so nothing to navigate to", message?.line)
    }

    @Test
    fun ignoresBannerAndProgressLines() {
        listOf(
            "Free Pascal Compiler version 3.2.3 [2026/02/07] for x86_64",
            "Copyright (c) 1993-2024 by Florian Klaempfl and others",
            "Target OS: Linux for x86-64",
            "Compiling errs.pas",
            "Linking errs",
            "10 lines compiled, 0.0 sec",
            "",
        ).forEach { line ->
            assertNull("must not be read as a diagnostic: '$line'", parser.parse(line))
        }
    }

    /**
     * "Target OS: Linux..." begins with a word and a colon, exactly like a diagnostic.
     *
     * Only FPC's actual severities count, so an unknown leading word is not a diagnostic. Accepting
     * anything `Word:` would turn banner lines into build-view entries.
     */
    @Test
    fun doesNotTreatArbitraryWordColonAsASeverity() {
        assertNull(parser.parse("Something: not a severity"))
        assertNull(parser.parse("Target OS: Linux for x86-64"))
    }

    @Test
    fun keepsTheRawLineForDisplay() {
        val raw = """errs.pas(7,11) Error: Identifier not found "Somma""""
        assertEquals(raw, parser.parse(raw)?.rawLine)
    }

    @Test
    fun parsesAbsolutePathsIncludingOnesWithSpaces() {
        val message = parser.parse("/home/me/my project/src/main.pas(3,5) Error: Boom")

        assertEquals("/home/me/my project/src/main.pas", message?.file)
        assertEquals(3, message?.line)
        assertEquals(5, message?.column)
    }

    @Test
    fun parsesWindowsPathsWithADriveLetter() {
        val message = parser.parse("""C:\src\main.pas(12,4) Error: Boom""")

        assertEquals("""C:\src\main.pas""", message?.file)
        assertEquals(12, message?.line)
    }

    @Test
    fun severityNamesAreMatchedCaseInsensitively() {
        assertEquals(PascalSeverity.ERROR, parser.parse("a.pas(1,1) error: x")?.severity)
        assertEquals(PascalSeverity.FATAL, parser.parse("FATAL: x")?.severity)
    }

    /** A whole build's output, parsed as a stream, is the way the run configuration consumes it. */
    @Test
    fun parsesAWholeBuildOutput()  {
        val output = """
            Free Pascal Compiler version 3.2.3 [2026/02/07] for x86_64
            Copyright (c) 1993-2024 by Florian Klaempfl and others
            Target OS: Linux for x86-64
            Compiling errs.pas
            errs.pas(7,11) Error: Identifier not found "Somma"
            errs.pas(8,17) Warning: Variable "Uninit" does not seem to be initialized
            errs.pas(10) Fatal: There were 1 errors compiling module, stopping
            Fatal: Compilation aborted
            Error: /usr/bin/ppcx64 returned an error exitcode
        """.trimIndent()

        val messages = parser.parseAll(output.lineSequence())

        assertEquals("five diagnostics, banner and progress dropped", 5, messages.size)
        assertEquals(
            listOf(
                PascalSeverity.ERROR,
                PascalSeverity.WARNING,
                PascalSeverity.FATAL,
                PascalSeverity.FATAL,
                PascalSeverity.ERROR,
            ),
            messages.map { it.severity },
        )
        assertTrue("the build failed", messages.any { it.severity.isFailure })
        assertEquals(
            "only the positioned ones are navigable",
            3,
            messages.count { it.line != null },
        )
    }
}
