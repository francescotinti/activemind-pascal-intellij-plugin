package com.activemind.intellij.pascal.inspections

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Unused imports, and removing them (CLAUDE.md §17.1 point 8, §14.4).
 *
 * The negative cases carry the weight here. A quick fix that deletes an import the compiler needs is
 * worse than no inspection at all, so most of what follows asserts that nothing is reported.
 */
class PascalUnusedUsesTest : BasePlatformTestCase() {

    private fun addUnits() {
        myFixture.addFileToProject(
            "mathkit.pas",
            """
            unit MathKit;
            interface
            function Double(Value: Integer): Integer;
            implementation
            function Double(Value: Integer): Integer;
            begin
              Result := Value * 2;
            end;
            end.
            """.trimIndent(),
        )
        myFixture.addFileToProject(
            "textkit.pas",
            """
            unit TextKit;
            interface
            function Shorten(const Value: AnsiString): AnsiString;
            implementation
            function Shorten(const Value: AnsiString): AnsiString;
            begin
              Result := Value;
            end;
            end.
            """.trimIndent(),
        )
    }

    private fun warningsIn(text: String): List<String> {
        addUnits()
        myFixture.configureByText("Main.pas", text)
        myFixture.enableInspections(PascalUnusedUsesInspection())
        return myFixture.doHighlighting()
            .filter { it.description?.contains("never used") == true }
            .mapNotNull { it.description }
    }

    fun testAnImportThatIsNeverUsedIsReported() {
        val warnings = warningsIn(
            """
            program Main;
            uses
              MathKit, TextKit;
            begin
              WriteLn(Double(2));
            end.
            """.trimIndent()
        )

        assertEquals("only TextKit is unused, got $warnings", 1, warnings.size)
        assertTrue(warnings.single(), warnings.single().contains("TextKit"))
    }

    fun testAnImportThatIsUsedIsNotReported() {
        val warnings = warningsIn(
            """
            program Main;
            uses
              MathKit;
            begin
              WriteLn(Double(2));
            end.
            """.trimIndent()
        )

        assertTrue("nothing to report, got $warnings", warnings.isEmpty())
    }

    /** A unit that cannot be resolved is not judged: absence of evidence is not evidence of absence. */
    fun testAnUnresolvedImportIsNotReported() {
        val warnings = warningsIn(
            """
            program Main;
            uses
              NoSuchUnit;
            begin
            end.
            """.trimIndent()
        )

        assertTrue("an unknown unit must not be called unused, got $warnings", warnings.isEmpty())
    }

    /**
     * The name that justifies the import may live in the fragment, which this file cannot see, so a file
     * with an include is not judged at all.
     */
    fun testAFileWithAnIncludeIsNotJudged() {
        myFixture.addFileToProject("part.inc", "  WriteLn(Double(2));\n")
        val warnings = warningsIn(
            """
            program Main;
            uses
              MathKit;
            begin
              {${'$'}i part.inc}
            end.
            """.trimIndent()
        )

        assertTrue("an include makes the question unanswerable, got $warnings", warnings.isEmpty())
    }

    /** `A + B` names nothing, so a unit exporting an operator can never be proven used by name. */
    fun testAUnitExportingAnOperatorIsNeverReported() {
        myFixture.addFileToProject(
            "vectors.pas",
            """
            unit Vectors;
            interface
            type
              TVector = record
                X: Integer;
              end;
            operator + (const A, B: TVector): TVector;
            implementation
            operator + (const A, B: TVector): TVector;
            begin
              Result.X := A.X + B.X;
            end;
            end.
            """.trimIndent(),
        )
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              Vectors;
            begin
            end.
            """.trimIndent(),
        )
        myFixture.enableInspections(PascalUnusedUsesInspection())

        val warnings = myFixture.doHighlighting().filter { it.description?.contains("never used") == true }
        assertTrue("an operator cannot be named, so the import must stand, got $warnings", warnings.isEmpty())
    }

    /** Naming the unit in its own clause is not use; otherwise every import would justify itself. */
    fun testTheUnitNameInTheClauseIsNotUse() {
        val warnings = warningsIn(
            """
            program Main;
            uses
              TextKit;
            begin
            end.
            """.trimIndent()
        )

        assertEquals("TextKit is unused, got $warnings", 1, warnings.size)
    }

    fun testOptimizeImportsRemovesTheUnusedOne() {
        addUnits()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              MathKit, TextKit;
            begin
              WriteLn(Double(2));
            end.
            """.trimIndent(),
        )

        myFixture.performEditorAction("OptimizeImports")

        val text = myFixture.file.text
        assertTrue("MathKit must stay:\n$text", text.contains("MathKit"))
        assertFalse("TextKit must go:\n$text", text.contains("TextKit"))
    }

    /** A clause emptied of its last item is not an empty clause — it is `uses ;`, which does not compile. */
    fun testAClauseThatLosesItsLastItemIsRemovedEntirely() {
        addUnits()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              TextKit;
            begin
            end.
            """.trimIndent(),
        )

        myFixture.performEditorAction("OptimizeImports")

        val text = myFixture.file.text
        assertFalse("no dangling clause:\n$text", text.contains("uses"))
        assertTrue("the program must survive:\n$text", text.contains("program Main;"))
    }

    /** Optimize Imports also settles the duplicates the other inspection reports one at a time. */
    fun testOptimizeImportsRemovesDuplicates() {
        addUnits()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              MathKit, MathKit;
            begin
              WriteLn(Double(2));
            end.
            """.trimIndent(),
        )

        myFixture.performEditorAction("OptimizeImports")

        val text = myFixture.file.text
        assertEquals("MathKit must appear once:\n$text", 1, Regex("MathKit").findAll(text).count())
    }
}
