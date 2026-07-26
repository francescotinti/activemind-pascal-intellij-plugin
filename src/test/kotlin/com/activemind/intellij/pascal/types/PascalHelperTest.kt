package com.activemind.intellij.pascal.types

import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Class and record helpers (CLAUDE.md §3.3, tranche D).
 *
 * A helper injects members into an already-declared type without touching it. The decisive risk is
 * that `helper` is a CONTEXTUAL keyword: an ordinary identifier everywhere else, so a member may
 * legitimately be called `helper`. Both readings are asserted here.
 */
class PascalHelperTest : BasePlatformTestCase() {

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

    fun testClassHelperParses() = assertParsesCleanly(
        """
        program P;
        type
          TBar = class
            Value: Integer;
          end;
          TBarHelper = class helper for TBar
            function Doubled: Integer;
          end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * `record helper for <primitive>` is **Delphi** syntax. Verified with fpc 3.2.3: in `objfpc` it
     * is rejected (*"Syntax error, ":" expected but "FOR" found"*) unless
     * `{$modeswitch typehelpers}` is on; in `{$mode delphi}` it compiles. The parser is deliberately
     * mode-agnostic for now — being permissive is right for an IDE, and FPC stays the authority on
     * what actually compiles (CLAUDE.md §1.3 point 5).
     */
    fun testRecordHelperParses() = assertParsesCleanly(
        """
        program P;
        {${'$'}mode delphi}
        type
          TIntHelper = record helper for Integer
            function ToText: string;
          end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * `type helper for` — the objfpc spelling, enabled by `{$modeswitch typehelpers}`.
     *
     * Verified with fpc 3.2.3: this is the only way to extend a primitive in `objfpc`, so leaving it
     * out would make helpers unusable in the dialect this plugin targets first (CLAUDE.md §3.1).
     */
    fun testTypeHelperParses() = assertParsesCleanly(
        """
        program P;
        {${'$'}modeswitch typehelpers}
        type
          TStringHelper = type helper for AnsiString
            function Shout: AnsiString;
          end;
        begin
        end.
        """.trimIndent()
    )

    fun testTypeHelperMemberIsOfferedOnPrimitive() {
        val items = completionsFor(
            """
            program P;
            {${'$'}modeswitch typehelpers}
            type
              TStringHelper = type helper for AnsiString
                function Shout: AnsiString;
              end;
            var
              Text: AnsiString;
            begin
              Text.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the type helper's member must be offered, got $items", items.contains("Shout"))
    }

    fun testClassHelperWithAncestorParses() = assertParsesCleanly(
        """
        program P;
        type
          TBar = class
          end;
          TBaseHelper = class helper for TBar
          end;
          TDerivedHelper = class helper(TBaseHelper) for TBar
            procedure Extra;
          end;
        begin
        end.
        """.trimIndent()
    )

    /**
     * The decisive negative: `helper` here is a FIELD name, not the helper marker.
     *
     * This is what forces the pin to sit on `for` rather than on the marker: pinning earlier would
     * turn every member called `helper` into an unrecoverable error.
     */
    fun testMemberNamedHelperIsAField() {
        val items = completionsFor(
            """
            program P;
            type
              TFoo = class
                helper: Integer;
                Other: Integer;
              end;
            var
              Item: TFoo;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("a member called 'helper' is an ordinary field, got $items", items.contains("helper"))
        assertTrue("the sibling field must still parse, got $items", items.contains("Other"))
    }

    /** A truncated helper must not destroy the declarations that follow it. */
    fun testTruncatedHelperRecovers() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            type
              TBar = class
              end;
              TBarHelper = class helper for
            var
              Survivor: Integer;
            begin
            end.
            """.trimIndent()
        )
        val declarations = PsiTreeUtil.findChildrenOfType(
            myFixture.file,
            com.activemind.intellij.pascal.psi.PascalVarDecl::class.java,
        )
        assertTrue(
            "the declaration after a truncated helper must survive",
            declarations.any { it.name == "Survivor" },
        )
    }

    // ---------------------------------------------------------------- members

    fun testHelperMemberIsOfferedOnExtendedType() {
        val items = completionsFor(
            """
            program P;
            type
              TBar = class
              public
                OwnMember: Integer;
              end;
              TBarHelper = class helper for TBar
                function Doubled: Integer;
              end;
            var
              Item: TBar;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the type's own member, got $items", items.contains("OwnMember"))
        assertTrue("the helper's member must be offered too, got $items", items.contains("Doubled"))
    }

    fun testHelperMemberIsOfferedOnInheritedType() {
        val items = completionsFor(
            """
            program P;
            type
              TBase = class
              public
                BaseMember: Integer;
              end;
              TDerived = class(TBase)
              end;
              TBaseHelper = class helper for TBase
                function FromHelper: Integer;
              end;
            var
              Item: TDerived;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("inherited member, got $items", items.contains("BaseMember"))
        assertTrue("a helper on the ancestor also applies to the descendant, got $items",
            items.contains("FromHelper"))
    }

    /**
     * A derived helper, in the only shape Free Pascal accepts.
     *
     * Verified with fpc 3.2.3: a derived class helper must extend the base helper's type or a
     * subclass of it — extending an unrelated type is rejected with *"Derived class helper must
     * extend a subclass of X or the class itself"*. Both members are then reachable on the
     * subclass.
     */
    fun testDerivedHelperMembersAreOfferedOnTheSubclass() {
        val items = completionsFor(
            """
            program P;
            type
              TBase = class
              end;
              TDerived = class(TBase)
              end;
              TBaseHelper = class helper for TBase
                function FromBaseHelper: Integer;
              end;
              TDerivedHelper = class helper(TBaseHelper) for TDerived
                function FromDerivedHelper: Integer;
              end;
            var
              Item: TDerived;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the derived helper's own member, got $items", items.contains("FromDerivedHelper"))
        assertTrue("the base helper's member, got $items", items.contains("FromBaseHelper"))
    }

    /**
     * Only the LAST helper declared for a type is in effect.
     *
     * Verified with fpc 3.2.3: with two helpers for the same class, calling a method of the earlier
     * one fails with *"identifier idents no member"*. Merging both would make the IDE offer code the
     * compiler rejects, which is worse than offering nothing (CLAUDE.md §1.3, §34).
     */
    fun testOnlyTheLastHelperForATypeApplies() {
        val items = completionsFor(
            """
            program P;
            type
              TBar = class
              end;
              THelperA = class helper for TBar
                function FromA: Integer;
              end;
              THelperB = class helper for TBar
                function FromB: Integer;
              end;
            var
              Item: TBar;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the last helper is the active one, got $items", items.contains("FromB"))
        assertFalse(
            "an earlier helper for the same type is shadowed entirely, not merged: $items",
            items.contains("FromA"),
        )
    }

    /** A helper in the current file is closer in scope than one imported from a unit. */
    fun testLocalHelperWinsOverImportedHelper() {
        myFixture.addFileToProject(
            "helpers.pas",
            """
            unit Helpers;
            interface
            type
              TIntHelper = record helper for Integer
                function FromUnit: string;
              end;
            implementation
            end.
            """.trimIndent()
        )
        val items = completionsFor(
            """
            program P;
            uses
              Helpers;
            type
              TLocalIntHelper = record helper for Integer
                function FromLocal: string;
              end;
            var
              Value: Integer;
            begin
              Value.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("the local helper is the closest in scope, got $items", items.contains("FromLocal"))
        assertFalse("the imported helper is shadowed by the local one: $items", items.contains("FromUnit"))
    }

    /** A helper hides a member of the same name declared on the type itself. */
    fun testHelperMemberShadowsDeclaredMember() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            type
              TBar = class
              public
                function Describe: string;
              end;
              TBarHelper = class helper for TBar
                function Describe: string;
              end;
            var
              Item: TBar;
            begin
              Item.Desc<caret>ribe;
            end.
            """.trimIndent()
        )
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull("Describe must resolve", target)

        val owner = PsiTreeUtil.getParentOfType(
            target!!,
            com.activemind.intellij.pascal.psi.PascalTypeDecl::class.java,
        )
        assertEquals("the helper's member must win over the type's own", "TBarHelper", owner?.name)
    }

    /** Helpers are scoped: one declared in a unit that is not used must not apply. */
    fun testHelperFromUnusedUnitDoesNotApply() {
        myFixture.addFileToProject(
            "helpers.pas",
            """
            unit Helpers;
            interface
            type
              TIntHelper = record helper for Integer
                function Unreachable: string;
              end;
            implementation
            end.
            """.trimIndent()
        )
        val items = completionsFor(
            """
            program P;
            var
              Value: Integer;
            begin
              Value.<caret>
            end.
            """.trimIndent()
        )
        assertFalse(
            "a helper from a unit that is not in `uses` must not contribute: $items",
            items.contains("Unreachable"),
        )
    }

    fun testHelperFromUsedUnitApplies() {
        myFixture.addFileToProject(
            "helpers.pas",
            """
            unit Helpers;
            interface
            type
              TIntHelper = record helper for Integer
                function ToText: string;
              end;
            implementation
            end.
            """.trimIndent()
        )
        val items = completionsFor(
            """
            program P;
            uses
              Helpers;
            var
              Value: Integer;
            begin
              Value.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("a helper from a used unit must contribute, got $items", items.contains("ToText"))
    }
}
