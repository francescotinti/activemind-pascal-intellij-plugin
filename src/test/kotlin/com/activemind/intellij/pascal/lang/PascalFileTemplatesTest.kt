package com.activemind.intellij.pascal.lang

import com.intellij.ide.fileTemplates.FileTemplateManager
import com.intellij.ide.fileTemplates.FileTemplateUtil
import com.intellij.psi.PsiFile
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

    /**
     * Renders through the path the IDE actually uses when someone picks File | New.
     *
     * Not `FileTemplate.getText()`: that leaves an undefined Velocity reference alone, while creating a
     * file strips it. Every `{${'$'}mode …}` in these templates is such a reference, so the cheaper call
     * reported skeletons that were correct and the IDE wrote `{ objfpc}{+}` into the file. The test has
     * to travel the same road as the feature.
     */
    private fun render(templateName: String, fileName: String): String {
        val template = FileTemplateManager.getInstance(project).getInternalTemplate(templateName)
        val directory = myFixture.psiManager.findDirectory(myFixture.tempDirFixture.findOrCreateDir("t${counter++}"))!!
        val properties = Properties().apply { setProperty("NAME", fileName) }
        val created = com.intellij.openapi.application.WriteAction.compute<PsiFile, Exception> {
            FileTemplateUtil.createFromTemplate(template, fileName, properties, directory) as PsiFile
        }
        return created.text
    }

    private var counter = 0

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
            val rendered = render(it, "X")
            assertTrue("$it must state its mode, got: $rendered", rendered.contains("{\$mode objfpc}"))
        }
    }

    /**
     * A Blaise project gets Blaise skeletons: the same two kinds without `{$mode}`, which that compiler
     * does not have. `PascalFileTemplates` is what File | New and New Class ask.
     */
    fun testTheSkeletonsOfABlaiseProjectHaveNoMode() {
        val settings = com.activemind.intellij.pascal.toolchain.PascalToolchainSettings.getInstance(project)
        assertEquals("Pascal Unit", PascalFileTemplates.unit(project))
        assertEquals("Pascal Program", PascalFileTemplates.program(project))
        settings.state.compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE.name
        try {
            listOf(PascalFileTemplates.unit(project) to "unit X;", PascalFileTemplates.program(project) to "program X;").forEach { (name, heading) ->
                val rendered = render(name, "X")
                assertTrue(rendered, rendered.startsWith(heading))
                assertFalse("$name: $rendered", rendered.contains("mode"))
            }
        } finally {
            settings.state.compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.FPC.name
        }
    }
}
