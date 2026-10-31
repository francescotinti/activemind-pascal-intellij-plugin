package com.activemind.intellij.pascal.generate

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The unit name follows the class name, and stops when the user takes over.
 *
 * A plain JVM test: this is the interaction between two text-field listeners, reduced to the object that
 * decides it, and it must not pay for starting the platform.
 *
 * The first test is the defect 1.15.0 shipped. Typing `TClienteStrano` showed `UC` — the suggestion
 * froze at the second character — because `JTextField.setText` fires a **remove** event with empty
 * text before the insert, and the unit field's listener read that empty string as the user clearing the
 * field. Every test here drives the model the way the dialog does, spurious remove event included,
 * because a model exercised only with tidy events would have passed while the dialog was broken.
 */
class PascalUnitNameSuggestionTest {

    /** What the dialog does on one keystroke in the class-name field, Swing's two events and all. */
    private fun PascalUnitNameSuggestion.typeClassName(text: String) {
        classNameChanged(text)?.let { suggested ->
            applying {
                // setText: remove first, then insert.
                unitNameChanged("")
                unitNameChanged(suggested)
            }
        }
    }

    /** What the dialog does when the user really types in the unit-name field. */
    private fun PascalUnitNameSuggestion.typeUnitName(text: String) = unitNameChanged(text)

    @Test
    fun `the suggestion follows every keystroke of the class name`() {
        val suggestion = PascalUnitNameSuggestion()

        "TClienteStrano".forEachIndexed { index, _ ->
            suggestion.typeClassName("TClienteStrano".substring(0, index + 1))
        }

        assertEquals(
            "the suggestion must follow to the end, not freeze at the second character",
            "UClienteStrano",
            suggestion.unitName,
        )
    }

    @Test
    fun `the programmatic write is not mistaken for typing`() {
        val suggestion = PascalUnitNameSuggestion()

        suggestion.typeClassName("TCliente")

        assertFalse("our own write must not count as the user taking over", suggestion.isHandEdited)
        assertEquals("UCliente", suggestion.unitName)
    }

    @Test
    fun `typing a unit name stops the following`() {
        val suggestion = PascalUnitNameSuggestion()
        suggestion.typeClassName("TCliente")

        suggestion.typeUnitName("Clienti")

        assertTrue(suggestion.isHandEdited)
        assertNull("the class name must no longer push anything", suggestion.classNameChanged("TClienteStrano"))
        assertEquals("the typed name survives", "Clienti", suggestion.unitName)
    }

    /**
     * Clearing the class name clears the suggestion, rather than leaving a stale one.
     *
     * A leftover `UCliente` under an empty class name is a dialog that offers to create a unit for a
     * class that is not being named.
     */
    @Test
    fun `an empty class name yields an empty suggestion`() {
        val suggestion = PascalUnitNameSuggestion()
        suggestion.typeClassName("TCliente")

        suggestion.typeClassName("")

        assertEquals("", suggestion.unitName)
    }

    @Test
    fun `the suggestion strips the T and keeps everything else`() {
        val suggestion = PascalUnitNameSuggestion()

        suggestion.typeClassName("TFatturaPro")
        assertEquals("UFatturaPro", suggestion.unitName)
    }

    /** `Cliente` without the `T` must not lose its first letter: `UCliente`, never `Uliente`. */
    @Test
    fun `a class name without the T prefix is not truncated`() {
        val suggestion = PascalUnitNameSuggestion()

        suggestion.typeClassName("Cliente")

        assertEquals("UCliente", suggestion.unitName)
    }

    /**
     * Deleting back to one character keeps following, because nothing was hand-edited.
     *
     * Backspacing through the class name is the commonest way to produce the empty-text event that
     * broke the original, so it is worth its own test rather than being assumed.
     */
    @Test
    fun `backspacing through the class name keeps the suggestion live`() {
        val suggestion = PascalUnitNameSuggestion()
        listOf("TCl", "TC", "T", "TF", "TFattura").forEach { suggestion.typeClassName(it) }

        assertEquals("UFattura", suggestion.unitName)
        assertFalse(suggestion.isHandEdited)
    }
}
