package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalCrossUnitResolveTest : BasePlatformTestCase() {

    private fun addMathUtils() = myFixture.addFileToProject(
        "mathutils.pas",
        """
        unit MathUtils;

        interface

        const
          PublicMax = 10;

        function Add(A, B: Integer): Integer;

        implementation

        const
          PrivateSecret = 42;

        function Add(A, B: Integer): Integer;
        begin
          Result := A + B;
        end;

        end.
        """.trimIndent()
    )

    private fun resolvedNameAtCaret(): String? {
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        return (target as? PascalNamedElement)?.name
    }

    fun testResolvesRoutineFromUsedUnit() {
        addMathUtils()
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            uses
              MathUtils;
            begin
              WriteLn(A<caret>dd(1, 2));
            end.
            """.trimIndent()
        )
        assertEquals("Add", resolvedNameAtCaret())
    }

    fun testResolvesConstantFromUsedUnit() {
        addMathUtils()
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            uses
              MathUtils;
            begin
              WriteLn(Public<caret>Max);
            end.
            """.trimIndent()
        )
        assertEquals("PublicMax", resolvedNameAtCaret())
    }

    /** The rule that makes Pascal visibility meaningful (CLAUDE.md §12.2). */
    fun testImplementationSymbolsDoNotLeak() {
        addMathUtils()
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            uses
              MathUtils;
            begin
              WriteLn(Private<caret>Secret);
            end.
            """.trimIndent()
        )
        assertNull("a symbol declared in implementation must NOT be visible to consumers",
            resolvedNameAtCaret())
    }

    fun testSymbolFromUnusedUnitIsNotVisible() {
        addMathUtils()
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            begin
              WriteLn(Public<caret>Max);
            end.
            """.trimIndent()
        )
        assertNull("without a uses clause the symbol must not resolve", resolvedNameAtCaret())
    }

    /** BUG 1: inheriting from an ancestor declared in a USED unit must work. */
    fun testInheritsMemberFromAncestorInUsedUnit() {
        myFixture.addFileToProject(
            "base.pas",
            """
            unit Base;
            interface
            type
              TBase = class
              public
                InheritedField: Integer;
              end;
            implementation
            end.
            """.trimIndent()
        )
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            uses
              Base;
            type
              TChild = class(TBase)
              public
                OwnField: Integer;
              end;
            var
              Item: TChild;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("own member, got ${'$'}items", items.contains("OwnField"))
        assertTrue(
            "member inherited from an ancestor in a used unit must be offered, got ${'$'}items",
            items.contains("InheritedField"),
        )
    }

    /** Negative: the ancestor lives in a unit that is NOT used, so nothing is contributed. */
    fun testAncestorInUnusedUnitContributesNothing() {
        myFixture.addFileToProject(
            "base.pas",
            """
            unit Base;
            interface
            type
              TBase = class
              public
                InheritedField: Integer;
              end;
            implementation
            end.
            """.trimIndent()
        )
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            type
              TChild = class(TBase)
              public
                OwnField: Integer;
              end;
            var
              Item: TChild;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertFalse(
            "without a uses clause the ancestor is unknown: ${'$'}items",
            items.contains("InheritedField"),
        )
    }

    fun testLocalDeclarationShadowsImportedOne() {
        addMathUtils()
        myFixture.configureByText(
            "main.pas",
            """
            program P;
            uses
              MathUtils;
            const
              PublicMax = 99;
            begin
              WriteLn(Public<caret>Max);
            end.
            """.trimIndent()
        )
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertEquals("the local declaration must win", "main.pas", target?.containingFile?.name)
    }
}
