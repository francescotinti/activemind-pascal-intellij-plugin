package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Heritage: a class inherits from its base class only. Interfaces it lists are contracts, not
 * a source of inherited members.
 */
class PascalHeritageTest : BasePlatformTestCase() {

    private fun memberNamesOfferedOn(receiverDecl: String, text: String): List<String> {
        myFixture.configureByText("Test.pas", text)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    /** BUG 2: interface members must NOT be inherited by an implementing class. */
    fun testInterfaceMembersAreNotInheritedByImplementingClass() {
        val items = memberNamesOfferedOn(
            "Item",
            """
            program P;
            type
              IBaz = interface
                procedure FromInterface;
              end;
              TBar = class
              public
                FromBaseClass: Integer;
              end;
              TFoo = class(TBar, IBaz)
              public
                OwnMember: Integer;
              end;
            var
              Item: TFoo;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("own member must be offered, got $items", items.contains("OwnMember"))
        assertTrue("base-class member must be inherited, got $items", items.contains("FromBaseClass"))
        assertFalse(
            "an interface member is a contract, not an inherited member: $items",
            items.contains("FromInterface"),
        )
    }

    fun testInterfaceInheritsFromParentInterface() {
        val items = memberNamesOfferedOn(
            "Item",
            """
            program P;
            type
              IBase = interface
                procedure FromBase;
              end;
              IChild = interface(IBase)
                procedure FromChild;
              end;
            var
              Item: IChild;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("own member, got $items", items.contains("FromChild"))
        assertTrue("a parent interface DOES contribute members, got $items", items.contains("FromBase"))
    }

    /** Negative: an unresolvable ancestor must never be treated as a base class. */
    fun testUnresolvableAncestorContributesNothing() {
        val items = memberNamesOfferedOn(
            "Item",
            """
            program P;
            type
              TFoo = class(TCompletelyUnknown)
              public
                OwnMember: Integer;
              end;
            var
              Item: TFoo;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        assertTrue("own member must still work, got $items", items.contains("OwnMember"))
    }
}
