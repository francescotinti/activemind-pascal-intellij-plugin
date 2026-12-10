package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * `type` and `const` sections inside a class body (`TFPList` in `classesh.inc`, line 234: `public Type
 * TDirection = (FromBeginning, FromEnd);`). A class body that contains one used to fail as a whole — the
 * body is optional, so the type declaration ended at the heritage and every member spilled into the type
 * section as debris. A visibility word right after a nested `const` section must still be a visibility word,
 * which is why the member form of `constDecl` looks ahead for `=` or `:`. Compiles with fpc 3.2.3.
 */
class PascalNestedSectionsTest : BasePlatformTestCase() {

    fun testTypeAndConstSectionsInsideAClassBody() {
        val file = myFixture.configureByText(
            "Nested.pas",
            """
            program Nested;
            type
              TFPList = class(TObject)
              private
                FCount: Integer;
              public
                Type
                  TDirection = (FromBeginning, FromEnd);
                  TPair = record A, B: Integer; end;
                const
                  DefaultCapacity = 16;
                  Name = 'list';
              protected
                function Get(Index: Integer): Pointer;
              public
                class procedure Error(const Msg: string; Data: PtrInt);
                class var Instances: Integer;
                function IndexOfItem(Item: Pointer; Direction: TDirection): Integer;
                property Count: Integer read FCount;
              end;
              TAfter = Integer;
            begin
            end.
            """.trimIndent(),
        )
        val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { "${it.errorDescription} at '${it.text.take(20)}'" }
        assertEquals("unexpected parse errors", emptyList<String>(), errors)
        assertEquals(listOf("TFPList", "TDirection", "TPair", "TAfter"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        assertEquals(listOf("DefaultCapacity", "Name"), PsiTreeUtil.findChildrenOfType(file, PascalConstDecl::class.java).map { it.name })
        assertEquals(listOf("Get", "Error", "IndexOfItem"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
    }

    /**
     * A visibility word after a nested section is a visibility word, not a broken declaration. `typeDecl`
     * recovers with `recoverWhile`, so without a guard `public` was read as a type name, reported as an error
     * and swallowed — the body still parsed, but every class with nested sections carried spurious errors
     * (`TThread`, `TOSVersion`).
     */
    fun testAVisibilityWordAfterANestedSectionIsNotAnError() {
        val file = myFixture.configureByText(
            "Nested.pas",
            """
            program Nested;
            type
              T = class
              private type
                PE = ^Integer;
              public type
                TT = Integer;
              public const
                C = 1;
              private
                class var F: Integer;
              end;
            begin
            end.
            """.trimIndent(),
        )
        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { "${it.errorDescription} at '${it.text.take(20)}'" })
    }

    /**
     * The guard must not cost the rest of a top-level section while the user is typing: `TFoo` without its
     * `=` yet is a broken declaration, and the one after it still parses.
     */
    fun testAnIncompleteDeclarationDoesNotLoseTheRestOfTheSection() {
        val file = myFixture.configureByText(
            "Typing.pas",
            "program Typing;\ntype\n  TFoo\n  TBar = Integer;\nconst\n  A\n  B = 2;\nbegin\nend.",
        )
        assertEquals(listOf("TFoo", "TBar"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        assertTrue(PsiTreeUtil.findChildrenOfType(file, PascalConstDecl::class.java).map { it.name }.contains("B"))
    }

    /**
     * A nested constant or type is a member: `TFPList.DefaultCapacity`, `TFPList.TDirection`. The stub path
     * already says so — every stub under the class's `typeDecl` stub is a member — so the PSI path must agree
     * (CLAUDE.md §20.4), or a name would resolve only while its file is not open.
     */
    fun testNestedConstantsAndTypesAreMembers() {
        val file = myFixture.configureByText(
            "Nested.pas",
            """
            program Nested;
            type
              TFPList = class(TObject)
              public
                type TDirection = (FromBeginning, FromEnd);
                const DefaultCapacity = 16;
              end;
            var
              D: TFPList.TDirection;
            begin
              WriteLn(TFPList.DefaultCapacity);
            end.
            """.trimIndent(),
        )
        val constant = file.findReferenceAt(file.text.indexOf("DefaultCapacity);") + 1)?.resolve()
        assertTrue("TFPList.DefaultCapacity resolves to the nested constant, got $constant", constant is PascalConstDecl)
        // `D: TFPList.TDirection` — a type name qualified by a TYPE, not a unit — goes through the type-name
        // reference, which knows unit qualifiers only. Not resolved yet: ROADMAP, resolution gaps.
    }

    /**
     * `var` among the members: it says fields follow, which a nested `type` or `const` section makes
     * necessary. Compiles with fpc 3.2.3 and prints 1. The body used to fail as a whole at the word.
     */
    fun testVarAmongTheMembersOfAClass() {
        val file = myFixture.configureByText("fvar.pas", """
            program fvar;
            {${'$'}mode objfpc}
            type
              TG = class
              private
                type TInner = Integer;
              private var
                FA: Integer;
                FB: TInner;
              public
                const Limit = 3;
                var FC: Integer;
                class var FD: Integer;
                var FE: Integer;
                procedure Run;
              end;
            procedure TG.Run;
            begin
              FA := Limit; FB := FA; FC := FB; FD := FC; FE := FD;
              WriteLn(FE);
            end;
            var G: TG;
            begin
              G := TG.Create; G.Run; G.Free;
            end.
        """.trimIndent())

        val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { "${it.errorDescription} at '${it.text.take(20)}'" }
        assertEquals("unexpected parse errors", emptyList<String>(), errors)
        assertEquals(
            listOf("FA", "FB", "FC", "FD", "FE"),
            PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalFieldDecl::class.java).map { it.name },
        )
        assertEquals(listOf("Run", "Run"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
    }

    /** Truncated: `var` typed, the field not yet. */
    fun testVarWithNoFieldYetCostsNothingAround() {
        val file = myFixture.configureByText(
            "fvar2.pas",
            "program P;\ntype\n  TG = class\n  private var\n  public\n    procedure Run;\n  end;\n  TAfter = Integer;\nbegin\nend.",
        )

        assertEquals(listOf("TG", "TAfter"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        assertEquals(listOf("Run"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
    }
}
