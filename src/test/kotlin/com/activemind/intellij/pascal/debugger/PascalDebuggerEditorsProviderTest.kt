package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.PsiDocumentManager
import com.intellij.testFramework.LightVirtualFile
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.evaluation.EvaluationMode

/**
 * The expression editor speaks Pascal and keeps the text it is given (1.37.0); since 1.43.0 its document is
 * a code fragment resolved at the position's line.
 */
class PascalDebuggerEditorsProviderTest : BasePlatformTestCase() {

    private val program = """
        program demo;
        var N: Integer;
        begin
          N := 1; // anchor
          WriteLn(N);
        end.
    """.trimIndent()

    private fun expression(text: String) = XDebuggerUtil.getInstance().createExpression(text, PascalLanguage, null, EvaluationMode.EXPRESSION)

    fun testTheFileTypeIsPascal() {
        assertEquals(PascalFileType, PascalDebuggerEditorsProvider().fileType)
    }

    fun testADocumentCarriesTheExpression() {
        val document = PascalDebuggerEditorsProvider().createDocument(project, expression("I + 1"), null as XSourcePosition?, EvaluationMode.EXPRESSION)
        assertEquals("I + 1", document.text)
        val psi = PsiDocumentManager.getInstance(project).getPsiFile(document)
        assertTrue("a Pascal file even without a position", psi is PascalFile)
        assertNull("no position, no context", (psi as PascalFile).fragmentContext)
    }

    fun testTheDocumentIsAFragmentResolvedAtThePositionsLine() {
        val file = myFixture.configureByText("demo.pas", program)
        val anchorLine = program.lines().indexOfFirst { it.contains("// anchor") }
        val position = XDebuggerUtil.getInstance().createPosition(file.virtualFile, anchorLine)!!
        val document = PascalDebuggerEditorsProvider().createDocument(project, expression("N + 1"), position, EvaluationMode.EXPRESSION)
        assertEquals("N + 1", document.text)

        val fragment = PsiDocumentManager.getInstance(project).getPsiFile(document) as PascalFile
        val expectedContext = file.findElementAt(program.indexOf("// anchor"))
        assertEquals("the context is the leaf at the last non-blank character of the line", expectedContext, fragment.fragmentContext)
        assertEquals(expectedContext, fragment.context)
        assertTrue(fragment.virtualFile is LightVirtualFile)
        assertTrue("event system on: the document maps back to the file", fragment.isPhysical)

        // Typing in the field re-parses the same instance: the context survives.
        WriteCommandAction.runWriteCommandAction(project) { document.insertString(document.textLength, " * 2") }
        PsiDocumentManager.getInstance(project).commitDocument(document)
        assertSame(fragment, PsiDocumentManager.getInstance(project).getPsiFile(document))
        assertEquals("N + 1 * 2", fragment.text)
        assertEquals(expectedContext, fragment.fragmentContext)
    }
}
