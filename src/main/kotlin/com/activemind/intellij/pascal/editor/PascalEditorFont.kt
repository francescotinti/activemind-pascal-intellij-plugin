package com.activemind.intellij.pascal.editor

import java.awt.GraphicsEnvironment
import java.util.Locale

/**
 * Which font Pascal files are shown in.
 *
 * The classic Object Pascal look — the one Turbo Pascal, Delphi and Lazarus all inherited — is Courier
 * New, with Lucida Console as the usual stand-in. Neither is installed everywhere: Courier New ships
 * with Microsoft's software and Lucida Console is Windows-only. So this is a *preference order*
 * resolved against the fonts the machine actually has, and it resolves to **nothing** when none of them
 * is present rather than naming a font that would silently fall back to something arbitrary.
 */
object PascalEditorFont {

    /**
     * In order of preference. The first two are what the classic look asks for; the rest are the
     * monospaced fonts that are actually present on Linux and macOS, so the setting still does
     * something there instead of quietly doing nothing.
     */
    val PREFERRED: List<String> = listOf(
        "Courier New",
        "Lucida Console",
        // Metric-compatible with Courier New by design, which is why it outranks the more common
        // DejaVu Sans Mono: on a machine without the first two it is the closest thing to them.
        "Liberation Mono",
        "DejaVu Sans Mono",
        "Menlo",
        "Consolas",
        "Courier",
    )

    /** The font to use, or null to leave the editor alone. */
    fun resolve(configured: String, available: List<String> = installedFamilies()): String? {
        val explicit = configured.trim()
        if (explicit.isNotEmpty()) {
            available.firstOrNull { it.equals(explicit, ignoreCase = true) }?.let { return it }
        }
        return preferredFamily(available)
    }

    /** The first font of [PREFERRED] that [available] contains, or null. */
    fun preferredFamily(available: List<String>): String? {
        // Trimmed on both sides: font lists are inconsistent about padding, and the padded name is
        // not what the editor should be told to use.
        val byKey = available.map { it.trim() }.associateBy { it.lowercase(Locale.ROOT) }
        return PREFERRED.firstNotNullOfOrNull { byKey[it.lowercase(Locale.ROOT)] }
    }

    fun installedFamilies(): List<String> =
        GraphicsEnvironment.getLocalGraphicsEnvironment().availableFontFamilyNames.toList()
}
