package com.activemind.intellij.pascal.editor.colors

import com.activemind.intellij.pascal.editor.highlighting.PascalSyntaxHighlighter
import com.intellij.openapi.editor.DefaultLanguageHighlighterColors
import com.intellij.openapi.editor.colors.EditorColorsManager
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.editor.markup.TextAttributes
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.awt.Font

/**
 * Keywords are bold, the way every Pascal editor since Turbo Pascal has shown them.
 *
 * Asserted on what the **editor** produces, not on a single attribute key: a token's appearance is the
 * merge of every key it maps to, and the whole point here is that the colour comes from one key and the
 * style from another. Checking the keys separately would be checking my model of the merge instead of
 * the merge.
 *
 * The colour is the part at risk. A key contributed through `additionalTextAttributes` replaces what it
 * inherits, so an earlier attempt produced bold keywords with no colour at all.
 */
class PascalKeywordStyleTest : BasePlatformTestCase() {

    private val source = """
        unit Demo;
        interface
        type
          TPerson = record
            Name: string;
          end;
        procedure Greet;
        implementation
        procedure Greet;
        begin
        end;
        end.
    """.trimIndent()

    private var originalScheme: com.intellij.openapi.editor.colors.EditorColorsScheme? = null

    override fun setUp() {
        super.setUp()
        originalScheme = EditorColorsManager.getInstance().globalScheme
    }

    override fun tearDown() {
        try {
            originalScheme?.let { EditorColorsManager.getInstance().setGlobalScheme(it) }
        } finally {
            super.tearDown()
        }
    }

    /**
     * Runs the assertions under a **named** scheme.
     *
     * Under the ambient one they proved nothing: the light scheme already makes keywords bold, so the
     * whole contribution could be deleted and every assertion still passed. Darcula is where the
     * difference exists.
     */
    private fun underScheme(name: String, assertions: () -> Unit) {
        val scheme = EditorColorsManager.getInstance().getScheme(name) ?: return
        EditorColorsManager.getInstance().setGlobalScheme(scheme)
        assertions()
    }

    /**
     * A distinct file per scheme: an editor keeps the scheme it was created with, so reusing one after
     * switching schemes reports the previous scheme's colours — which is how this test first "failed"
     * against perfectly good code.
     */
    private fun attributesOf(word: String, fileName: String = "Demo.pas"): TextAttributes {
        myFixture.configureByText(fileName, source)
        val offset = source.indexOf(word).also { assertTrue("'$word' is not in the fixture", it >= 0) }
        val editor = myFixture.editor as EditorEx
        return editor.highlighter.createIterator(offset).textAttributes
    }

    fun testTheKeywordsAreBold() {
        listOf("Default", "Darcula").forEach { schemeName ->
            underScheme(schemeName) {
                listOf("unit", "interface", "type", "record", "procedure", "implementation", "begin")
                    .forEach {
                        assertEquals(
                            "'$it' must be bold in $schemeName",
                            Font.BOLD,
                            attributesOf(it, "Demo_${schemeName}_$it.pas").fontType,
                        )
                    }
            }
        }
    }

    fun testTheSchemeKeepsDecidingTheColour() {
        listOf("Default", "Darcula").forEach { schemeName ->
            underScheme(schemeName) {
                val expected = EditorColorsManager.getInstance().globalScheme
                    .getAttributes(DefaultLanguageHighlighterColors.KEYWORD)
                    .foregroundColor

                assertEquals(
                    "bold must not cost the keyword its colour in $schemeName",
                    expected,
                    attributesOf("procedure", "Colour_$schemeName.pas").foregroundColor,
                )
            }
        }
    }

    /** Bold everywhere would be worse than bold nowhere. */
    fun testNothingElseIsBold() {
        assertFalse("an identifier must not be bold", attributesOf("TPerson").fontType == Font.BOLD)
        assertFalse("a string type name must not be bold", attributesOf("Name").fontType == Font.BOLD)
    }

    fun testTheStyleKeyCarriesNoColourOfItsOwn() {
        val style = EditorColorsManager.getInstance().globalScheme
            .getAttributes(PascalSyntaxHighlighter.KEYWORD_STYLE)

        assertNull(
            "the style key must contribute style only, or it would override the scheme's colour",
            style?.foregroundColor,
        )
    }
}
