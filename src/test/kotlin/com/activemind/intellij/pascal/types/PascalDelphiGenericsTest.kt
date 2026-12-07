package com.activemind.intellij.pascal.types

import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Delphi's bracket-only generics: `TList<Integer>` with no `specialize`.
 *
 * Unlike the FPC spelling, here `<` is genuinely ambiguous with the comparison operator, so **the
 * anti-regression half of this class is the acceptance criterion**: if any comparison stops parsing,
 * the feature does not ship. Both halves were compiled with fpc 3.2.3 in `{$mode delphi}` first —
 * including `WriteLn(A < B, ' ', C > D)`, which is exactly the shape a naive lookahead misreads as a
 * type-argument list.
 */
class PascalDelphiGenericsTest : BasePlatformTestCase() {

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

    // ============================================================ anti-regression (the gate)

    fun testSimpleComparison() = assertParsesCleanly(
        """
        program P;
        var
          A, B: Integer;
        begin
          if A < B then
            WriteLn('lt');
        end.
        """.trimIndent()
    )

    fun testComparisonInAssignment() = assertParsesCleanly(
        """
        program P;
        var
          A, B: Integer;
          Flag: Boolean;
        begin
          Flag := A < B;
        end.
        """.trimIndent()
    )

    fun testParenthesisedComparisons() = assertParsesCleanly(
        """
        program P;
        var
          A, B, C, D: Integer;
        begin
          if (A < B) and (C > D) then
            WriteLn('both');
        end.
        """.trimIndent()
    )

    fun testComparisonInWhile() = assertParsesCleanly(
        """
        program P;
        var
          I, Count: Integer;
        begin
          while I < Count do
            I := I + 1;
        end.
        """.trimIndent()
    )

    fun testOtherRelationalOperators() = assertParsesCleanly(
        """
        program P;
        var
          A, B: Integer;
        begin
          if A <= B then
            WriteLn('le');
          if A <> B then
            WriteLn('ne');
          if A >= B then
            WriteLn('ge');
          if A > B then
            WriteLn('gt');
        end.
        """.trimIndent()
    )

    /**
     * The hardest case, and real code: `WriteLn(A < B, ' ', C > D)` compiles in `{$mode delphi}`.
     *
     * A balanced-bracket lookahead alone misreads `<B, ' ', C>` as a type-argument list, because a
     * matching `>` really is there. What rules it out is the token AFTER the `>`: an identifier
     * cannot follow a type-argument list in an expression.
     */
    fun testComparisonsAsCallArguments() = assertParsesCleanly(
        """
        program P;
        var
          A, B, C, D: Integer;
        begin
          WriteLn(A < B, ' ', C > D);
        end.
        """.trimIndent()
    )

    fun testComparisonsSeparatedByCommaInACall() = assertParsesCleanly(
        """
        program P;
        var
          A, B, C, D: Integer;
        begin
          WriteLn(A < B, C > D);
        end.
        """.trimIndent()
    )

    fun testComparisonInArrayIndex() = assertParsesCleanly(
        """
        program P;
        var
          A, B: Integer;
          Flags: array[0..1] of Boolean;
        begin
          Flags[0] := A < B;
        end.
        """.trimIndent()
    )

    fun testComparisonAgainstACall() = assertParsesCleanly(
        """
        program P;
        var
          A: Integer;
        begin
          if A < Length('abc') then
            WriteLn('lt');
        end.
        """.trimIndent()
    )

    fun testComparisonAgainstAMemberAccess() = assertParsesCleanly(
        """
        program P;
        type
          TR = record
            F: Integer;
          end;
        var
          A: Integer;
          B: TR;
        begin
          if A < B.F then
            WriteLn('lt');
          while A < B.F do
            A := A + 1;
        end.
        """.trimIndent()
    )

    fun testComparisonsInBothOrders() = assertParsesCleanly(
        """
        program P;
        var
          A, B, C, D: Integer;
        begin
          WriteLn(A > B, C < D);
          if A < B then
            if C > D then
              WriteLn('nested');
        end.
        """.trimIndent()
    )

    /**
     * A literal inside the brackets rules the construct out, even when the follow token says
     * "generic".
     *
     * `WriteLn(A < 5, C > (D))` compiles in fpc 3.2.3 as two comparisons. The follow-token rule
     * cannot save it — a `(` does follow the `>` — so what does is the content: `5` is a number, and
     * a type-argument list contains no numbers. Comparing against a literal is everyday code, which
     * is why the content check is not redundant with the follow-token check.
     */
    fun testComparisonAgainstALiteralIsNotGeneric() = assertParsesCleanly(
        """
        program P;
        var
          A, C, D: Integer;
        begin
          WriteLn(A < 5, C > (D));
        end.
        """.trimIndent()
    )

