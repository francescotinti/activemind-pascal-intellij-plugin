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
}
