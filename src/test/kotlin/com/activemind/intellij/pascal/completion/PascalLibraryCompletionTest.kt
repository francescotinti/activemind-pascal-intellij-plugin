package com.activemind.intellij.pascal.completion

import com.intellij.codeInsight.lookup.Lookup
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Completing a name the file has not imported, and importing it (CLAUDE.md §13.1 level 3, §17.3).
 *
 * A project unit stands in for the standard library. That is not a shortcut: once the FPC sources are
 * indexed as a library they travel the same path — an interface-visible declaration, found by name in
 * the stub index, attributed to the unit that exports it. Testing it this way keeps the suite
 * independent of whether the machine running it has the FPC sources installed at all.
 */
class PascalLibraryCompletionTest : BasePlatformTestCase() {

    private fun addLibraryUnit() {
        myFixture.addFileToProject(
            "textkit.pas",
            """
            unit TextKit;
            interface
            function Shorten(const Value: AnsiString; Limit: Integer): AnsiString;
            function ShortenAll(const Value: AnsiString): AnsiString;
            procedure Announce;
            procedure AnnounceAll;
            type
              TShortener = class
              end;
            implementation
            function Shorten(const Value: AnsiString; Limit: Integer): AnsiString;
            begin
              Result := Value;
            end;
            function ShortenAll(const Value: AnsiString): AnsiString;
            begin
              Result := Value;
            end;
            procedure Announce;
            begin
            end;
            procedure AnnounceAll;
            begin
            end;
            end.
            """.trimIndent(),
        )
    }

    private fun completeIn(body: String): List<String> {
        addLibraryUnit()
        myFixture.configureByText("Main.pas", body)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    fun testARoutineFromAUnitThatIsNotImportedIsOffered() {
        val items = completeIn(
            """
            program Main;
            begin
              Shorte<caret>
            end.
            """.trimIndent()
        )

        assertTrue("expected Shorten to be offered, got $items", items.contains("Shorten"))
    }

    /** The popup must say where the name comes from: that is the question the feature answers. */
    fun testTheOfferedNameShowsItsUnit() {
        addLibraryUnit()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            begin
              Shorte<caret>
            end.
            """.trimIndent(),
        )
        val elements = myFixture.completeBasic()

        val shorten = elements.orEmpty().firstOrNull { it.lookupString == "Shorten" }
        assertNotNull("Shorten must be among the lookup elements", shorten)

        val presentation = com.intellij.codeInsight.lookup.LookupElementPresentation()
        shorten!!.renderElement(presentation)
        assertEquals("TextKit", presentation.typeText)
    }

    /** Accepting the name must make the program compile, which means writing the `uses` clause. */
    fun testAcceptingTheNameImportsItsUnit() {
        addLibraryUnit()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            begin
              Announc<caret>
            end.
            """.trimIndent(),
        )
        val elements = myFixture.completeBasic()
        val announce = elements.orEmpty().firstOrNull { it.lookupString == "Announce" }
        assertNotNull("Announce must be offered", announce)

        myFixture.lookup.currentItem = announce
        myFixture.finishLookup(Lookup.NORMAL_SELECT_CHAR)

        val text = myFixture.file.text
        assertTrue("the unit must have been imported, got:\n$text", text.contains("TextKit"))
        assertTrue("it must be imported through a uses clause, got:\n$text", text.contains("uses"))
    }

    /** A name already reachable must not be offered a second time as an import. */
    fun testANameFromAnImportedUnitIsNotOfferedAsAnImport() {
        addLibraryUnit()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              TextKit;
            begin
              Shorte<caret>
            end.
            """.trimIndent(),
        )
        val elements = myFixture.completeBasic().orEmpty()

        val presentations = elements
            .filter { it.lookupString == "Shorten" }
            .map { element ->
                com.intellij.codeInsight.lookup.LookupElementPresentation()
                    .also(element::renderElement)
            }
        assertTrue(
            "Shorten is already in scope; it must not also be offered as an import",
            presentations.none { it.typeText == "TextKit" },
        )
    }

    /**
     * Nothing on an empty prefix.
     *
     * The standard library contributes tens of thousands of names. Offered with no prefix they would
     * bury every local variable in the popup, which would make completion worse, not better.
     */
    fun testNothingIsOfferedBeforeTheUserHasTyped() {
        addLibraryUnit()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            var
              Total: Integer;
            begin
              <caret>
            end.
            """.trimIndent(),
        )
        val elements = myFixture.completeBasic().orEmpty()

        val fromLibrary = elements.filter { element ->
            com.intellij.codeInsight.lookup.LookupElementPresentation()
                .also(element::renderElement)
                .typeText == "TextKit"
        }
        assertTrue("nothing from an unimported unit belongs here, got $fromLibrary", fromLibrary.isEmpty())
    }

    /** Locals must outrank an import candidate: what the code already means wins. */
    fun testWhatIsInScopeOutranksWhatWouldHaveToBeImported() {
        addLibraryUnit()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            var
              ShortenLocal: Integer;
            begin
              Shorte<caret>
            end.
            """.trimIndent(),
        )
        val items = myFixture.completeBasic().orEmpty().map { it.lookupString }

        val local = items.indexOf("ShortenLocal")
        val imported = items.indexOf("Shorten")
        assertTrue("both must be offered, got $items", local >= 0 && imported >= 0)
        assertTrue("the local must come first, got $items", local < imported)
    }
}
