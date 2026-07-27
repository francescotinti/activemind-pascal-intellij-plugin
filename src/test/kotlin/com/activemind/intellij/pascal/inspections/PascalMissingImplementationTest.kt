package com.activemind.intellij.pascal.inspections

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Missing implementation (§17.1 point 4) and its "Implement Methods" fix (§14.4).
 */
class PascalMissingImplementationTest : BasePlatformTestCase() {

    private fun enable() = myFixture.enableInspections(PascalMissingImplementationInspection())

    private fun warnings(): List<String> =
        myFixture.doHighlighting().mapNotNull { it.description }.filter { it.contains("no implementation") }

    fun testAnUnimplementedRoutineIsReported() {
        enable()
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            function Missing: Integer;
            implementation
            end.
            """.trimIndent()
        )
        assertEquals(1, warnings().size)
    }

    fun testAnImplementedRoutineIsNotReported() {
        enable()
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            function Present: Integer;
            implementation
            function Present: Integer;
            begin
              Result := 1;
            end;
            end.
            """.trimIndent()
        )
        assertTrue("nothing to report: ${warnings()}", warnings().isEmpty())
    }

    /**
     * §20.6: never pair by name alone. Two overloads share a name, and matching on it would let one
     * implementation silence the other's warning.
     */
    fun testOverloadsAreMatchedByArityNotJustName() {
        enable()
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            function Add(A: Integer): Integer;
            function Add(A, B: Integer): Integer;
            implementation
            function Add(A: Integer): Integer;
            begin
              Result := A;
            end;
            end.
            """.trimIndent()
        )
        assertEquals("the two-parameter overload is still missing", 1, warnings().size)
    }

    /** The implementation may arrive from an include, which is not composed yet (§20.5). */
    fun testSilentInAFileUsingIncludesOrDirectives() {
        enable()
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            function Missing: Integer;
            implementation
            {${'$'}I bodies.inc}
            end.
            """.trimIndent()
        )
        assertTrue("an include may carry the body: ${warnings()}", warnings().isEmpty())
    }

    fun testTheFixGeneratesABodyWithTheSameSignature() {
        enable()
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            function Ad<caret>d(const A, B: Integer): Integer;
            implementation
            end.
            """.trimIndent()
        )
        val fix = myFixture.getAvailableIntention("Generate implementation")
        assertNotNull("the fix must be offered", fix)
        myFixture.launchAction(fix!!)

        val text = myFixture.file.text
        // The heading is copied verbatim, so modifiers survive: a rebuilt one would drop `const`.
        assertTrue("the generated heading keeps its modifiers:\n$text",
            text.contains("function Add(const A, B: Integer): Integer;"))
        assertTrue("with an empty body:\n$text", Regex("begin\\s*end;").containsMatchIn(text))
    }

    fun testTheWarningIsGoneAfterTheFix() {
        enable()
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            function Miss<caret>ing: Integer;
            implementation
            end.
            """.trimIndent()
        )
        myFixture.launchAction(myFixture.getAvailableIntention("Generate implementation")!!)
        assertTrue("the fix must actually resolve the problem: ${warnings()}", warnings().isEmpty())
    }
}
