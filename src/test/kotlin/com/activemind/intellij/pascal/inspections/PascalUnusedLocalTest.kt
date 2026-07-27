package com.activemind.intellij.pascal.inspections

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** Unused local variables (§17.1 point 6). The negatives carry the weight, as §17.2 requires. */
class PascalUnusedLocalTest : BasePlatformTestCase() {

    private fun warnings(text: String): List<String> {
        myFixture.enableInspections(PascalUnusedLocalInspection())
        myFixture.configureByText("Test.pas", text)
        return myFixture.doHighlighting().mapNotNull { it.description }.filter { it.contains("never used") }
    }

    fun testAnUnusedLocalIsReported() {
        val found = warnings(
            """
            program P;
            procedure Work;
            var
              Unused: Integer;
            begin
            end;
            begin
            end.
            """.trimIndent()
        )
        assertEquals("expected one warning, got $found", 1, found.size)
    }

    fun testAUsedLocalIsNotReported() {
        val found = warnings(
            """
            program P;
            procedure Work;
            var
              Counter: Integer;
            begin
              Counter := 1;
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("nothing to report: $found", found.isEmpty())
    }

    /** A unit-level variable may be read from any importer; deciding needs a project-wide search. */
    fun testUnitLevelVariablesAreNotReported() {
        val found = warnings(
            """
            program P;
            var
              Global: Integer;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("only locals are in scope for this check: $found", found.isEmpty())
    }

    /** `asm` is tokenized but not parsed, so a variable it reads would look unused. */
    fun testSilentInAFileContainingAssembly() {
        val found = warnings(
            """
            program P;
            procedure Work;
            var
              Value: Integer;
            begin
              asm
                nop
              end;
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("assembly hides uses, so the check must stand down: $found", found.isEmpty())
    }

    fun testSilentInAFileUsingCompilerDirectives() {
        val found = warnings(
            """
            program P;
            procedure Work;
            var
              Value: Integer;
            begin
            {${'$'}IFDEF DEBUG}
              Value := 1;
            {${'$'}ENDIF}
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("an inactive branch may use it: $found", found.isEmpty())
    }

    /** Every name of a declaration list must be unused before the declaration is reported. */
    fun testAPartlyUsedDeclarationListIsNotReported() {
        val found = warnings(
            """
            program P;
            procedure Work;
            var
              A, B: Integer;
            begin
              A := 1;
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("B alone is not enough to condemn the declaration: $found", found.isEmpty())
    }
}
