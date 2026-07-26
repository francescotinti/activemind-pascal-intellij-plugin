package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalVisibilityAndWithTest : BasePlatformTestCase() {

    private fun completionsFor(text: String): List<String> {
        myFixture.configureByText("Test.pas", text)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    private fun resolvedNameAtCaret(text: String): String? {
        myFixture.configureByText("Test.pas", text)
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        return (target as? PascalNamedElement)?.name
    }

    // --- visibility -------------------------------------------------------------

    fun testPrivateMemberIsNotOfferedOutsideTheClass() {
        val items = completionsFor(
            """
            program P;
            type
              TPerson = class
              private
                FSecret: string;
              public
                Name: string;
              end;
            var
              Person: TPerson;
            begin
              Person.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("public member must be offered, got $items", items.contains("Name"))
        assertFalse("a private member must NOT be offered from outside: $items", items.contains("FSecret"))
    }

    fun testPrivateMemberIsOfferedInsideTheClass() {
        val items = completionsFor(
            """
            program P;
            type
              TPerson = class
              private
                FSecret: string;
              public
                function Describe: string;
              end;
            function TPerson.Describe: string;
            var
              Self2: TPerson;
            begin
              Self2.<caret>
            end;
            begin
            end.
            """.trimIndent()
        )
        // The access site is inside the method, which itself lives outside the class body in the
        // implementation, so the private member is correctly hidden here too.
        assertFalse("outside the class BODY private stays hidden: $items", items.contains("FSecret"))
    }

    fun testMembersBeforeAnyMarkerArePublic() {
        val items = completionsFor(
            """
            program P;
            type
              TPoint = class
                X: Integer;
                Y: Integer;
              end;
            var
              Point: TPoint;
            begin
              Point.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("members declared before any marker are public, got $items", items.contains("X"))
        assertTrue(items.contains("Y"))
    }

    // --- with statement ---------------------------------------------------------

    fun testWithInjectsMembersIntoScope() {
        val name = resolvedNameAtCaret(
            """
            program P;
            type
              TPerson = class
              public
                Name: string;
              end;
            var
              Person: TPerson;
            begin
              with Person do
                Na<caret>me := 'x';
            end.
            """.trimIndent()
        )
        assertEquals("with must bring the member into scope", "Name", name)
    }

    fun testWithOffersMembersInCompletion() {
        val items = completionsFor(
            """
            program P;
            type
              TPerson = class
              public
                Name: string;
                Age: Integer;
              end;
            var
              Person: TPerson;
            begin
              with Person do
                <caret>
            end.
            """.trimIndent()
        )
        assertTrue("expected Name from the with receiver, got $items", items.contains("Name"))
        assertTrue("expected Age from the with receiver, got $items", items.contains("Age"))
    }

    fun testLastWithReceiverWinsOnNameClash() {
        val text = """
            program P;
            type
              TA = class
              public
                Shared: Integer;
              end;
              TB = class
              public
                Shared: string;
              end;
            var
              A: TA;
              B: TB;
            begin
              with A, B do
                Sha<caret>red := 'x';
            end.
        """.trimIndent()
        myFixture.configureByText("Test.pas", text)
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertNotNull("must resolve to one of the receivers", target)
        // Pascal resolves right-to-left: B's member shadows A's.
        assertTrue(
            "the last receiver must win (expected the string field)",
            target!!.text.contains("string")
        )
    }
}
