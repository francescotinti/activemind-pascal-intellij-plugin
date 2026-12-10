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

    private fun compiler(kind: com.activemind.intellij.pascal.toolchain.PascalCompilerKind) {
        com.activemind.intellij.pascal.toolchain.PascalToolchainSettings.getInstance(project).state.compilerKind = kind.name
        com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    private fun expanded(fileName: String, text: String): String {
        myFixture.configureByText(fileName, text)
        myFixture.performEditorAction("ExpandLiveTemplateByTab")
        com.intellij.openapi.command.WriteCommandAction.runWriteCommandAction(project) {
            com.intellij.codeInsight.template.impl.TemplateManagerImpl.getTemplateState(myFixture.editor)?.gotoEnd(false)
        }
        return myFixture.file.text
    }

    /**
     * In a Blaise project the same abbreviations write Blaise (ADR-0005): no `{$mode}`, which that compiler
     * ignores, and `Int32` where Free Pascal's skeleton says `Integer` — "Unknown type 'Integer'" on 0.16.2.
     */
    fun testInABlaiseProjectTheSkeletonsAreBlaise() {
        compiler(com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE)
        try {
            val unit = expanded("U.pas", "unit<caret>")
            assertFalse(unit, unit.contains("mode"))
            assertTrue(unit, unit.contains("interface") && unit.contains("implementation"))

            val function = expanded("F.pas", "program P;\nfunc<caret>\nbegin\nend.")
            assertTrue(function, function.contains("function Compute(") && function.contains("): Int32;"))
            assertFalse(function, function.contains("Integer"))

            val property = expanded("C.pas", "program P;\ntype\n  TFoo = class\n    prop<caret>\n  end;\nbegin\nend.")
            assertTrue(property, property.contains("property Value: Int32 read FValue write FValue;"))

            val shared = expanded("T.pas", "program P;\nbegin\n  tryf<caret>\nend.")
            assertTrue("the ones that do not differ are the same templates", shared.contains("finally"))
        } finally {
            compiler(com.activemind.intellij.pascal.toolchain.PascalCompilerKind.FPC)
        }
    }

    fun testInAFreePascalProjectTheFunctionSkeletonIsFreePascal() {
        val function = expanded("F.pas", "program P;\nfunc<caret>\nbegin\nend.")

        assertTrue(function, function.contains("): Integer;"))
    }
}
