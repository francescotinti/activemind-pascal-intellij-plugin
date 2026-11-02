package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.resolve.PascalScopes
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * A `PascalType.Named` computed from a stub keeps its members after the file is loaded (1.38.0).
 *
 * Found by the debugger's expression rewriter: the same type answered five members to the first
 * `membersOf` and none to the second, because the first walk loaded the AST, after which the stub path
 * declined and the type's `body` — null, from the stub — had nothing to walk.
 */
class PascalMembersAfterLoadTest : BasePlatformTestCase() {

    fun testMembersAreTheSameBeforeAndAfterTheFileIsLoaded() {
        myFixture.addFileToProject(
            "UBox.pas",
            """
            unit UBox;
            interface
            type
              TBox = class
              private
                FSize: Integer;
                function GetSize: Integer;
              public
                property Size: Integer read GetSize;
              end;
            implementation
            function TBox.GetSize: Integer;
            begin
              Result := FSize;
            end;
            end.
            """.trimIndent(),
        )
        val program = "program demo;\nuses UBox;\nvar Box: TBox;\nbegin\n  Box := nil; // here\nend.\n"
        val file = myFixture.configureByText("demo.pas", program)
        val anchor = file.findElementAt(program.indexOf("// here"))!!

        val declaration = PascalScopes.resolve(anchor, "Box")!!
        val type = PascalTypeInference.typeOfDeclaration(declaration)
        assertTrue("expected a named type, got $type", type is PascalType.Named)

        val first = PascalMembers.membersOf(type, anchor).map { it.name }
        val second = PascalMembers.membersOf(type, anchor).map { it.name }
        assertTrue("the first walk must see the members: $first", first.containsAll(listOf("FSize", "GetSize", "Size")))
        assertEquals("the second walk must see the same members", first, second)
        assertNotNull(PascalMembers.findMember(type, "GetSize", anchor))
    }
}
