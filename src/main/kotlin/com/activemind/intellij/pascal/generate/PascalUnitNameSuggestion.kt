package com.activemind.intellij.pascal.generate

/**
 * Keeps the unit name following the class name, until the user types a unit name of their own.
 *
 * A field that keeps overwriting what was typed is worse than no suggestion, so the following has to
 * stop on the first real keystroke — and telling a real keystroke from our own write is the whole
 * difficulty. `JTextField.setText` fires a **remove** event (empty text) before the insert, so a
 * listener that treats every change as typing sees an empty string, concludes the user cleared the
 * field, and stops following. 1.15.0 shipped exactly that: typing `TClienteStrano` froze the
 * suggestion at the second character and showed `UC`.
 *
 * Hence [applying], which brackets our own write. It lives here, in a plain object, rather than in the
 * dialog: the interaction between the two listeners is the part that was wrong, and a `DialogWrapper`
 * cannot be constructed in a light test — so logic left in the dialog is logic that ships untested.
 */
internal class PascalUnitNameSuggestion {

    var unitName: String = ""
        private set

    private var handEdited = false
    private var applying = false

    /**
     * The class name changed. Returns the text to push into the unit field, or null to leave it alone.
     */
    fun classNameChanged(className: String): String? {
        if (handEdited) return null
        unitName = className.trim()
            .takeIf { it.isNotEmpty() }
            ?.let { PascalNewClass.suggestUnitName(it) }
            .orEmpty()
        return unitName
    }

    /** Brackets a programmatic write so the field's own listener does not mistake it for typing. */
    fun <T> applying(write: () -> T): T {
        applying = true
        return try {
            write()
        } finally {
            applying = false
        }
    }

    /** The unit field changed. Real typing stops the following; our own write does not. */
    fun unitNameChanged(text: String) {
        if (applying) return
        handEdited = true
        unitName = text
    }

    /** Whether the user has taken the unit name over. Exposed for tests and for the preview. */
    val isHandEdited: Boolean get() = handEdited
}
