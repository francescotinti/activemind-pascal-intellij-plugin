package com.activemind.intellij.pascal.inspections

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * "Add unit to uses" (CLAUDE.md §17.3, §14.4).
 *
 * Only possible now that declarations are indexed: answering "which unit declares this?" used to mean
 * parsing every file, the scan §12.5 forbids.
 */
class PascalAddUnitToUsesTest : BasePlatformTestCase() {

    private fun addLibraryUnit() {
        myFixture.addFileToProject(
            "shapes.pas",
            """
            unit Shapes;
            interface
            type
              TCircle = class
              end;
            implementation
            type
              TPrivateShape = class
              end;
            end.
            """.trimIndent()
        )
    }

    private fun enable() = myFixture.enableInspections(PascalUnresolvedReferenceInspection())

    fun testTheFixIsOfferedAndAddsTheUnit() {
        addLibraryUnit()
        enable()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              SysUtils;
            var
              Item: TCirc<caret>le;
            begin
            end.
            """.trimIndent()
        )
        val fix = myFixture.getAvailableIntention("Add 'Shapes' to uses clause")
        assertNotNull("the declaring unit must be offered", fix)
        myFixture.launchAction(fix!!)

        val text = myFixture.file.text
        assertTrue("the unit is now imported: $text", Regex("uses\\s+SysUtils,\\s*Shapes;").containsMatchIn(text))
    }

    /** A file with no `uses` at all must get one, in a legal position. */
    fun testTheFixCreatesAUsesClauseWhenThereIsNone() {
        addLibraryUnit()
        enable()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            var
              Item: TCirc<caret>le;
            begin
            end.
            """.trimIndent()
        )
        val fix = myFixture.getAvailableIntention("Add 'Shapes' to uses clause")
        assertNotNull(fix)
        myFixture.launchAction(fix!!)

        val text = myFixture.file.text
        assertTrue("a uses clause was created: $text", text.contains("uses"))
        assertTrue("naming the right unit: $text", text.contains("Shapes"))
        assertTrue(
            "and it comes after the program header: $text",
            text.indexOf("uses") > text.indexOf("program Main;"),
        )
    }

    /**
     * A declaration private to an `implementation` section must never be offered.
     *
     * Importing the unit would not make it visible (§12.2), so the fix would not fix anything — the worst
     * kind of suggestion.
     */
    fun testImplementationOnlyDeclarationsAreNotOffered() {
        addLibraryUnit()
        enable()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            var
              Item: TPrivate<caret>Shape;
            begin
            end.
            """.trimIndent()
        )
        assertNull(
            "importing the unit would not expose an implementation-section type",
            myFixture.getAvailableIntention("Add 'Shapes' to uses clause"),
        )
    }

    /** A unit already imported must not be offered again. */
    fun testAnAlreadyImportedUnitIsNotOffered() {
        addLibraryUnit()
        enable()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            uses
              Shapes;
            var
              Item: TCircle;
              Other: TMiss<caret>ing;
            begin
            end.
            """.trimIndent()
        )
        assertNull(
            "Shapes is already imported and does not declare TMissing",
            myFixture.getAvailableIntention("Add 'Shapes' to uses clause"),
        )
    }

    fun testNoFixWhenNoUnitDeclaresTheName() {
        addLibraryUnit()
        enable()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            var
              Item: TNothing<caret>Declares;
            begin
            end.
            """.trimIndent()
        )
        assertNull(myFixture.getAvailableIntention("Add 'Shapes' to uses clause"))
    }

    /** After the fix, the name resolves — otherwise the fix did not fix anything. */
    fun testTheNameResolvesAfterTheFix() {
        addLibraryUnit()
        enable()
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            var
              Item: TCirc<caret>le;
            begin
            end.
            """.trimIndent()
        )
        myFixture.launchAction(myFixture.getAvailableIntention("Add 'Shapes' to uses clause")!!)

        val offset = myFixture.file.text.indexOf("TCircle") + 2
        assertNotNull(
            "the type must resolve once its unit is imported",
            myFixture.file.findReferenceAt(offset)?.resolve(),
        )
    }
}
