package com.activemind.intellij.pascal.directives

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Conditional compilation (CLAUDE.md §20.4).
 *
 * The load-bearing constraint is that nothing is removed: an inactive branch stays in the PSI, stays
 * editable and stays navigable. These tests check which ranges are reported inactive — and, since 1.26.0,
 * *why*, in three-valued logic: a branch is reported only when the configuration can prove it dead.
 *
 * `§` stands for `$` in the fixtures, so that a Kotlin raw string can hold a directive without escaping.
 */
class PascalConditionalBranchesTest : BasePlatformTestCase() {

    private fun pas(text: String): String = text.trimIndent().replace('§', '$')

    private fun inactiveIn(text: String, configuration: PascalConditionalConfiguration): List<PascalInactiveBranch> =
        PascalConditionalBranches.inactiveRangesIn(pas(text), configuration)

    private fun inactiveTextIn(text: String, configuration: PascalConditionalConfiguration): List<String> {
        val source = pas(text)
        return inactiveIn(text, configuration).map { source.substring(it.range.startOffset, it.range.endOffset).trim() }
    }

    private fun strict(vararg defines: String) = PascalConditionalConfiguration.strict(defines.toSet())

    private fun lenient(vararg defines: String) = PascalConditionalConfiguration.lenient(defines.toSet())

    // ---------------------------------------------------------------- the phase-2 subset, as before

