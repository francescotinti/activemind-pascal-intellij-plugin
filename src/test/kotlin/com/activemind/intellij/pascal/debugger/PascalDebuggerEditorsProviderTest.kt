package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.lang.PascalLanguage
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.xdebugger.XDebuggerUtil
import com.intellij.xdebugger.evaluation.EvaluationMode

/** The expression editor speaks Pascal and keeps the text it is given (1.37.0). */
class PascalDebuggerEditorsProviderTest : BasePlatformTestCase() {

    fun testTheFileTypeIsPascal() {
        assertEquals(PascalFileType, PascalDebuggerEditorsProvider().fileType)
    }

    fun testADocumentCarriesTheExpression() {
        val expression = XDebuggerUtil.getInstance().createExpression("I + 1", PascalLanguage, null, EvaluationMode.EXPRESSION)
        val document = PascalDebuggerEditorsProvider().createDocument(project, expression, null, EvaluationMode.EXPRESSION)
        assertEquals("I + 1", document.text)
    }
}
