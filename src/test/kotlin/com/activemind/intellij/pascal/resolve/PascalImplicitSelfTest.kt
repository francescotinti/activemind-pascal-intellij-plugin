package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The implicit `Self`: inside `procedure TFoo.Bar;` the members of `TFoo` — and of its ancestors — are in
 * scope, after the routine's own parameters and locals and before the rest of the unit.
 *
 * Until 1.21.0 nothing injected them. The scope walk climbs the lexical parents, and a method body in the
 * implementation section has the unit, not the class, above it: `FCount := 1` resolved to nothing, so
 * there was no navigation, no usage and — the reason it was found — no Safe Delete conflict for a field
 * used only by methods. The unresolved-reference inspection never showed it because it stays silent on
 * any file with a compiler directive, which is every real one.
 */
class PascalImplicitSelfTest : BasePlatformTestCase() {

    private fun resolvedAtCaret(text: String, fileName: String = "u.pas"): PascalNamedElement? {
        myFixture.configureByText(fileName, text)
        return myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve() as? PascalNamedElement
    }

    private fun aClassWithMembers(body: String) = """
        unit U;
        interface
        type
          TCounter = class
          private
            FCount: Integer;
            procedure Bump;
          public
            property Count: Integer read FCount;
            procedure Run(Step: Integer);
          end;
        implementation
        $body
        end.
    """.trimIndent()

    // ---------------------------------------------------------------- the owner's own members

    fun testAFieldResolvesInsideAMethodBody() {
        val target = resolvedAtCaret(
            aClassWithMembers(
                """
                procedure TCounter.Run(Step: Integer);
                begin
                  FCou<caret>nt := FCount + Step;
                end;
                """.trimIndent(),
            ),
        )
        assertTrue("resolved to the field, got $target", target is PascalFieldDecl)
        assertEquals("FCount", target?.name)
    }

    fun testAMethodResolvesInsideAnotherMethodBody() {
        val target = resolvedAtCaret(
            aClassWithMembers(
                """
                procedure TCounter.Run(Step: Integer);
                begin
                  Bu<caret>mp;
                end;
                """.trimIndent(),
            ),
        )
        assertTrue("resolved to the method declaration, got $target", target is PascalRoutineDecl)
        assertEquals("Bump", target?.name)
    }

    fun testAPropertyResolvesInsideAMethodBody() {
        val target = resolvedAtCaret(
            aClassWithMembers(
                """
                procedure TCounter.Run(Step: Integer);
                begin
                  WriteLn(Cou<caret>nt);
                end;
                """.trimIndent(),
            ),
        )
        assertTrue("resolved to the property, got $target", target is PascalPropertyDecl)
    }

    fun testANestedRoutineOfAMethodSeesTheFields() {
        val target = resolvedAtCaret(
            aClassWithMembers(
                """
                procedure TCounter.Run(Step: Integer);
                  procedure Inner;
                  begin
                    FCou<caret>nt := 0;
                  end;
                begin
                  Inner;
                end;
                """.trimIndent(),
            ),
        )
        assertTrue("resolved to the field, got $target", target is PascalFieldDecl)
    }

    // ---------------------------------------------------------------- what wins over a member

    fun testALocalShadowsAField() {
        val target = resolvedAtCaret(
            aClassWithMembers(
                """
                procedure TCounter.Run(Step: Integer);
                var
                  FCount: string;
                begin
                  FCou<caret>nt := 'local';
                end;
                """.trimIndent(),
            ),
        )
        assertTrue("the local wins, got $target", target is PascalVarDecl)
    }

    fun testAParameterShadowsAField() {
        val target = resolvedAtCaret(
            aClassWithMembers(
                """
                procedure TCounter.Run(Step: Integer);
                begin
                  St<caret>ep := 1;
                end;
                """.trimIndent(),
            ),
        )
        assertTrue("the parameter wins, got $target", target is PascalParameter)
    }

    // ---------------------------------------------------------------- ancestors, across units

    fun testAProtectedMemberOfAnAncestorInAnotherUnitResolves() {
        myFixture.addFileToProject(
            "base.pas",
            """
            unit Base;
            interface
            type
              TBase = class
              strict private
                FHidden: Integer;
              private
                FUnitPrivate: Integer;
              protected
                FShared: Integer;
                procedure Hook; virtual;
              end;
            implementation
            procedure TBase.Hook;
            begin
            end;
            end.
            """.trimIndent(),
        )
        val text = """
            unit U;
            interface
            uses Base;
            type
              TChild = class(TBase)
              public
                procedure Run;
              end;
            implementation
            procedure TChild.Run;
            begin
              FSha<caret>red := 1;
              Hook;
            end;
            end.
        """.trimIndent()
        val target = resolvedAtCaret(text)
        assertTrue("the protected field of the ancestor, got $target", target is PascalFieldDecl)

        val hook = resolvedAtCaret(text.replace("FSha<caret>red := 1;\n  Hook;", "FShared := 1;\n  Ho<caret>ok;"))
        assertTrue("the virtual method of the ancestor, got $hook", hook is PascalRoutineDecl)

        val hidden = resolvedAtCaret(text.replace("FSha<caret>red", "FShared").replace("Hook;", "FHid<caret>den := 2;"))
        assertNull("strict private of another unit is not visible", hidden)

        val unitPrivate = resolvedAtCaret(text.replace("FSha<caret>red", "FShared").replace("Hook;", "FUnitPri<caret>vate := 2;"))
        assertNull("private of another unit is not visible from a descendant", unitPrivate)
    }

    fun testAPrivateMemberOfAnAncestorInTheSameUnitResolves() {
        val target = resolvedAtCaret(
            """
            unit U;
            interface
            type
              TBase = class
              private
                FUnitPrivate: Integer;
              end;
              TChild = class(TBase)
              public
                procedure Run;
              end;
            implementation
            procedure TChild.Run;
            begin
              FUnitPri<caret>vate := 1;
            end;
            end.
            """.trimIndent(),
        )
        assertTrue("private is unit-wide in Pascal, got $target", target is PascalFieldDecl)
    }

    // ---------------------------------------------------------------- where it does not apply

    fun testAPlainRoutineSeesNoClassMembers() {
        val target = resolvedAtCaret(
            aClassWithMembers(
                """
                procedure Helper;
                begin
                  FCou<caret>nt := 1;
                end;
                """.trimIndent(),
            ),
        )
        assertNull("a unit-level routine has no implicit Self", target)
    }

    fun testTheOwnerNameItselfStillResolvesToTheClass() {
        val target = resolvedAtCaret(
            aClassWithMembers(
                """
                procedure TCou<caret>nter.Run(Step: Integer);
                begin
                end;
                """.trimIndent(),
            ),
        )
        assertEquals("TCounter", target?.name)
    }
}
