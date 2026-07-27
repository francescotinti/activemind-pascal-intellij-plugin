package com.activemind.intellij.pascal.resolve

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Declarations that reach a unit through `{$i}` (CLAUDE.md §20.5, later phase).
 *
 * This is not a corner case dressed up as one. `SysUtils` declares four routines of its own and reaches
 * `IntToStr`, `Format` and `FileExists` through two levels of include; `Classes` and `System` are built
 * the same way. A unit's public interface that ignored includes would present the standard library as
 * very nearly empty.
 *
 * Symbols are composed, never text: each file keeps its own PSI, which is what §20.5 requires — the same
 * fragment is included by several units, and pasting it into one would settle a question that has no
 * single answer.
 */
class PascalIncludeCompositionTest : BasePlatformTestCase() {

    /** A unit shaped like SysUtils: almost nothing of its own, everything through an include. */
    private fun addUnitBuiltFromIncludes() {
        myFixture.addFileToProject(
            "fragments/textfrag.inc",
            """
            function Frobnicate(Value: Integer): Integer;
            type
              TFrobnicator = class
              end;
            const
              FrobLimit = 10;
            """.trimIndent(),
        )
        myFixture.addFileToProject(
            "textkit.pas",
            """
            unit TextKit;
            interface
            {${'$'}i textfrag.inc}
            procedure Direct;
            implementation
            procedure Direct;
            begin
            end;
            end.
            """.trimIndent(),
        )
    }

    private fun completionsAfter(body: String): List<String> {
        addUnitBuiltFromIncludes()
        myFixture.configureByText("Main.pas", body)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    /**
     * The include sits in another directory and is named without a path, as the RTL's are: `sysutils.pp`
     * lives in `rtl/unix` and includes `sysutilh.inc` from `rtl/objpas/sysutils`.
     */
    fun testAnImportedUnitOffersWhatItsIncludeDeclares() {
        val items = completionsAfter(
            """
            program Main;
            uses
              TextKit;
            begin
              Frob<caret>
            end.
            """.trimIndent()
        )

        assertTrue("Frobnicate comes from the include and must be offered, got $items",
            items.contains("Frobnicate"))
    }

    fun testTypesAndConstantsFromAnIncludeAreOfferedToo() {
        val items = completionsAfter(
            """
            program Main;
            uses
              TextKit;
            begin
              Frob<caret>
            end.
            """.trimIndent()
        )

        assertTrue("the include's type must be offered, got $items", items.contains("TFrobnicator"))
        assertTrue("the include's constant must be offered, got $items", items.contains("FrobLimit"))
    }

    /**
     * A fragment has no unit header, so the unit that exports its declarations can only be found by
     * walking the include edges backwards. Without that, an RTL name could be offered but never
     * imported, because nothing could say which `uses` entry to write.
     */
    fun testAFragmentsDeclarationsAreAttributedToTheUnitThatIncludesThem() {
        addUnitBuiltFromIncludes()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            begin
              Frob<caret>
            end.
            """.trimIndent(),
        )
        val elements = myFixture.completeBasic().orEmpty()

        val frobnicate = elements.firstOrNull { it.lookupString == "Frobnicate" }
        assertNotNull("Frobnicate must be offered for import, got ${elements.map { it.lookupString }}",
            frobnicate)

        val presentation = com.intellij.codeInsight.lookup.LookupElementPresentation()
        frobnicate!!.renderElement(presentation)
        assertEquals("the fragment belongs to TextKit, not to itself", "TextKit", presentation.typeText)
    }

    /** What the unit writes itself must keep working; composition adds, it does not replace. */
    fun testTheUnitsOwnDeclarationsAreStillOffered() {
        addUnitBuiltFromIncludes()
        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              TextKit;
            begin
              Dire<caret>
            end.
            """.trimIndent(),
        )
        myFixture.completeBasic()

        // A single match is inserted outright and no popup opens, so the lookup is empty; both outcomes
        // mean the name was offered. The same allowance the rest of the completion suite makes.
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue(
            "Direct is declared in the unit itself; lookup=$items text=${myFixture.file.text}",
            items.contains("Direct") || myFixture.file.text.contains("Direct\n"),
        )
    }
}
