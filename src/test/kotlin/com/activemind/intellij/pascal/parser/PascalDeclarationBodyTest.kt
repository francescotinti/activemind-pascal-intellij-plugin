package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Which routine declarations own a body (CLAUDE.md §9.4, §9.8).
 *
 * A declaration that wrongly claims a body swallows everything after it, so this decides the shape of
 * the whole file — and in an `interface` section or an include fragment it is decided with no `begin`
 * anywhere nearby. Asserted structurally: nesting is what goes wrong, and unlike a timing threshold it
 * cannot be satisfied by a fast machine.
 */
class PascalDeclarationBodyTest : BasePlatformTestCase() {

    private fun topLevelRoutines(): List<PascalRoutineDecl> =
        PsiTreeUtil.findChildrenOfType(myFixture.file, PascalRoutineDecl::class.java)
            .filter { PsiTreeUtil.getParentOfType(it, PascalRoutineDecl::class.java) == null }

    private fun allRoutines(): List<PascalRoutineDecl> =
        PsiTreeUtil.findChildrenOfType(myFixture.file, PascalRoutineDecl::class.java).toList()

    fun testDeclarationsInAnInterfaceSectionAreSiblings() {
        myFixture.configureByText(
            "Unit1.pas",
            """
            unit Unit1;
            interface
            function A(x: Integer): Integer;
            function B(x: Integer): Integer;
            function C(x: Integer): Integer;
            implementation
            end.
            """.trimIndent()
        )
        assertEquals("none of them has a body, so none contains another", 3, topLevelRoutines().size)
    }

    /**
     * The include-fragment shape: declarations, then the same routines with bodies, with no
     * `implementation` keyword anywhere — only `{＄ifdef IMPLEMENTATION}`, which is one opaque token.
     * Taken from `packages/cocoaint/src/foundation/InlineFunctions.inc`.
     */
    fun testAnIncludeFragmentKeepsItsDeclarationsSeparateFromItsBodies() {
        myFixture.configureByText(
            "InlineFunctions.inc",
            """
            {${'$'}ifdef INTERFACE}
            function A(x: Integer): Integer;
            function B(x: Integer): Integer;
            function C(x: Integer): Integer;
            {${'$'}endif}
            {${'$'}ifdef IMPLEMENTATION}
            function A(x: Integer): Integer;
            begin
              Result := x;
            end;
            function B(x: Integer): Integer;
            begin
              Result := x;
            end;
            function C(x: Integer): Integer;
            begin
              Result := x;
            end;
            {${'$'}endif}
            """.trimIndent()
        )
        assertEquals(
            "six routines, none nested inside another: the declarations must not adopt the bodies " +
                "that follow them",
            6,
            topLevelRoutines().size,
        )
    }

    /**
     * The declaration in the `interface` must stop at `implementation`, not reach across it.
     *
     * With only one routine on each side, no run of headers separates the declaration from the body
     * below, so `implementation` is the only thing that says the two are different routines.
     */
    fun testAnInterfaceDeclarationDoesNotReachIntoTheImplementation() {
        myFixture.configureByText(
            "Unit1.pas",
            """
            unit Unit1;
            interface
            function A(x: Integer): Integer;
            implementation
            function A(x: Integer): Integer;
            begin
              Result := x;
            end;
            end.
            """.trimIndent()
        )
        assertEquals(
            "the declaration and its implementation are two routines, not one containing the other",
            2,
            topLevelRoutines().size,
        )
    }

    fun testARoutineWhoseBodyOpensWithANestedRoutineKeepsIt() {
        myFixture.configureByText(
            "Unit1.pas",
            """
            unit Unit1;
            interface
            implementation
            procedure Outer;
              procedure Inner;
              begin
              end;
            begin
              Inner;
            end;
            end.
            """.trimIndent()
        )
        assertEquals("both are present", 2, allRoutines().size)
        assertEquals("and Inner belongs to Outer", 1, topLevelRoutines().size)
    }

    /** A local procedural type is not a routine header, and must not cost the routine its body. */
    fun testALocalProceduralTypeDoesNotHideTheBody() {
        myFixture.configureByText(
            "Unit1.pas",
            """
            unit Unit1;
            interface
            implementation
            procedure P;
            type
              TFirst = function(x: Integer): Integer;
              TSecond = procedure(x: Integer);
            var
              F: TFirst;
            begin
              F := nil;
            end;
            end.
            """.trimIndent()
        )
        val routine = topLevelRoutines().single()
        assertTrue(
            "the body must be part of the routine: ${routine.text}",
            routine.text.contains("begin"),
        )
    }

    fun testARoutineWithLongLocalDeclarationsStillGetsItsBody() {
        val locals = (1..80).joinToString("\n") { "  V$it: Integer;" }
        myFixture.configureByText(
            "Unit1.pas",
            """
            unit Unit1;
            interface
            implementation
            procedure P;
            var
            $locals
            begin
              V1 := 0;
            end;
            end.
            """.trimIndent()
        )
        assertTrue(
            "a long var section must not put the body out of reach",
            topLevelRoutines().single().text.contains("begin"),
        )
    }
}
