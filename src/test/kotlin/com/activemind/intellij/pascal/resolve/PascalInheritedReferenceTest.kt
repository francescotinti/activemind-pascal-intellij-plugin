package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.refactoring.PascalRoutinePairs
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * `inherited Foo(x)` is a reference to the ancestor's `Foo`.
 *
 * Until 1.22.0 neither `inheritedStatement` nor `inheritedExpr` carried one: Ctrl+Click did nothing,
 * Find Usages on a virtual method missed every `inherited` call in its overrides, and Change Signature
 * would have rewritten every call site but those. The target is the nearest ancestor that declares the
 * name — `PascalMembers` already walks the chain nearest-first — narrowed by arity when it overloads.
 */
class PascalInheritedReferenceTest : BasePlatformTestCase() {

    private fun resolvedAtCaret(text: String): PascalRoutineDecl? {
        myFixture.configureByText("u.pas", text)
        return myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve() as? PascalRoutineDecl
    }

    private fun aHierarchy(childBody: String) = """
        unit U;
        interface
        type
          TBase = class
          protected
            procedure Run(Step: Integer); virtual;
            procedure Run(const Name: string; Step: Integer); virtual; overload;
            function Calc(X: Integer): Integer; virtual;
          end;
          TChild = class(TBase)
          protected
            procedure Run(Step: Integer); override;
            function Calc(X: Integer): Integer; override;
          end;
        implementation
        procedure TBase.Run(Step: Integer);
        begin
        end;
        procedure TBase.Run(const Name: string; Step: Integer);
        begin
        end;
        function TBase.Calc(X: Integer): Integer;
        begin
          Result := X;
        end;
        $childBody
        end.
    """.trimIndent()

    fun testTheStatementFormResolvesToTheAncestorsMethod() {
        val target = resolvedAtCaret(
            aHierarchy(
                """
                procedure TChild.Run(Step: Integer);
                begin
                  inherited R<caret>un(Step);
                end;
                function TChild.Calc(X: Integer): Integer;
                begin
                  Result := X;
                end;
                """.trimIndent(),
            ),
        )
        assertNotNull("inherited Run resolves", target)
        assertEquals("tbase#run/1", PascalRoutinePairs.signatureOf(target!!).lowercase())
    }

    fun testTheExpressionFormResolvesToTheAncestorsFunction() {
        val target = resolvedAtCaret(
            aHierarchy(
                """
                procedure TChild.Run(Step: Integer);
                begin
                end;
                function TChild.Calc(X: Integer): Integer;
                begin
                  Result := inherited Ca<caret>lc(X) + 1;
                end;
                """.trimIndent(),
            ),
        )
        assertNotNull("inherited Calc resolves", target)
        assertEquals("tbase#calc/1", PascalRoutinePairs.signatureOf(target!!).lowercase())
    }

    fun testOverloadsAreNarrowedByArity() {
        val target = resolvedAtCaret(
            aHierarchy(
                """
                procedure TChild.Run(Step: Integer);
                begin
                  inherited R<caret>un('x', Step);
                end;
                function TChild.Calc(X: Integer): Integer;
                begin
                  Result := X;
                end;
                """.trimIndent(),
            ),
        )
        assertNotNull(target)
        assertEquals("tbase#run/2", PascalRoutinePairs.signatureOf(target!!).lowercase())
    }

    fun testABareInheritedResolvesToTheMethodOfTheSameName() {
        val target = resolvedAtCaret(
            aHierarchy(
                """
                procedure TChild.Run(Step: Integer);
                begin
                  inheri<caret>ted;
                end;
                function TChild.Calc(X: Integer): Integer;
                begin
                  Result := X;
                end;
                """.trimIndent(),
            ),
        )
        assertNotNull("bare inherited navigates to TBase.Run", target)
        assertEquals("tbase#run/1", PascalRoutinePairs.signatureOf(target!!).lowercase())
    }

    fun testTheNearestAncestorThatDeclaresTheNameWins() {
        val target = resolvedAtCaret(
            """
            unit U;
            interface
            type
              TA = class
              public
                procedure Go; virtual;
              end;
              TB = class(TA)
              public
                procedure Go; override;
              end;
              TC = class(TB)
              public
                procedure Go; override;
              end;
            implementation
            procedure TA.Go; begin end;
            procedure TB.Go; begin end;
            procedure TC.Go;
            begin
              inherited G<caret>o;
            end;
            end.
            """.trimIndent(),
        )
        assertNotNull(target)
        assertEquals("tb#go/0", PascalRoutinePairs.signatureOf(target!!).lowercase())
    }

    fun testTheAncestorMayLiveInAnotherUnit() {
        myFixture.addFileToProject(
            "base.pas",
            """
            unit Base;
            interface
            type
              TBase = class
              protected
                procedure Hook; virtual;
              end;
            implementation
            procedure TBase.Hook;
            begin
            end;
            end.
            """.trimIndent(),
        )
        val target = resolvedAtCaret(
            """
            unit U;
            interface
            uses Base;
            type
              TChild = class(TBase)
              protected
                procedure Hook; override;
              end;
            implementation
            procedure TChild.Hook;
            begin
              inherited Ho<caret>ok;
            end;
            end.
            """.trimIndent(),
        )
        assertNotNull("resolved across the unit boundary", target)
        assertEquals("Hook", target?.name)
        assertEquals("base.pas", target?.containingFile?.name)
    }

    fun testOutsideAMethodThereIsNothingToInherit() {
        val target = resolvedAtCaret(
            """
            unit U;
            interface
            implementation
            procedure Plain;
            begin
              inherited Ru<caret>n;
            end;
            end.
            """.trimIndent(),
        )
        assertNull(target)
    }

    // ---------------------------------------------------------------- usages and rename

    fun testFindUsagesOfAVirtualMethodIncludesTheInheritedCalls() {
        myFixture.configureByText(
            "u.pas",
            aHierarchy(
                """
                procedure TChild.Run(Step: Integer);
                begin
                  inherited Run(Step);
                end;
                function TChild.Calc(X: Integer): Integer;
                begin
                  Result := X;
                end;
                """.trimIndent(),
            ).replace("procedure Run(Step: Integer); virtual;", "procedure R<caret>un(Step: Integer); virtual;"),
        )
        val usages = myFixture.testFindUsages("u.pas")
        assertTrue(
            "the inherited call is a usage: ${usages.map { it.element?.text }}",
            usages.any { it.element?.text?.contains("inherited Run") == true || it.element?.parent?.text?.contains("inherited Run") == true },
        )
    }

    fun testRenamingTheAncestorsMethodRenamesTheInheritedCall() {
        myFixture.configureByText(
            "u.pas",
            """
            unit U;
            interface
            type
              TA = class
              public
                procedure G<caret>o; virtual;
              end;
              TB = class(TA)
              public
                procedure Go; override;
              end;
            implementation
            procedure TA.Go; begin end;
            procedure TB.Go;
            begin
              inherited Go;
            end;
            end.
            """.trimIndent(),
        )
        myFixture.renameElementAtCaret("Start")
        val text = myFixture.file.text
        assertTrue(text, text.contains("inherited Start;"))
        assertTrue(text, text.contains("procedure TA.Start;"))
    }
}
