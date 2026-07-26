package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * FPC generics: `generic` / `specialize` (CLAUDE.md §3.3, tranche D).
 *
 * Every fixture in this class was compiled with fpc 3.2.3 before being written down, so a failure
 * here means the plugin disagrees with the compiler rather than with an assumption. Delphi's
 * bracket-only syntax is a separate concern — it makes `<` genuinely ambiguous with the comparison
 * operator, and is covered by [PascalDelphiGenericsTest].
 */
class PascalGenericsTest : BasePlatformTestCase() {

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }

    private fun assertParsesCleanly(text: String) {
        val file = myFixture.configureByText("Test.pas", text)
        assertEquals("unexpected parse errors", emptyList<String>(), errorsOf(file))
    }

    private fun completionsFor(text: String): List<String> {
        myFixture.configureByText("Test.pas", text)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    // ---------------------------------------------------------------- parsing

    fun testGenericClassAndSpecialization() = assertParsesCleanly(
        """
        program P;
        type
          generic TList<T> = class
            Item: T;
            function Get: T;
          end;
        var
          L: specialize TList<Integer>;
        begin
        end.
        """.trimIndent()
    )

    fun testTwoTypeParametersOnARecord() = assertParsesCleanly(
        """
        program P;
        type
          generic TPair<TKey, TValue> = record
            Key: TKey;
            Value: TValue;
          end;
        var
          P2: specialize TPair<Integer, AnsiString>;
        begin
        end.
        """.trimIndent()
    )

    fun testConstrainedTypeParameter() = assertParsesCleanly(
        """
        program P;
        type
          TBase = class
          end;
          generic THolder<T: TBase> = class
            Item: T;
          end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * `;` separates parameter GROUPS, `,` separates names inside one group — verified with
     * fpc 3.2.3. So in `<T: TBase, U>` the `U` is a second CONSTRAINT on `T`, not a second
     * parameter; real generic code with several constrained parameters uses `;`.
     */
    fun testSemicolonSeparatesParameterGroups() = assertParsesCleanly(
        """
        program P;
        type
          TBase = class
          end;
          generic TTwo<T: TBase; U> = class
            A: T;
            B: U;
          end;
        begin
        end.
        """.trimIndent()
    )

    fun testConstraintListOnOneParameter() = assertParsesCleanly(
        """
        program P;
        type
          IA = interface
          end;
          IB = interface
          end;
          generic TC<T: IA, IB> = class
            Item: T;
          end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * `class` and `record` are legal constraints; `constructor` is NOT — fpc 3.2.3 rejects
     * `<T: constructor>` with *"Illegal expression"*, so it is deliberately absent from the grammar.
     */
    fun testKeywordConstraints() = assertParsesCleanly(
        """
        program P;
        type
          generic TA<T: class> = class
            Item: T;
          end;
          generic TB<T: record> = class
            Item: T;
          end;
        begin
        end.
        """.trimIndent()
    )

    fun testNestedSpecialization() = assertParsesCleanly(
        """
        program P;
        type
          generic TBox<T> = class
            Item: T;
          end;
        var
          N: specialize TBox<specialize TBox<Integer>>;
        begin
        end.
        """.trimIndent()
    )

    fun testGenericRoutine() = assertParsesCleanly(
        """
        program P;
        generic function Max<T>(A, B: T): T;
        begin
          if A > B then
            Result := A
          else
            Result := B;
        end;
        begin
          WriteLn(specialize Max<Integer>(3, 7));
        end.
        """.trimIndent()
    )

    fun testSpecializedAncestor() = assertParsesCleanly(
        """
        program P;
        type
          generic TBase<T> = class
            Item: T;
          end;
          TDerived = class(specialize TBase<Integer>)
            procedure Extra;
          end;
        begin
        end.
        """.trimIndent()
    )

    fun testSpecializedReturnTypeUsingOwnParameter() = assertParsesCleanly(
        """
        program P;
        type
          generic TBox<T> = class
            Item: T;
            function Wrap: specialize TBox<T>;
          end;
        begin
        end.
        """.trimIndent()
    )

    fun testGenericMemberUsingArrayOfParameter() = assertParsesCleanly(
        """
        program P;
        type
          generic TArr<T> = class
            Data: array of T;
            procedure Fill(const A: array of T);
          end;
        begin
        end.
        """.trimIndent()
    )

    /** A truncated type-parameter list must not destroy the declarations that follow it. */
    fun testTruncatedTypeParameterListRecovers() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            type
              generic TList<
            var
              Survivor: Integer;
            begin
            end.
            """.trimIndent()
        )
        val declarations = PsiTreeUtil.findChildrenOfType(myFixture.file, PascalVarDecl::class.java)
        assertTrue(
            "the declaration after a truncated generic must survive",
            declarations.any { it.name == "Survivor" },
        )
    }

    // ------------------------------------------------- anti-regression: `<` as an operator

    /**
     * The whole risk of generics is that `<` also means "less than". Introducing `generic` and
     * `specialize` must leave ordinary comparisons completely untouched.
     */
    fun testComparisonOperatorsStillParse() = assertParsesCleanly(
        """
        program P;
        var
          A, B, C, D: Integer;
        begin
          if A < B then
            WriteLn('lt');
          C := Ord(A < B);
          if (A < B) and (C > D) then
            WriteLn('both');
          while A < C do
            A := A + 1;
          if A <= B then
            WriteLn('le');
          if A <> B then
            WriteLn('ne');
          if A >= B then
            WriteLn('ge');
        end.
        """.trimIndent()
    )

    // ---------------------------------------------------------------- semantics

    fun testTypeParameterResolvesInsideTheBody() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            type
              generic TBox<TItem> = class
                Value: TIt<caret>em;
              end;
            begin
            end.
            """.trimIndent()
        )
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull("a type parameter mention must resolve to its declaration", target)
        assertEquals("TItem", (target as? com.intellij.psi.PsiNamedElement)?.name)
    }

    fun testMembersOfASpecializedTypeAreOffered() {
        val items = completionsFor(
            """
            program P;
            type
              generic TList<T> = class
              public
                Item: T;
                function Get: T;
              end;
            var
              L: specialize TList<Integer>;
            begin
              L.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("field of the generic type, got $items", items.contains("Item"))
        assertTrue("method of the generic type, got $items", items.contains("Get"))
    }

    /**
     * The substitution itself: `Item` is declared as `T`, so on a `specialize TBox<TPerson>` it must
     * behave as a `TPerson` — otherwise chained access through a generic member cannot work.
     */
    fun testTypeArgumentIsSubstitutedForTheParameter() {
        val items = completionsFor(
            """
            program P;
            type
              TPerson = class
              public
                Name: AnsiString;
              end;
              generic TBox<T> = class
              public
                Item: T;
              end;
            var
              B: specialize TBox<TPerson>;
            begin
              B.Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the type argument must be substituted for T, got $items", items.contains("Name"))
    }

    /** Two specializations of one generic must not bleed into each other. */
    fun testDistinctSpecializationsDoNotShareTheirArgument() {
        val items = completionsFor(
            """
            program P;
            type
              TPerson = class
              public
                Name: AnsiString;
              end;
              TCar = class
              public
                Plate: AnsiString;
              end;
              generic TBox<T> = class
              public
                Item: T;
              end;
            var
              Cars: specialize TBox<TCar>;
              People: specialize TBox<TPerson>;
            begin
              Cars.Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the car's own member, got $items", items.contains("Plate"))
        assertFalse("the other specialization must not leak: $items", items.contains("Name"))
    }

    /** An unresolvable type argument must degrade quietly, never crash or invent a target. */
    fun testUnresolvedTypeArgumentIsHarmless() {
        val items = completionsFor(
            """
            program P;
            type
              generic TBox<T> = class
              public
                Item: T;
              end;
            var
              B: specialize TBox<TCompletelyUnknown>;
            begin
              B.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the generic's own members still work, got $items", items.contains("Item"))
    }

    fun testGenericTypeDeclarationIsStillANamedElement() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            type
              generic TList<T> = class
              end;
            begin
            end.
            """.trimIndent()
        )
        val declarations = PsiTreeUtil.findChildrenOfType(myFixture.file, PascalTypeDecl::class.java)
        assertEquals(
            "the `generic` prefix must not change the declared name",
            listOf("TList"),
            declarations.map { it.name },
        )
    }
}
