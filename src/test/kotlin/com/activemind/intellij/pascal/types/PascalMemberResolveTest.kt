package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalMemberResolveTest : BasePlatformTestCase() {

    private fun resolvedNameAtCaret(text: String): String? {
        myFixture.configureByText("Test.pas", text)
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        return (target as? PascalNamedElement)?.name
    }

    fun testResolvesFieldThroughReceiver() {
        val name = resolvedNameAtCaret(
            """
            program P;
            type
              TPerson = class
                Name: string;
              end;
            var
              Person: TPerson;
            begin
              Person.Na<caret>me := 'x';
            end.
            """.trimIndent()
        )
        assertEquals("Name", name)
    }

    fun testResolvesMethodThroughReceiver() {
        val name = resolvedNameAtCaret(
            """
            program P;
            type
              TPerson = class
                function Describe: string;
              end;
            var
              Person: TPerson;
            begin
              WriteLn(Person.Descr<caret>ibe);
            end.
            """.trimIndent()
        )
        assertEquals("Describe", name)
    }

    fun testResolvesInheritedField() {
        val name = resolvedNameAtCaret(
            """
            program P;
            type
              TBase = class
                Id: Integer;
              end;
              TChild = class(TBase)
                Extra: string;
              end;
            var
              Item: TChild;
            begin
              Item.I<caret>d := 1;
            end.
            """.trimIndent()
        )
        assertEquals("inherited member must resolve", "Id", name)
    }

    fun testMemberResolutionIsCaseInsensitive() {
        val name = resolvedNameAtCaret(
            """
            program P;
            type
              TPerson = class
                Name: string;
              end;
            var
              Person: TPerson;
            begin
              Person.NA<caret>ME := 'x';
            end.
            """.trimIndent()
        )
        assertEquals("Name", name)
    }

    fun testResolvesThroughTypeAlias() {
        val name = resolvedNameAtCaret(
            """
            program P;
            type
              TPerson = class
                Name: string;
              end;
              TAlias = TPerson;
            var
              Person: TAlias;
            begin
              Person.Na<caret>me := 'x';
            end.
            """.trimIndent()
        )
        assertEquals("alias must be followed to the underlying class", "Name", name)
    }

    fun testUnknownMemberStaysUnresolved() {
        val name = resolvedNameAtCaret(
            """
            program P;
            type
              TPerson = class
                Name: string;
              end;
            var
              Person: TPerson;
            begin
              Person.Nowhe<caret>re := 1;
            end.
            """.trimIndent()
        )
        assertNull("a member that does not exist must not resolve", name)
    }

    /** BUG 3: the middle segment of a chain must be typed as a member, not looked up lexically. */
    fun testResolvesChainedMemberAccess() {
        val name = resolvedNameAtCaret(
            """
            program P;
            type
              TAddress = class
              public
                City: string;
              end;
              TPerson = class
              public
                Address: TAddress;
              end;
            var
              Person: TPerson;
            begin
              Person.Address.Ci<caret>ty := 'x';
            end.
            """.trimIndent()
        )
        assertEquals("City", name)
    }

    fun testMemberCompletionAfterDot() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            type
              TPerson = class
                Name: string;
                Age: Integer;
              end;
            var
              Person: TPerson;
            begin
              Person.<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("expected Name among $items", items.contains("Name"))
        assertTrue("expected Age among $items", items.contains("Age"))
        assertFalse("must not offer unrelated locals after a dot: $items", items.contains("Person"))
    }

    /**
     * Completion at the end of a CHAIN: `O.Inner.<caret>`.
     *
     * Chained *resolve* (`a.b.c`) already worked, but completion did not, because the contributor
     * handed over the whole postfix expression — which during completion also contains the dummy
     * identifier the platform inserts at the caret. Member lookup then searched for that dummy name
     * and found nothing, so the popup was empty for every chain longer than one link.
     */
    fun testCompletionAtTheEndOfAChain() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            type
              TInner = class
              public
                Leaf: Integer;
              end;
              TOuter = class
              public
                Inner: TInner;
              end;
            var
              O: TOuter;
            begin
              O.Inner.<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("member of the chain's last link, got $items", items.contains("Leaf"))
        assertFalse("must not offer the intermediate member again: $items", items.contains("Inner"))
    }
}
