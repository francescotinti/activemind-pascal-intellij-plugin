package com.activemind.intellij.pascal.completion

import com.intellij.testFramework.utils.parameterInfo.MockCreateParameterInfoContext
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalParameterInfoTest : BasePlatformTestCase() {

    /** Signatures the handler would show at the caret. */
    private fun signaturesAtCaret(text: String): List<String> {
        myFixture.configureByText("Test.pas", text)
        val handler = PascalParameterInfoHandler()
        val context = MockCreateParameterInfoContext(myFixture.editor, myFixture.file)
        handler.findElementForParameterInfo(context) ?: return emptyList()
        return context.itemsToShow.orEmpty().mapNotNull { item ->
            (item as? com.activemind.intellij.pascal.psi.PascalRoutineDecl)
                ?.routineHeading?.text?.replace(Regex("\\s+"), " ")
        }
    }

    fun testShowsParametersOfCalledRoutine() {
        val signatures = signaturesAtCaret(
            """
            program P;
            procedure Show(Value: Integer; const Caption: string);
            begin
            end;
            begin
              Show(<caret>);
            end.
            """.trimIndent()
        )
        assertTrue("expected the routine signature, got $signatures", signatures.isNotEmpty())
        assertTrue("must include the parameters: $signatures",
            signatures.any { it.contains("Value") && it.contains("Caption") })
    }

    fun testShowsAllOverloads() {
        val signatures = signaturesAtCaret(
            """
            program P;
            procedure Add(A: Integer);
            begin
            end;
            procedure Add(A, B: Integer);
            begin
            end;
            begin
              Add(<caret>);
            end.
            """.trimIndent()
        )
        assertEquals("both overloads must be offered, got $signatures", 2, signatures.size)
    }

    fun testNoInfoOutsideAnArgumentList() {
        val signatures = signaturesAtCaret(
            """
            program P;
            begin
              <caret>
            end.
            """.trimIndent()
        )
        assertTrue("nothing to show outside a call: $signatures", signatures.isEmpty())
    }
}
