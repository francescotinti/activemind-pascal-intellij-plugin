package com.activemind.intellij.pascal.editor

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Choosing the editor font for Pascal files.
 *
 * The classic Object Pascal look is Courier New, with Lucida Console as the usual stand-in. Neither is
 * present everywhere — Courier New is a Microsoft font and Lucida Console is Windows-only — so the
 * choice is a *preference order* resolved against what the machine actually has, and it resolves to
 * nothing rather than to a font that is not installed.
 */
class PascalEditorFontTest {

    @Test
    fun `the first installed font in the preference order wins`() {
        assertEquals(
            "Courier New",
            PascalEditorFont.preferredFamily(listOf("Arial", "Courier New", "Lucida Console")),
        )
    }

    @Test
    fun `the fallback is used when the first choice is missing`() {
        assertEquals(
            "Lucida Console",
            PascalEditorFont.preferredFamily(listOf("Arial", "Lucida Console", "DejaVu Sans Mono")),
        )
    }

    /**
     * On Linux the stand-in is **Liberation Mono**, not whichever monospaced font comes first: it is
     * designed to be metric-compatible with Courier New, so it is the closest thing to what was asked
     * for. DejaVu Sans Mono is the next choice because it is installed almost everywhere.
     */
    @Test
    fun `a Linux machine without either gets the Courier-compatible substitute first`() {
        assertEquals(
            "Liberation Mono",
            PascalEditorFont.preferredFamily(listOf("DejaVu Sans Mono", "Liberation Mono", "Arial")),
        )
        assertEquals(
            "DejaVu Sans Mono",
            PascalEditorFont.preferredFamily(listOf("DejaVu Sans Mono", "Arial")),
        )
    }

    @Test
    fun `matching ignores case and surrounding space, as font lists are inconsistent`() {
        assertEquals("courier new", PascalEditorFont.preferredFamily(listOf(" courier new ")))
    }

    @Test
    fun `nothing suitable installed means no override, not a guess`() {
        assertNull(PascalEditorFont.preferredFamily(listOf("Arial", "Comic Sans MS")))
    }

    @Test
    fun `an explicitly configured font is used even when it is not in the preference order`() {
        assertEquals(
            "JetBrains Mono",
            PascalEditorFont.resolve(configured = "JetBrains Mono", available = listOf("JetBrains Mono", "Arial")),
        )
    }

    @Test
    fun `a configured font that is not installed falls back to the preference order`() {
        assertEquals(
            "Courier New",
            PascalEditorFont.resolve(configured = "Nonexistent Font", available = listOf("Courier New")),
        )
    }

    @Test
    fun `the preference order starts with the two fonts that were asked for`() {
        assertEquals(listOf("Courier New", "Lucida Console"), PascalEditorFont.PREFERRED.take(2))
        assertTrue(
            "the tail must be fonts that exist on Linux and macOS",
            PascalEditorFont.PREFERRED.containsAll(listOf("DejaVu Sans Mono", "Menlo")),
        )
    }
}