    fun testAnUndefinedIfdefBranchIsInactive() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {§IFDEF DEBUG}
              WriteLn('debug');
            {§ENDIF}
            end.
            """,
            strict(),
        )
        assertEquals(1, inactive.size)
        assertTrue("the excluded code is the debug line: $inactive", inactive.single().contains("debug"))
    }

    fun testADefinedIfdefBranchIsActive() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {§IFDEF DEBUG}
              WriteLn('debug');
            {§ENDIF}
            end.
            """,
            strict("DEBUG"),
        )
        assertTrue("nothing is excluded: $inactive", inactive.isEmpty())
    }

    fun testIfndefIsInverted() {
        val inactive = inactiveIn(
            """
            program P;
            begin
            {§IFNDEF DEBUG}
              WriteLn('release');
            {§ENDIF}
            end.
            """,
            strict("DEBUG"),
        )
        assertEquals("with DEBUG defined the IFNDEF branch is dead", 1, inactive.size)
        assertEquals(PascalInactiveReason.SymbolDefined("DEBUG"), inactive.single().reason)
    }

    fun testElseSelectsTheOtherBranch() {
        val inactive = inactiveIn(
            """
            program P;
            begin
            {§IFDEF DEBUG}
              WriteLn('debug');
            {§ELSE}
              WriteLn('release');
            {§ENDIF}
            end.
            """,
            strict("DEBUG"),
        )
        assertEquals(1, inactive.size)
        assertEquals(PascalInactiveReason.EarlierBranchTaken, inactive.single().reason)
    }

    /** A `{$DEFINE}` in the file itself counts, on top of the project's defines. */
    fun testADefineInTheFileIsHonoured() {
        val inactive = inactiveTextIn(
            """
            program P;
            {§DEFINE LOCALLY_ON}
            begin
            {§IFDEF LOCALLY_ON}
              WriteLn('on');
            {§ENDIF}
            end.
            """,
            strict(),
        )
        assertTrue("the file defined it itself: $inactive", inactive.isEmpty())
    }

    fun testUndefTurnsASymbolOff() {
        val inactive = inactiveTextIn(
            """
            program P;
            {§UNDEF DEBUG}
            begin
            {§IFDEF DEBUG}
              WriteLn('debug');
            {§ENDIF}
            end.
            """,
            strict("DEBUG"),
        )
        assertEquals("the file switched it off again", 1, inactive.size)
    }

    /** A conditional nested inside a dead branch is dead whatever it says. */
    fun testNestedConditionalsInsideADeadBranch() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {§IFDEF NEVER}
              {§IFDEF ALSO_NEVER}
              WriteLn('inner');
              {§ENDIF}
            {§ENDIF}
            end.
            """,
            strict(),
        )
        assertEquals("the outer branch is reported once, not twice", 1, inactive.size)
        assertTrue("and it covers the inner code: $inactive", inactive.single().contains("inner"))
    }

    /** An unbalanced `{$ENDIF}` must not throw or corrupt the rest of the analysis. */
    fun testUnbalancedDirectivesAreSurvivable() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {§ENDIF}
              WriteLn('x');
            {§ELSE}
            {§IFDEF NEVER}
            end.
            """,
            strict(),
        )
        assertNotNull("must not throw", inactive)
    }

    fun testTheParenthesisedSpellingIsADirectiveToo() {
        val inactive = inactiveTextIn("program P; begin (*§IFDEF NEVER*) WriteLn('dead'); (*§ENDIF*) end.", strict())
        assertEquals(listOf("WriteLn('dead');"), inactive)
    }

    // ---------------------------------------------------------------- the three defects of 1.25.0

    /**
     * Before 1.26.0 `{$IFOPT}` opened no frame, so its `{$ENDIF}` closed the enclosing `{$IFDEF A}` and the
     * `{$IFDEF B}` that followed was judged at top level. The dead range must be B's alone.
     */
    fun testAnIfoptOpensItsOwnFrameAndDoesNotCloseTheEnclosingOne() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {§IFDEF A}
              {§IFOPT H+}
              WriteLn('long strings');
              {§ENDIF}
              {§IFDEF B}
              WriteLn('dead');
              {§ENDIF}
              WriteLn('alive');
            {§ENDIF}
            end.
            """,
            strict("A"),
        )
        assertEquals(listOf("WriteLn('dead');"), inactive)
    }

    fun testAnUnknownConditionLeavesBothOfItsBranchesAlone() {
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {§IFOPT H+}
              WriteLn('maybe');
            {§ELSE}
              WriteLn('maybe not');
            {§ENDIF}
            end.
            """,
            strict(),
        )
        assertTrue("an option switch cannot be evaluated, so nothing is greyed: $inactive", inactive.isEmpty())
    }

    /** Before 1.26.0 only a *nested* dead branch suppressed its `{$DEFINE}`; a top-level one applied it. */
    fun testADefineInsideAnInactiveBranchIsNotApplied() {
        val inactive = inactiveTextIn(
            """
            program P;
            {§IFDEF NEVER}
              {§DEFINE Y}
            {§ENDIF}
            begin
            {§IFDEF Y}
              WriteLn('dead');
            {§ENDIF}
            end.
            """,
            strict(),
        )
        assertTrue("Y was defined inside a dead branch: $inactive", inactive.any { it.contains("dead") })
    }

    fun testTheReasonNamesTheSymbolAndItsState() {
        val inactive = inactiveIn("program P; begin {§IFDEF NEVER} x; {§ENDIF} end.", strict())
        assertEquals(PascalInactiveReason.SymbolUndefined("NEVER"), inactive.single().reason)
    }

    // ---------------------------------------------------------------- phase 3: expressions

    fun testAnIfExpressionIsEvaluated() {
        val both = """
            program P;
            begin
            {§IF defined(A) and not defined(B)}
              WriteLn('x');
            {§ENDIF}
            end.
        """
        assertTrue(inactiveTextIn(both, strict("A")).isEmpty())
        val inactive = inactiveIn(both, strict("A", "B"))
        assertEquals(1, inactive.size)
        assertEquals(PascalInactiveReason.ConditionFalse("defined(A) and not defined(B)"), inactive.single().reason)
    }

    fun testAnIfComparesTheVersionMacros() {
        val configuration = PascalConditionalConfiguration.of(numeric = mapOf("FPC_FULLVERSION" to 30202L), strict = true)
        assertTrue(inactiveTextIn("program P; begin {§IF FPC_FULLVERSION >= 30000} x; {§ENDIF} end.", configuration).isEmpty())
        assertEquals(1, inactiveTextIn("program P; begin {§IF FPC_FULLVERSION < 30000} x; {§ENDIF} end.", configuration).size)
    }

    fun testAnElseifChainActivatesExactlyOneBranch() {
        val inactive = inactiveIn(
            """
            program P;
            begin
            {§IFDEF A}
              WriteLn('a');
            {§ELSEIF defined(B)}
              WriteLn('b');
            {§ELSE}
              WriteLn('c');
            {§ENDIF}
            end.
            """,
            strict("B"),
        )
        assertEquals(2, inactive.size)
        assertEquals(PascalInactiveReason.SymbolUndefined("A"), inactive[0].reason)
        assertEquals(PascalInactiveReason.EarlierBranchTaken, inactive[1].reason)
    }

    fun testAnUnparsableConditionLeavesBothBranchesAlone() {
        val inactive = inactiveTextIn(
            "program P; begin {§IF sizeof(Pointer) = 4} a; {§ELSE} b; {§ENDIF} end.",
            strict(),
        )
        assertTrue(inactive.toString(), inactive.isEmpty())
    }

    fun testAModeDirectiveDefinesTheModeSymbol() {
        val inactive = inactiveTextIn(
            """
            unit U;
            {§MODE DELPHI}
            interface
            {§IFDEF FPC_DELPHI}
              const Delphi = 1;
            {§ENDIF}
            {§IFDEF FPC_OBJFPC}
              const ObjFpc = 1;
            {§ENDIF}
            implementation
            end.
            """,
            strict("FPC_OBJFPC"),
        )
        assertEquals(listOf("const ObjFpc = 1;"), inactive)
    }

    // ---------------------------------------------------------------- lenient: library files and fragments

    fun testAnUnknownSymbolLeavesBothBranchesAloneInLenientMode() {
        val text = "program P; begin {§IFDEF MYSTERY} a; {§ELSE} b; {§ENDIF} end."
        assertTrue(inactiveTextIn(text, lenient()).isEmpty())
        assertEquals("the same text is decidable in a project unit", 1, inactiveTextIn(text, strict()).size)
    }

    fun testAKnownUndefinedSymbolIsDeadEvenInLenientMode() {
        val configuration = PascalConditionalConfiguration.of(undefined = setOf("WINDOWS"), strict = false)
        val inactive = inactiveTextIn("program P; begin {§IFDEF WINDOWS} a; {§ENDIF} end.", configuration)
        assertEquals(listOf("a;"), inactive)
    }

    fun testKleeneLogicWithAnUnknownOperand() {
        val config = lenient("DEF")
        assertTrue("unknown or true is true", inactiveTextIn("program P; begin {§IF defined(MYSTERY) or defined(DEF)} a; {§ENDIF} end.", config).isEmpty())
        assertTrue("unknown and true is unknown", inactiveTextIn("program P; begin {§IF defined(MYSTERY) and defined(DEF)} a; {§ENDIF} end.", config).isEmpty())
        assertEquals("unknown and false is false", 1, inactiveTextIn("program P; begin {§IF defined(MYSTERY) and not defined(DEF)} a; {§ENDIF} end.", config).size)
    }

    /** Whatever the unknown outer condition is, a branch whose own condition is false is dead. */
    fun testADeadBranchUnderAnUnknownConditionIsStillReported() {
        val configuration = PascalConditionalConfiguration.of(undefined = setOf("WINDOWS"), strict = false)
        val inactive = inactiveTextIn(
            """
            program P;
            begin
            {§IFDEF MYSTERY}
              {§IFDEF WINDOWS}
              WriteLn('dead');
              {§ENDIF}
              WriteLn('maybe');
            {§ENDIF}
            end.
            """,
            configuration,
        )
        assertEquals(listOf("WriteLn('dead');"), inactive)
    }

    // ---------------------------------------------------------------- the PSI

    /**
     * §20.4 as amended by ADR-0002 (1.31.0): the excluded text stays in the file, editable, as ONE comment-group
     * leaf — the parser reads only the live branch, so there is no statement PSI inside the dead one.
     */
    fun testInactiveCodeIsOneLeafNotAStatement() {
        val file = myFixture.configureByText(
            "t.pas",
            pas(
                """
                program P;
                var
                  Hidden: Integer;
                begin
                {§IFDEF NEVER}
                  Hidden := 1;
                {§ENDIF}
                end.
                """,
            ),
        )
        assertTrue("the excluded text must stay in the file, not be deleted", file.text.contains("Hidden := 1"))
        val leaves = com.intellij.psi.util.PsiTreeUtil
            .findChildrenOfType(file, com.intellij.psi.PsiComment::class.java)
            .filter { it.node.elementType == com.activemind.intellij.pascal.lexer.PascalInactiveCode.TOKEN }
        assertEquals("one leaf for the dead branch", 1, leaves.size)
        assertTrue(leaves.single().text.contains("Hidden := 1"))
        assertFalse(
            "and no statement PSI inside it",
            com.intellij.psi.util.PsiTreeUtil
                .findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalAssignmentOrCall::class.java)
                .any { it.text.contains("Hidden") },
        )
        assertEquals(
            "the PsiFile overload is the text overload",
            PascalConditionalBranches.inactiveRangesIn(file.text, strict()),
            PascalConditionalBranches.inactiveRangesIn(file, strict()),
        )
    }
}