    /**
     * The one residual ambiguity, recorded rather than hidden.
     *
     * `WriteLn(A < B, C > (D))` compiles in fpc 3.2.3 as two comparisons, but it is structurally
     * identical to the generic call `Max<Integer>(3, 7)`: balanced brackets, type-like content, and a
     * `(` after the `>`. Telling them apart needs to know whether `A` names a generic routine, which
     * is semantic information a parser must not reach for.
     *
     * The trade-off is deliberate. Rejecting `(` as a follow token would fix this shape but break
     * every explicit generic function call, which is a recognised Delphi idiom, whereas parenthesising
     * only the right-hand operand of the second comparison is contrived — `WriteLn(A < B, C > D)`, the
     * form people actually write, is handled correctly above.
     *
     * The damage is contained: there is **no parse error**, so no red squiggle on valid code; only the
     * interpretation of that one expression is wrong. This test exists so that a future tightening of
     * the rule announces itself instead of silently changing behaviour.
     */
    fun testKnownLimitationParenthesisedSecondOperandLooksGeneric() {
        val file = myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              A, B, C, D: Integer;
            begin
              WriteLn(A < B, C > (D));
            end.
            """.trimIndent()
        )
        assertEquals("must still parse without errors", emptyList<String>(), errorsOf(file))

        val specializations = PsiTreeUtil
            .findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalSpecializeExpr::class.java)
            .map { it.text }
        assertEquals(
            "documented limitation: this reads as a generic call, not two comparisons",
            listOf("A < B, C >"),
            specializations,
        )
    }

    // ============================================================ Delphi generics

    fun testDelphiGenericDeclaration() = assertParsesCleanly(
        """
        program P;
        {${'$'}mode delphi}
        type
          TList<T> = class
            Item: T;
            function Get: T;
          end;
        begin
        end.
        """.trimIndent()
    )

    fun testDelphiGenericInTypePosition() = assertParsesCleanly(
        """
        program P;
        {${'$'}mode delphi}
        type
          TList<T> = class
            Item: T;
          end;
        var
          L: TList<Integer>;
        begin
        end.
        """.trimIndent()
    )

    fun testDelphiGenericAncestor() = assertParsesCleanly(
        """
        program P;
        {${'$'}mode delphi}
        type
          TList<T> = class
            Item: T;
          end;
          TIntList = class(TList<Integer>)
            procedure Extra;
          end;
        begin
        end.
        """.trimIndent()
    )

    /** In Delphi the implementation header repeats the parameters: `function TList<T>.Get: T;`. */
    fun testDelphiGenericImplementationHeader() = assertParsesCleanly(
        """
        unit U;
        {${'$'}mode delphi}
        interface
        type
          TList<T> = class
            Item: T;
            function Get: T;
          end;
        implementation
        function TList<T>.Get: T;
        begin
          Result := Item;
        end;
        end.
        """.trimIndent()
    )

    /**
     * The same header names its method and its owner. The type parameters interrupt the qualified name, and
     * reading that alone called the method `TList` and left `Item` in its body without an owner to belong to
     * (found 2026-12-07 through Blaise's `function TList<T>.Map<R>`; Delphi mode had it all along).
     */
    fun testDelphiGenericImplementationIsNamedAfterItsMethodAndSeesItsOwner() {
        myFixture.configureByText(
            "U.pas",
            """
            unit U;
            {${'$'}mode delphi}
            interface
            type
              TList<T> = class
                Item: T;
                function Get: T;
              end;
            implementation
            function TList<T>.Get: T;
            begin
              Result := It<caret>em;
            end;
            end.
            """.trimIndent(),
        )

        val routines = com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(myFixture.file, com.activemind.intellij.pascal.psi.PascalRoutineDecl::class.java)
        assertEquals(listOf("Get", "Get"), routines.map { it.name })
        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue(target?.text, target is com.activemind.intellij.pascal.psi.PascalFieldDecl && target.text.startsWith("Item: T"))
    }

    fun testDelphiGenericConstructorCall() = assertParsesCleanly(
        """
        program P;
        {${'$'}mode delphi}
        type
          TList<T> = class
            Item: T;
          end;
        var
          L: TList<Integer>;
        begin
          L := TList<Integer>.Create;
        end.
        """.trimIndent()
    )

    fun testDelphiTwoTypeArguments() = assertParsesCleanly(
        """
        program P;
        {${'$'}mode delphi}
        type
          TPair<K, V> = record
            Key: K;
            Value: V;
          end;
        var
          P2: TPair<Integer, AnsiString>;
        begin
        end.
        """.trimIndent()
    )

    fun testDelphiNestedTypeArguments() = assertParsesCleanly(
        """
        program P;
        {${'$'}mode delphi}
        type
          TBox<T> = class
            Item: T;
          end;
        var
          N: TBox<TBox<Integer>>;
        begin
        end.
        """.trimIndent()
    )

    // ============================================================ semantics

    fun testMembersOfADelphiSpecializationAreOffered() {
        val items = completionsFor(
            """
            program P;
            {${'$'}mode delphi}
            type
              TList<T> = class
              public
                Item: T;
                function Get: T;
              end;
            var
              L: TList<Integer>;
            begin
              L.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("field of the generic, got $items", items.contains("Item"))
        assertTrue("method of the generic, got $items", items.contains("Get"))
    }

    fun testDelphiTypeArgumentIsSubstituted() {
        val items = completionsFor(
            """
            program P;
            {${'$'}mode delphi}
            type
              TPerson = class
              public
                Name: AnsiString;
              end;
              TBox<T> = class
              public
                Item: T;
              end;
            var
              B: TBox<TPerson>;
            begin
              B.Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the type argument must be substituted for T, got $items", items.contains("Name"))
    }
}
