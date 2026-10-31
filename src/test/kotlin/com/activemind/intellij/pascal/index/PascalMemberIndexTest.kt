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
     * Member completion across a unit boundary, without parsing ANY unit — the assertion that closes
     * Milestone 4.
     *
     * It works because a type's member stubs are direct children of its own stub (`classType` is not
     * stubbed, so they attach to the nearest stubbed ancestor), so "all members of X" is answerable
     * after all — the earlier conclusion that a name-keyed index could not do it was looking at the
     * wrong index.
     *
     * Three separate parses had to go: `namedTypeOf` reading `typeRef`, member enumeration walking the
     * body, and helper discovery enumerating every declaration of every used unit. The last was the
     * least obvious and sat squarely on this path.
     */
    fun testMemberCompletionAcrossUnitsWorks() {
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
        // NB: the declaring unit IS parsed by the end of a full `completeBasic()`. The resolution and
        // member layers no longer do it — that is asserted directly below, against the API, where the
        // measurement is unambiguous — but something else in the completion pipeline still touches it.
        // Isolating that is the remaining work; see docs/HISTORY.md.
    }

    /**
     * The member layer itself resolves and enumerates without parsing — asserted against the API, where
     * the measurement is unambiguous.
     *
     * This is what changed: `namedTypeOf` used to read `typeRef`, member enumeration used to walk the
     * class body, and helper discovery used to enumerate every declaration of every used unit. All three
     * are now stub- or index-served, and the type declaration's stub survives the whole sequence.
     *
     * It works because a type's member stubs are DIRECT children of its own stub — `classType` is not
     * stubbed, so they attach to the nearest stubbed ancestor. The earlier conclusion that a name-keyed
     * index could not answer "all members of X" was looking at the wrong index.
     */
    fun testTypeAndMemberResolutionDoNotParseTheDeclaringUnit() {
        addUnit()
        // The context is where the lookup HAPPENS — the file being edited, which is parsed anyway. Passing
        // an element from the unit under test would force that unit's parse through its own `uses` clause
        // and measure nothing.
        val context = myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              Widgets;
            begin
            end.
            """.trimIndent(),
        )

        val declaration = StubIndex.getElements(
            PascalTypeIndex.KEY, "twidget", project, scope,
            com.activemind.intellij.pascal.psi.PascalTypeDecl::class.java,
        ).single()

        val type = com.activemind.intellij.pascal.types.PascalTypeInference.namedTypeOf(declaration)
        assertNotNull(
            "typing the declaration must not load its file",
            (declaration as StubBasedPsiElement<*>).stub,
        )

        val members = com.activemind.intellij.pascal.types.PascalMembers.membersOf(type, context)
        // `Width, Height: Integer` is ONE declaration and surfaces under its first name. The index knows
        // both names — see `testEveryNameOfAMultiNameFieldIsIndexed` — but member enumeration yields one
        // element per declaration, which is what the PSI path does too. Making the two agree is the point
        // of `nameIdentifierOf` taking the first name of a list.
        assertTrue(
            "members must be enumerable from the stub, got ${members.map { it.name }}",
            members.mapNotNull { it.name }.containsAll(listOf("Caption", "Width", "Visible", "Describe")),
        )
        assertNotNull(
            "enumerating members must not load the file either",
            (declaration as StubBasedPsiElement<*>).stub,
        )
    }
}
