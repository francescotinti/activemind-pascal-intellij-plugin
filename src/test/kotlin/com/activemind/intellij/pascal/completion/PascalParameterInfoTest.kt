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

    /**
     * What the popup actually says.
     *
     * The signatures above assert which routines are offered; this asserts the text the user reads,
     * which is what `PascalTypedHandler` now brings up as soon as `(` is typed. The passing mode is the
     * part a caller cannot infer from the call site, so its survival into the popup is the point.
     */
    private fun presentationAt(text: String): String {
        myFixture.configureByText("Test.pas", text)
        val handler = PascalParameterInfoHandler()
        val context = MockCreateParameterInfoContext(myFixture.editor, myFixture.file)
        val argumentList = handler.findElementForParameterInfo(context)
        assertNotNull("the call under the caret must be recognised", argumentList)

        val items = context.itemsToShow.orEmpty()
        assertTrue("at least one candidate must be offered", items.isNotEmpty())

        val ui = com.intellij.testFramework.utils.parameterInfo.MockParameterInfoUIContext(argumentList)
        handler.updateUI(items.first() as com.activemind.intellij.pascal.psi.PascalRoutineDecl, ui)
        return ui.text
    }

    fun testTheModesAndDefaultsAreShown() {
        val presented = presentationAt(
            """
            program P;
            procedure Pad(var Value: AnsiString; Width: Integer = 10);
            begin
            end;
            begin
              Pad(<caret>);
            end.
            """.trimIndent()
        )

        assertEquals("var Value: AnsiString, Width: Integer = 10", presented)
    }

    fun testARoutineWithoutParametersSaysSo() {
        val presented = presentationAt(
            """
            program P;
            procedure Announce;
            begin
            end;
            begin
              Announce(<caret>);
            end.
            """.trimIndent()
        )

        assertEquals("<no parameters>", presented)
    }

    /** A method reached through a receiver is found the same way a free routine is. */
    fun testAMethodCallIsRecognised() {
        val presented = presentationAt(
            """
            program P;
            type
              TThing = class
                procedure Run(Times: Integer);
              end;
            var
              T: TThing;
            begin
              T.Run(<caret>);
            end.
            """.trimIndent()
        )

        assertEquals("Times: Integer", presented)
    }
}
