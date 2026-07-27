package com.activemind.intellij.pascal.directives

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Conditional compilation (CLAUDE.md §20.4 phase 2).
 *
 * The load-bearing constraint is that nothing is removed: an inactive branch stays in the PSI, stays
 * editable and stays navigable. These tests check which ranges are reported inactive, and that the code
 * inside them is still there.
 */
class PascalConditionalBranchesTest : BasePlatformTestCase() {

    private fun inactiveTextIn(text: String, defines: Set<String>): List<String> {
        val file = myFixture.configureByText("t.pas", text)
        return PascalConditionalBranches.inactiveRangesIn(file, defines)
            .map { file.text.substring(it.range.startOffset, it.range.endOffset).trim() }
    }

    fun testAnUndefinedIfdefBranchIsInactive() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {${'$'}IFDEF DEBUG}
              WriteLn('debug');
            {${'$'}ENDIF}
            end.
            """.trimIndent(),
            emptySet(),
        )
        assertEquals(1, inactive.size)
        assertTrue("the excluded code is the debug line: $inactive", inactive.single().contains("debug"))
    }

    fun testADefinedIfdefBranchIsActive() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {${'$'}IFDEF DEBUG}
              WriteLn('debug');
            {${'$'}ENDIF}
            end.
            """.trimIndent(),
            setOf("DEBUG"),
        )
        assertTrue("nothing is excluded: $inactive", inactive.isEmpty())
    }

    fun testIfndefIsInverted() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {${'$'}IFNDEF DEBUG}
              WriteLn('release');
            {${'$'}ENDIF}
            end.
            """.trimIndent(),
            setOf("DEBUG"),
        )
        assertEquals("with DEBUG defined the IFNDEF branch is dead", 1, inactive.size)
    }

    fun testElseSelectsTheOtherBranch() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {${'$'}IFDEF DEBUG}
              WriteLn('debug');
            {${'$'}ELSE}
              WriteLn('release');
            {${'$'}ENDIF}
            end.
            """.trimIndent(),
            setOf("DEBUG"),
        )
        assertEquals(1, inactive.size)
        assertTrue("the else branch is the dead one: $inactive", inactive.single().contains("release"))
    }

    /** A `{$DEFINE}` in the file itself counts, on top of the project's defines. */
    fun testADefineInTheFileIsHonoured() {
        val inactive = inactiveTextIn(
            """
            program P;
            {${'$'}DEFINE LOCALLY_ON}
            begin
            {${'$'}IFDEF LOCALLY_ON}
              WriteLn('on');
            {${'$'}ENDIF}
            end.
            """.trimIndent(),
            emptySet(),
        )
        assertTrue("the file defined it itself: $inactive", inactive.isEmpty())
    }

    fun testUndefTurnsASymbolOff() {
        val inactive = inactiveTextIn(
            """
            program P;
            {${'$'}UNDEF DEBUG}
            begin
            {${'$'}IFDEF DEBUG}
              WriteLn('debug');
            {${'$'}ENDIF}
            end.
            """.trimIndent(),
            setOf("DEBUG"),
        )
        assertEquals("the file switched it off again", 1, inactive.size)
    }

    /** A conditional nested inside a dead branch is dead whatever it says. */
    fun testNestedConditionalsInsideADeadBranch() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {${'$'}IFDEF NEVER}
              {${'$'}IFDEF ALSO_NEVER}
              WriteLn('inner');
              {${'$'}ENDIF}
            {${'$'}ENDIF}
            end.
            """.trimIndent(),
            emptySet(),
        )
        assertEquals("the outer branch is reported once, not twice", 1, inactive.size)
        assertTrue("and it covers the inner code: $inactive", inactive.single().contains("inner"))
    }

    /** §20.4: the branch must stay in the PSI, editable and navigable. */
    fun testInactiveCodeIsStillPresentInThePsi() {
        val file = myFixture.configureByText(
            "t.pas",
            """
            program P;
            var
              Hidden: Integer;
            begin
            {${'$'}IFDEF NEVER}
              Hidden := 1;
            {${'$'}ENDIF}
            end.
            """.trimIndent()
        )
        assertTrue(
            "the excluded statement must still be parsed, not deleted",
            file.text.contains("Hidden := 1"),
        )
        assertTrue(
            "and still reachable as PSI",
            com.intellij.psi.util.PsiTreeUtil
                .findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalAssignmentOrCall::class.java)
                .any { it.text.contains("Hidden") },
        )
    }

    /** An unbalanced `{$ENDIF}` must not throw or corrupt the rest of the analysis. */
    fun testUnbalancedDirectivesAreSurvivable() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {${'$'}ENDIF}
              WriteLn('x');
            {${'$'}IFDEF NEVER}
            end.
            """.trimIndent(),
            emptySet(),
        )
        assertNotNull("must not throw", inactive)
    }
}
