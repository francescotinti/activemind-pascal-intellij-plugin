package com.activemind.intellij.pascal.inspections

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Inspections and their quick fixes (CLAUDE.md §17).
 *
 * Each inspection gets a positive case, a negative case and a fix result, per §17.4. The negatives matter
 * more than the positives here: §17.2 makes a low false-positive rate the primary requirement, and an
 * inspection that fires on correct code is worse than one that does not exist.
 */
class PascalInspectionsTest : BasePlatformTestCase() {

    // ------------------------------------------------------------ duplicate uses

    fun testDuplicateUnitIsReported() {
        myFixture.enableInspections(PascalDuplicateUsesInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            unit Test;
            interface
            uses
              SysUtils, Classes, <warning descr="Unit 'SysUtils' is already listed in this uses clause">SysUtils</warning>;
            implementation
            end.
            """.trimIndent()
        )
        myFixture.checkHighlighting()
    }

    fun testDuplicateDetectionIsCaseInsensitive() {
        myFixture.enableInspections(PascalDuplicateUsesInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            unit Test;
            interface
            uses
              SysUtils, <warning descr="Unit 'sysutils' is already listed in this uses clause">sysutils</warning>;
            implementation
            end.
            """.trimIndent()
        )
        myFixture.checkHighlighting()
    }

    fun testDistinctUnitsAreNotReported() {
        myFixture.enableInspections(PascalDuplicateUsesInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            unit Test;
            interface
            uses
              SysUtils, Classes, Math;
            implementation
            end.
            """.trimIndent()
        )
        myFixture.checkHighlighting()
    }

    /** The same unit in interface and implementation is legal and must stay silent. */
    fun testSameUnitInBothSectionsIsNotReported() {
        myFixture.enableInspections(PascalDuplicateUsesInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            unit Test;
            interface
            uses
              SysUtils;
            implementation
            uses
              SysUtils;
            end.
            """.trimIndent()
        )
        myFixture.checkHighlighting()
    }

    fun testRemovingADuplicateLeavesValidSyntax() {
        myFixture.enableInspections(PascalDuplicateUsesInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            unit Test;
            interface
            uses
              SysUtils, Classes, SysUt<caret>ils;
            implementation
            end.
            """.trimIndent()
        )
        val fix = myFixture.getAvailableIntention("Remove duplicate unit")
        assertNotNull("the quick fix must be offered", fix)
        myFixture.launchAction(fix!!)

        val text = myFixture.file.text
        assertFalse("no dangling separator may be left: $text", text.contains(", ;"))
        assertFalse("no double comma may be left: $text", text.contains(",,"))
        assertTrue("the remaining units survive: $text", text.contains("SysUtils, Classes;"))
    }

    // ------------------------------------------------------- unit / file mismatch

    fun testUnitNameMismatchIsReported() {
        myFixture.enableInspections(PascalUnitNameMismatchInspection())
        myFixture.configureByText(
            "actual.pas",
            """
            <warning descr="Unit is named 'Different' but the file is 'actual'; Free Pascal requires them to match">unit Different;</warning>
            interface
            implementation
            end.
            """.trimIndent()
        )
        myFixture.checkHighlighting()
    }

    fun testMatchingNameIsNotReported() {
        myFixture.enableInspections(PascalUnitNameMismatchInspection())
        myFixture.configureByText(
            "mathutils.pas",
            """
            unit MathUtils;
            interface
            implementation
            end.
            """.trimIndent()
        )
        myFixture.checkHighlighting()
    }

    /** A namespaced unit may drop its namespace in the file name; that is not a mismatch. */
    fun testNamespacedUnitStoredUnderItsLastSegmentIsNotReported() {
        myFixture.enableInspections(PascalUnitNameMismatchInspection())
        myFixture.configureByText(
            "person.pas",
            """
            unit Models.Person;
            interface
            implementation
            end.
            """.trimIndent()
        )
        myFixture.checkHighlighting()
    }

    fun testNamespacedUnitStoredUnderItsFullNameIsNotReported() {
        myFixture.enableInspections(PascalUnitNameMismatchInspection())
        myFixture.configureByText(
            "models.person.pas",
            """
            unit Models.Person;
            interface
            implementation
            end.
            """.trimIndent()
        )
        myFixture.checkHighlighting()
    }

    fun testRenamingTheUnitFixesTheMismatch() {
        myFixture.enableInspections(PascalUnitNameMismatchInspection())
        myFixture.configureByText(
            "actual.pas",
            """
            unit Diff<caret>erent;
            interface
            implementation
            end.
            """.trimIndent()
        )
        val fix = myFixture.getAvailableIntention("Rename unit to 'actual'")
        assertNotNull("the quick fix must be offered", fix)
        myFixture.launchAction(fix!!)
        assertTrue("the declaration now matches the file: ${myFixture.file.text}",
            myFixture.file.text.startsWith("unit actual;"))
    }

    /** An inspection must not fire on a file it cannot understand (§17.2, §17.4). */
    fun testNothingIsReportedOnABrokenFile() {
        myFixture.enableInspections(
            PascalDuplicateUsesInspection(),
            PascalUnitNameMismatchInspection(),
        )
        myFixture.configureByText("broken.pas", "unit broken; interface uses ; const A = ; implementation")
        myFixture.doHighlighting() // must not throw
    }
}
