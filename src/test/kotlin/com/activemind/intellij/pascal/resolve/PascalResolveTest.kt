package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalResolveTest : BasePlatformTestCase() {

    /** Resolves the reference under `<caret>` and returns the declaration's name. */
    private fun resolvedNameAtCaret(text: String): String? {
        myFixture.configureByText("Test.pas", text)
        val reference = myFixture.file.findReferenceAt(myFixture.caretOffset)
        val target = reference?.resolve()
        return (target as? PascalNamedElement)?.name
    }

    fun testResolvesLocalVariable() {
        val name = resolvedNameAtCaret(
            """
            program P;
            var
              Total: Integer;
            begin
              Tot<caret>al := 1;
            end.
            """.trimIndent()
        )
        assertEquals("Total", name)
    }

    fun testResolvesConstant() {
        val name = resolvedNameAtCaret(
            """
            program P;
            const
              MaxItems = 100;
            begin
              WriteLn(MaxIt<caret>ems);
            end.
            """.trimIndent()
        )
        assertEquals("MaxItems", name)
    }

    fun testResolutionIsCaseInsensitive() {
        val name = resolvedNameAtCaret(
            """
            program P;
            var
              Counter: Integer;
            begin
              COUN<caret>TER := 1;
            end.
            """.trimIndent()
        )
        assertEquals("declaration must be found regardless of casing", "Counter", name)
    }

    fun testResolvesRoutineParameter() {
        val name = resolvedNameAtCaret(
            """
            program P;
            procedure Show(Value: Integer);
            begin
              WriteLn(Val<caret>ue);
            end;
            begin
            end.
            """.trimIndent()
        )
        assertEquals("Value", name)
    }

    fun testResolvesRoutine() {
        val name = resolvedNameAtCaret(
            """
            program P;
            procedure DoWork;
            begin
            end;
            begin
              DoW<caret>ork;
            end.
            """.trimIndent()
        )
        assertEquals("DoWork", name)
    }

    fun testResolvesTypeName() {
        val name = resolvedNameAtCaret(
            """
            unit U;
            interface
            type
              TId = Integer;
            var
              X: TI<caret>d;
            implementation
            end.
            """.trimIndent()
        )
        assertEquals("TId", name)
    }

    fun testUnknownNameStaysUnresolved() {
        val name = resolvedNameAtCaret(
            """
            program P;
            begin
              Nowhere<caret>Defined := 1;
            end.
            """.trimIndent()
        )
        assertNull("an undeclared name must not resolve to anything", name)
    }

    fun testLocalShadowsOuterDeclaration() {
        val text = """
            program P;
            var
              Value: Integer;
            procedure Inner;
            var
              Value: string;
            begin
              Val<caret>ue := 'x';
            end;
            begin
            end.
        """.trimIndent()
        myFixture.configureByText("Test.pas", text)
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull(target)
        // The inner declaration is the one textually closest above the caret.
        val resolvedOffset = target!!.textOffset
        val innerOffset = text.indexOf("Value: string")
        assertTrue(
            "must resolve to the inner declaration (got offset $resolvedOffset, inner at $innerOffset)",
            resolvedOffset in (innerOffset - 40)..(innerOffset + 40)
        )
    }

    fun testResolvesUnitInUsesClause() {
        myFixture.addFileToProject("mathutils.pas", "unit MathUtils;\ninterface\nimplementation\nend.")
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            uses
              MathUt<caret>ils;
            begin
            end.
            """.trimIndent()
        )
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull("uses item must resolve to the unit file", target)
        assertEquals("mathutils.pas", (target as? com.intellij.psi.PsiFile)?.name)
    }

    /**
     * Every name of a multi-name declaration must resolve, not only the first.
     *
     * `A, B: Integer` declares two names through one PSI element, and scope resolution compared the
     * element's single `getName()` — so exactly one of the two resolved, and which one depended on how
     * `getName()` happened to pick. Surfaced by the unresolved-reference inspection, which reported `B`
     * in a perfectly correct program.
     */
    fun testEveryNameOfAMultiNameParameterResolves() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            function Add(A, B: Integer): Integer;
            begin
              Result := A + <caret>B;
            end;
            begin
            end.
            """.trimIndent()
        )
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull("the second parameter of `A, B: Integer` must resolve", target)
    }

    fun testEveryNameOfAMultiNameVariableResolves() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              First, Second, Third: Integer;
            begin
              Second := 1;
              <caret>Third := 2;
            end.
            """.trimIndent()
        )
        assertNotNull(
            "the third name of a declaration list must resolve",
            myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve(),
        )
    }

    fun testEveryNameOfAMultiNameFieldIsOffered() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            type
              TPoint = class
              public
                X, Y: Integer;
              end;
            var
              Point: TPoint;
            begin
              Point.<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("both field names must be offered, got $items", items.containsAll(listOf("X", "Y")))
    }
}
