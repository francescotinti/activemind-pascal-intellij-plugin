package com.activemind.intellij.pascal.index

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.psi.PsiElement
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Member stubs and `PascalMemberIndex` (CLAUDE.md §11.5) — the last open stage of Milestone 4.
 *
 * Until now member resolution read PSI, so completing after a `.` on a type declared in another unit
 * parsed that unit. The canary is the same one that caught the directory-wide parse: a member obtained
 * through the index must be **stub-backed**, which is only true while its file's AST has not loaded.
 */
class PascalMemberIndexTest : BasePlatformTestCase() {

    private val scope: GlobalSearchScope get() = GlobalSearchScope.allScope(project)

    private fun membersNamed(name: String): List<PsiElement> =
        StubIndex.getElements(PascalMemberIndex.KEY, name, project, scope, PsiElement::class.java).toList()

    private fun addUnit() {
        myFixture.addFileToProject(
            "widgets.pas",
            """
            unit Widgets;
            interface
            type
              TColour = (Red, Green, Blue);
              TWidget = class
              public
                Caption: AnsiString;
                Width, Height: Integer;
                property Visible: Boolean;
                function Describe: AnsiString;
              end;
              TPoint = record
                X, Y: Integer;
              end;
            implementation
            function TWidget.Describe: AnsiString;
            begin
              Result := Caption;
            end;
            end.
            """.trimIndent()
        )
    }

    fun testFieldsAreIndexed() {
        addUnit()
        assertEquals("Caption", (membersNamed("caption").single() as PascalNamedElement).name)
    }

    /** `Width, Height: Integer` is one declaration with two names; both must be keys. */
    fun testEveryNameOfAMultiNameFieldIsIndexed() {
        addUnit()
        assertTrue("Width must be indexed", membersNamed("width").isNotEmpty())
        assertTrue("Height must be indexed", membersNamed("height").isNotEmpty())
    }

    fun testMethodsAreIndexed() {
        addUnit()
        assertTrue("Describe must be indexed", membersNamed("describe").isNotEmpty())
    }

    fun testPropertiesAreIndexed() {
        addUnit()
        assertEquals("Visible", (membersNamed("visible").single() as PascalNamedElement).name)
    }

    fun testEnumMembersAreIndexed() {
        addUnit()
        listOf("red", "green", "blue").forEach {
            assertTrue("$it must be indexed", membersNamed(it).isNotEmpty())
        }
    }

    fun testRecordFieldsAreIndexed() {
        addUnit()
        assertTrue("a record's fields count as members", membersNamed("x").isNotEmpty())
    }

    fun testKeysAreNormalised() {
        addUnit()
        assertTrue("only the normalised key is stored", membersNamed("Caption").isEmpty())
    }

    fun testUnknownMemberYieldsNothing() {
        addUnit()
        assertTrue(membersNamed("nosuchmember").isEmpty())
    }

    /** The point of the stage: a member is reachable without parsing its unit. */
    fun testMembersFromTheIndexAreStubBacked() {
        addUnit()
        val member = membersNamed("caption").single()
        assertNotNull(
            "a member must be reachable from the index without parsing its unit",
            (member as? StubBasedPsiElement<*>)?.stub,
        )
    }

    /**
     * Member completion across a unit boundary works — and, for now, still parses the declaring unit.
     *
     * This records a **known limitation**, measured rather than assumed: after the completion below,
     * a member of the declaring unit obtained from the index has a null stub, i.e. that unit's AST was
     * loaded. Unrelated units are untouched, which is what the assertion at the end pins down.
     *
     * The reason is structural. Completion needs *all* members of a type, and a name-keyed index cannot
     * answer "everything belonging to X" — so `PascalMembers` still walks the class body. Closing it needs
     * either a second index keyed by owner, or a stub-tree walk from the type's own stub. Named lookup
     * (`Item.Caption`) is already answerable from the index, which is what Go to Symbol uses.
     *
     * The test asserts the current behaviour deliberately, so that making enumeration stub-based makes it
     * fail and prompts an update instead of silently changing.
     */
    fun testMemberCompletionAcrossUnitsWorksButStillParsesTheDeclaringUnit() {
        addUnit()
        myFixture.addFileToProject(
            "bystander.pas",
            """
            unit Bystander;
            interface
            type
              TBystander = class
              public
                UntouchedField: Integer;
              end;
            implementation
            end.
            """.trimIndent()
        )
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              Widgets;
            var
              Item: TWidget;
            begin
              Item.<caret>
            end.
            """.trimIndent()
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("members of the imported type must be offered, got $items", items.contains("Caption"))
        assertTrue("multi-name fields too, got $items", items.contains("Width"))

        assertNotNull(
            "an unrelated unit must not have been parsed",
            (membersNamed("untouchedfield").single() as? StubBasedPsiElement<*>)?.stub,
        )
        assertNull(
            "known limitation: enumerating members still parses the declaring unit",
            (membersNamed("caption").single() as? StubBasedPsiElement<*>)?.stub,
        )
    }
}
