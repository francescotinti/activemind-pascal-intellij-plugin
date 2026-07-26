package com.activemind.intellij.pascal.resolve

import com.intellij.psi.PsiPolyVariantReference
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Overload handling (CLAUDE.md §12.6, initial phase): collect same-named candidates, filter by
 * arity, and expose the whole set when the choice is not safe — never pick one arbitrarily.
 */
class PascalOverloadTest : BasePlatformTestCase() {

    private fun referenceAtCaret(text: String): PsiPolyVariantReference? {
        myFixture.configureByText("Test.pas", text)
        return myFixture.file.findReferenceAt(myFixture.caretOffset) as? PsiPolyVariantReference
    }

    /** Two overloads distinguishable by arity: the call has one argument, so one candidate wins. */
    fun testArityPicksTheRightOverload() {
        val reference = referenceAtCaret(
            """
            program P;
            procedure Add(A: Integer);
            begin
            end;
            procedure Add(A, B: Integer);
            begin
            end;
            begin
              A<caret>dd(1);
            end.
            """.trimIndent()
        )
        assertNotNull("call must carry a reference", reference)
        val target = reference!!.resolve()
        assertNotNull("arity 1 must select a single overload", target)
        assertTrue(
            "must select the one-parameter overload, got: ${target!!.text.lineSequence().first()}",
            target.text.contains("Add(A: Integer)"),
        )
    }

    fun testArityCountsIdentifiersNotParameterNodes() {
        val reference = referenceAtCaret(
            """
            program P;
            procedure Show(A: Integer);
            begin
            end;
            procedure Show(A, B: Integer);
            begin
            end;
            begin
              Sh<caret>ow(1, 2);
            end.
            """.trimIndent()
        )
        val target = reference?.resolve()
        assertNotNull("`A, B: Integer` is arity 2, so the call with 2 args must resolve", target)
        assertTrue("must select the two-parameter overload", target!!.text.contains("A, B: Integer"))
    }

    /** Indistinguishable overloads: expose both rather than guessing (§12.6). */
    fun testAmbiguousOverloadsResolveToAllCandidates() {
        val reference = referenceAtCaret(
            """
            program P;
            procedure Handle(A: Integer);
            begin
            end;
            procedure Handle(A: string);
            begin
            end;
            begin
              Han<caret>dle(1);
            end.
            """.trimIndent()
        )
        assertNotNull(reference)
        val results = reference!!.multiResolve(false)
        assertEquals("both same-arity overloads must be offered, got ${results.size}", 2, results.size)
        assertNull("with an ambiguous set resolve() must not pick one", reference.resolve())
    }

    fun testDefaultParameterWidensAcceptedArity() {
        val reference = referenceAtCaret(
            """
            program P;
            procedure Greet(Name: string; Loud: Boolean = False);
            begin
            end;
            begin
              Gr<caret>eet('hi');
            end.
            """.trimIndent()
        )
        assertNotNull("a call omitting a defaulted parameter must still resolve", reference?.resolve())
    }

    fun testOverloadFromUsedUnitIsConsidered() {
        myFixture.addFileToProject(
            "mathutils.pas",
            """
            unit MathUtils;
            interface
            function Add(A: Integer): Integer;
            implementation
            function Add(A: Integer): Integer;
            begin
              Result := A;
            end;
            end.
            """.trimIndent()
        )
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            uses
              MathUtils;
            begin
              WriteLn(A<caret>dd(1));
            end.
            """.trimIndent()
        )
        val reference = myFixture.file.findReferenceAt(myFixture.caretOffset)
        assertNotNull("an overload declared in a used unit must resolve", reference?.resolve())
    }

    /** Negative: no candidate at all must stay unresolved, with no false target (§12.9). */
    fun testUnknownCallStaysUnresolved() {
        val reference = referenceAtCaret(
            """
            program P;
            begin
              NoSuch<caret>Routine(1);
            end.
            """.trimIndent()
        )
        assertTrue(
            "an undeclared call must resolve to nothing",
            reference == null || reference.multiResolve(false).isEmpty(),
        )
    }
}
