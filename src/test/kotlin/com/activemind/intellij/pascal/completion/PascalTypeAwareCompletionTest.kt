package com.activemind.intellij.pascal.completion

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Type-aware completion (CLAUDE.md §13.1 level 5).
 *
 * Ranking, never filtering. Every test below asserts both halves: the matching candidate is promoted
 * **and** the non-matching one is still offered. A wrong guess about the expected type must cost the user
 * a worse ordering, not a candidate they cannot reach.
 */
class PascalTypeAwareCompletionTest : BasePlatformTestCase() {

    private fun items(text: String): List<String> {
        myFixture.configureByText("Test.pas", text)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    fun testAMatchingTypeIsRankedFirstInAnAssignment() {
        val offered = items(
            """
            program P;
            type
              TWidget = class
              end;
              TGadget = class
              end;
            var
              Target: TWidget;
              AGadget: TGadget;
              AWidget: TWidget;
            begin
              Target := <caret>
            end.
            """.trimIndent()
        )
        assertTrue("both must be offered, got $offered", offered.containsAll(listOf("AWidget", "AGadget")))
        assertTrue(
            "the matching type must rank first, got $offered",
            offered.indexOf("AWidget") < offered.indexOf("AGadget"),
        )
    }

    fun testMatchingWorksForPrimitiveTypesToo() {
        val offered = items(
            """
            program P;
            var
              Count: Integer;
              Name: string;
              Total: Integer;
            begin
              Count := <caret>
            end.
            """.trimIndent()
        )
        assertTrue("both offered, got $offered", offered.containsAll(listOf("Total", "Name")))
        assertTrue(
            "the Integer must outrank the string, got $offered",
            offered.indexOf("Total") < offered.indexOf("Name"),
        )
    }

    /** On the LEFT of `:=` nothing is expected yet — the target is still being written. */
    fun testNoExpectationOnTheLeftHandSide() {
        val offered = items(
            """
            program P;
            var
              Count: Integer;
              Name: string;
            begin
              <caret>
            end.
            """.trimIndent()
        )
        assertTrue("everything stays available, got $offered", offered.containsAll(listOf("Count", "Name")))
    }

    /** An unknown expected type must change nothing rather than rank by noise. */
    fun testAnUnresolvableTargetChangesNothing() {
        val offered = items(
            """
            program P;
            var
              Name: string;
              Count: Integer;
            begin
              Unknown := <caret>
            end.
            """.trimIndent()
        )
        assertTrue("candidates are unaffected, got $offered", offered.containsAll(listOf("Count", "Name")))
    }

    /** Nothing is ever removed: a non-matching candidate stays reachable. */
    fun testNonMatchingCandidatesAreNeverFilteredOut() {
        val offered = items(
            """
            program P;
            type
              TWidget = class
              end;
            var
              Target: TWidget;
              Unrelated: string;
              Another: Integer;
            begin
              Target := <caret>
            end.
            """.trimIndent()
        )
        assertTrue(
            "type-aware completion ranks, it does not filter: $offered",
            offered.containsAll(listOf("Unrelated", "Another")),
        )
    }

    // ---- argument positions (1.35.0): the parameter's type is the expected one, ranking only

    private val show = """
        program P;
        procedure Show(Value: Integer; const Caption: string);
        begin
        end;
        var
          Total: Integer;
          Name: string;
        begin
          %s
        end.
        """.trimIndent()

    fun testTheFirstArgumentExpectsTheFirstParametersType() {
        val offered = items(show.format("Show(<caret>);"))
        assertTrue("both offered, got $offered", offered.containsAll(listOf("Total", "Name")))
        assertTrue("Total (Integer) before Name (string), got $offered", offered.indexOf("Total") < offered.indexOf("Name"))
    }

    fun testTheSecondArgumentExpectsTheSecondParametersType() {
        val offered = items(show.format("Show(1, <caret>);"))
        assertTrue("both offered, got $offered", offered.containsAll(listOf("Total", "Name")))
        assertTrue("Name (string) before Total (Integer), got $offered", offered.indexOf("Name") < offered.indexOf("Total"))
    }

    fun testAQualifiedCallExpectsTheMethodsParameterType() {
        val offered = items(
            """
            program P;
            type
              TThing = class
                function Describe(Verbose: Boolean): AnsiString;
              end;
            var
              T: TThing;
              Count: Integer;
              Flag: Boolean;
            begin
              T.Describe(<caret>);
            end.
            """.trimIndent(),
        )
        assertTrue("both offered, got $offered", offered.containsAll(listOf("Flag", "Count")))
        assertTrue("Flag (Boolean) before Count (Integer), got $offered", offered.indexOf("Flag") < offered.indexOf("Count"))
    }

    fun testOverloadsThatDisagreeChangeNothing() {
        val offered = items(
            """
            program P;
            procedure Add(A: Integer); begin end;
            procedure Add(S: string); begin end;
            var
              Name: string;
              Total: Integer;
            begin
              Add(<caret>);
            end.
            """.trimIndent(),
        )
        assertTrue("both offered, got $offered", offered.containsAll(listOf("Name", "Total")))
        assertTrue("declaration order kept when the overloads disagree, got $offered", offered.indexOf("Name") < offered.indexOf("Total"))
    }

    fun testAParameterGroupCountsOnePositionPerName() {
        val offered = items(
            """
            program P;
            procedure Pair(A, B: Integer; const S: string); begin end;
            var
              Name: string;
              Total: Integer;
            begin
              Pair(1, <caret>);
            end.
            """.trimIndent(),
        )
        assertTrue("Total (Integer, second position of `A, B: Integer`) before Name, got $offered", offered.indexOf("Total") < offered.indexOf("Name"))
    }
}
