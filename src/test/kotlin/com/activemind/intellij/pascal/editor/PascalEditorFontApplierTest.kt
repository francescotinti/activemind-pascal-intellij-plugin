package com.activemind.intellij.pascal.editor

import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The fixed font reaches Pascal editors and nothing else.
 *
 * The platform has no per-language font, so this works through a bound delegate of the colour scheme.
 * Two things therefore have to be checked rather than assumed: that a Pascal editor really ends up with
 * the font, and that no other editor — and no user scheme — is touched on the way.
 */
class PascalEditorFontApplierTest : BasePlatformTestCase() {

    private val settings get() = PascalEditorFontSettings.getInstance()
    private var originalUseFixedFont = true
    private var originalFamily = ""

    override fun setUp() {
        super.setUp()
        originalUseFixedFont = settings.useFixedFont
        originalFamily = settings.fontFamily
    }

    override fun tearDown() {
        try {
            settings.useFixedFont = originalUseFixedFont
            settings.fontFamily = originalFamily
        } finally {
            super.tearDown()
        }
    }

    private fun fontOfEditorFor(fileName: String, text: String): String {
        myFixture.configureByText(fileName, text)
        val editor = myFixture.editor as EditorEx
        PascalEditorFontApplier().applyTo(editor)
        return editor.colorsScheme.editorFontName
    }

    fun testAPascalEditorGetsThePreferredFont() {
        settings.useFixedFont = true
        settings.fontFamily = ""
        val expected = PascalEditorFont.resolve("")

        val actual = fontOfEditorFor("Demo.pas", "program Demo; begin end.")

        if (expected == null) {
            return // no suitable font installed on this machine; nothing to assert
        }
        assertEquals(expected, actual)
    }

    fun testAnExplicitlyConfiguredFontIsUsed() {
        val installed = PascalEditorFont.installedFamilies()
        val chosen = installed.firstOrNull { it.equals("JetBrains Mono", ignoreCase = true) }
            ?: installed.firstOrNull()
            ?: return
        settings.useFixedFont = true
        settings.fontFamily = chosen

        assertEquals(chosen, fontOfEditorFor("Demo.pas", "program Demo; begin end."))
    }

    /**
     * Compared against the **global scheme's** font, not against a reading taken before the call.
     *
     * The plugin's startup activity is live inside the fixture and restyles editors as they are created,
     * so a "before" reading is already an "after" one: the first version of these two tests compared a
     * value with itself and passed against a deliberately broken applier. An editor that was left alone
     * is one showing what everybody else shows.
     */
    fun testANonPascalEditorIsLeftAlone() {
        settings.useFixedFont = true
        settings.fontFamily = ""
        val ordinary = globalFontName()
        if (PascalEditorFont.resolve("") == ordinary) return // cannot tell the two apart here

        myFixture.configureByText("notes.txt", "not Pascal")
        val editor = myFixture.editor as EditorEx
        PascalEditorFontApplier().applyTo(editor)

        assertEquals("only Pascal files are restyled", ordinary, editor.colorsScheme.editorFontName)
    }

    fun testTurningTheOptionOffLeavesTheEditorAlone() {
        settings.useFixedFont = false
        val ordinary = globalFontName()
        if (PascalEditorFont.resolve("") == ordinary) return

        myFixture.configureByText("Demo.pas", "program Demo; begin end.")
        val editor = myFixture.editor as EditorEx
        PascalEditorFontApplier().applyTo(editor)

        assertEquals("the option is off, so nothing is overridden", ordinary, editor.colorsScheme.editorFontName)
    }

    private fun globalFontName(): String =
        com.intellij.openapi.editor.colors.EditorColorsManager.getInstance().globalScheme.editorFontName

    /** The user's own scheme must not be edited — only the editor's delegate of it. */
    fun testTheGlobalSchemeIsNotModified() {
        settings.useFixedFont = true
        settings.fontFamily = ""
        val globalScheme = com.intellij.openapi.editor.colors.EditorColorsManager.getInstance().globalScheme
        val before = globalScheme.editorFontName

        fontOfEditorFor("Demo.pas", "program Demo; begin end.")

        assertEquals("the global scheme must be untouched", before, globalScheme.editorFontName)
    }
}
