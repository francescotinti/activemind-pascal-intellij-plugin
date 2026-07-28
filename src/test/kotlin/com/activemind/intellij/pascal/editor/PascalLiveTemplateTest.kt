package com.activemind.intellij.pascal.editor

import com.intellij.codeInsight.template.impl.TemplateSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The shipped live templates (CLAUDE.md §13.1 level 1).
 *
 * Asserted rather than eyeballed because the template file is data, and data with a typo in its context
 * id is silently inert: the abbreviation simply never expands, and nothing anywhere reports why.
 */
class PascalLiveTemplateTest : BasePlatformTestCase() {

    private fun template(abbreviation: String) =
        TemplateSettings.getInstance().getTemplate(abbreviation, "Object Pascal")

    fun testTheTemplatesAreRegistered() {
        listOf("beg", "ifb", "fori", "whileb", "repeat", "casof", "tryf", "trye",
               "proc", "func", "cls", "rec", "prop", "propro", "unit", "wr")
            .forEach { assertNotNull("template '$it' must be registered", template(it)) }
    }

    /**
     * Behaviour, not the context object.
     *
     * The context type's id comes from the extension point, not from its constructor, so an instance
     * built by hand is not the one the IDE consults — asserting on it tests nothing. What matters is
     * whether the abbreviation expands where it should and stays a word where it should not.
     */
    fun testAnAbbreviationInsideACommentStaysAWord() {
        myFixture.configureByText("C.pas", "program P;\n// tryf<caret>\nbegin\nend.")
        val before = myFixture.file.text
        myFixture.performEditorAction("ExpandLiveTemplateByTab")

        assertEquals("a comment is prose, not code", before, myFixture.file.text)
    }

    fun testAnAbbreviationInsideAStringStaysAWord() {
        myFixture.configureByText("S.pas", "program P;\nbegin\n  WriteLn('tryf<caret>');\nend.")
        val before = myFixture.file.text
        myFixture.performEditorAction("ExpandLiveTemplateByTab")

        assertEquals("a string literal is what the program prints", before, myFixture.file.text)
    }

    fun testExpandingATemplateWritesPascal() {
        myFixture.configureByText(
            "T.pas",
            """
            program P;
            begin
              tryf<caret>
            end.
            """.trimIndent(),
        )
        myFixture.performEditorAction("ExpandLiveTemplateByTab")

        val text = myFixture.file.text
        assertTrue("try and finally must both appear:\n$text",
            text.contains("try") && text.contains("finally") && text.contains("end;"))
    }

    /** The unit skeleton carries compiler directives, whose `$` has to survive the template engine. */
    fun testTheUnitSkeletonKeepsItsDirectives() {
        myFixture.configureByText("U.pas", "unit<caret>")
        myFixture.performEditorAction("ExpandLiveTemplateByTab")

        val text = myFixture.file.text
        assertTrue("the mode directive must be intact:\n$text", text.contains("{\$mode objfpc}"))
        assertTrue("the H directive must be intact:\n$text", text.contains("{\$H+}"))
    }
}
