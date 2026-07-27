package com.activemind.intellij.pascal.lang

import com.intellij.ide.fileTemplates.FileTemplateManager
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.util.Properties

/**
 * The templates behind File | New (CLAUDE.md §13.1 level 1, which asks for unit and program skeletons).
 *
 * Every template is rendered and then **parsed**: a skeleton that does not compile is worse than no
 * skeleton, and a unit whose name does not match its file name is a compile error in Free Pascal.
 */
class PascalFileTemplatesTest : BasePlatformTestCase() {

    private fun render(templateName: String, fileName: String): String {
        val template = FileTemplateManager.getInstance(project).getInternalTemplate(templateName)
        val properties = Properties().apply { setProperty("NAME", fileName) }
        return template.getText(properties)
    }

    private fun assertParsesCleanly(fileName: String, text: String) {
        val file = myFixture.configureByText(fileName, text)
        val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }
        assertEquals("the generated file must parse: \n$text", emptyList<String>(), errors)
    }

    fun testTheUnitTemplateProducesACompilableUnitNamedAfterItsFile() {
        val text = render("Pascal Unit", "MathUtils")

        assertTrue("the unit must be named after the file: $text", text.contains("unit MathUtils;"))
        assertTrue("interface section", text.contains("interface"))
        assertTrue("implementation section", text.contains("implementation"))
        assertParsesCleanly("MathUtils.pas", text)
    }

    fun testTheProgramTemplateProducesARunnableProgram() {
        val text = render("Pascal Program", "Demo")

        assertTrue("the program must be named after the file: $text", text.contains("program Demo;"))
        assertParsesCleanly("Demo.lpr", text)
    }

    fun testTheIncludeTemplateIsAFragmentWithoutAUnitHeader() {
        val text = render("Pascal Include", "Shared")

        assertFalse("an include is a fragment, not a unit: $text", text.contains("unit "))
        assertParsesCleanly("Shared.inc", text)
    }

    /** The skeletons declare a mode, because objfpc and Delphi differ from the compiler's default. */
    fun testTheSkeletonsPinTheirDialect() {
        listOf("Pascal Unit", "Pascal Program").forEach {
            assertTrue("$it must state its mode", render(it, "X").contains("{\$mode objfpc}"))
        }
    }
}
