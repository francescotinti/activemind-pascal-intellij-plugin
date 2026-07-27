package com.activemind.intellij.pascal.navigation

import com.intellij.psi.PsiNamedElement
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Go to Symbol (CLAUDE.md §11.8).
 *
 * Driven through `myFixture` so the real chooser machinery is exercised, not just the contributor's
 * internals: a contributor that compiles but is registered wrongly would still pass a unit test of its
 * own methods.
 */
class PascalGotoSymbolTest : BasePlatformTestCase() {

    private fun addProject() {
        myFixture.addFileToProject(
            "toolbox.pas",
            """
            unit Toolbox;
            interface
            const
              MaxItems = 10;
            type
              TWidget = class
              end;
            function BuildWidget: TWidget;
            implementation
            type
              TPrivateHelperType = class
              end;
            function BuildWidget: TWidget;
            begin
              Result := nil;
            end;
            end.
            """.trimIndent()
        )
    }

    /** The chooser needs a real pattern; an empty one yields nothing by design. */
    private fun symbolNames(pattern: String): List<String> =
        myFixture.getGotoSymbolResults(pattern, false, null)
            .mapNotNull { (it as? PsiNamedElement)?.name }

    fun testTypesRoutinesAndConstantsAreOffered() {
        addProject()
        assertTrue("expected TWidget, got ${symbolNames("TWidget")}", symbolNames("TWidget").contains("TWidget"))
        assertTrue("expected BuildWidget, got ${symbolNames("BuildWidget")}", symbolNames("BuildWidget").contains("BuildWidget"))
        assertTrue("expected MaxItems, got ${symbolNames("MaxItems")}", symbolNames("MaxItems").contains("MaxItems"))
    }

    fun testUnitNamesAreOffered() {
        addProject()
        assertTrue("expected the unit, got ${symbolNames("Toolbox")}", symbolNames("Toolbox").contains("Toolbox"))
    }

    /**
     * A unit-private declaration IS a valid Go to Symbol destination.
     *
     * §12.2 constrains what an *importer* may see, not what the author of the project may navigate to.
     * Hiding it here would make a declaration that plainly exists unreachable.
     */
    fun testImplementationOnlyDeclarationsAreStillReachable() {
        addProject()
        assertTrue(
            "a unit-private type must be reachable, got ${symbolNames("TPrivateHelperType")}",
            symbolNames("TPrivateHelperType").contains("TPrivateHelperType"),
        )
    }

    /** Members are reachable too, which is what the member index buys today. */
    fun testClassMembersAreOffered() {
        myFixture.addFileToProject(
            "widgets.pas",
            """
            unit Widgets;
            interface
            type
              TColour = (Crimson, Cobalt);
              TWidget = class
              public
                Caption: AnsiString;
                property Visible: Boolean;
                function Describe: AnsiString;
              end;
            implementation
            function TWidget.Describe: AnsiString;
            begin
              Result := Caption;
            end;
            end.
            """.trimIndent()
        )
        listOf("Caption", "Visible", "Describe", "Crimson").forEach { name ->
            assertTrue(
                "expected $name to be reachable, got ${symbolNames(name)}",
                symbolNames(name).contains(name),
            )
        }
    }
}
