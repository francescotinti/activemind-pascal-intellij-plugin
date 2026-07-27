package com.activemind.intellij.pascal.inspections

import com.intellij.codeInsight.intention.IntentionAction
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Every quick fix must render a preview (CLAUDE.md §17.2, §17.4).
 *
 * The preview is what lets someone accept a fix without first trusting it, so a fix that shows nothing is
 * only half-delivered. The platform builds one by running the fix against a *copy* of the file, which is
 * why this cannot be reasoned about and has to be checked: a fix that edits the `Document` rather than the
 * PSI may quietly produce an empty preview while working perfectly when actually invoked.
 */
class PascalQuickFixPreviewTest : BasePlatformTestCase() {

    private fun previewOf(fixName: String): String {
        val fixes = myFixture.getAllQuickFixes()
        val action: IntentionAction = fixes.firstOrNull { it.text.startsWith(fixName) || it.familyName == fixName }
            ?: error("no fix '$fixName'; offered: " + fixes.map { it.text })
        // null and empty both mean "nothing is shown", which is the failure this test is about.
        return myFixture.getIntentionPreviewText(action).orEmpty()
    }

    fun testRemoveDuplicateUsesEntryPreview() {
        myFixture.enableInspections(PascalDuplicateUsesInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            uses SysUtils, Classes, SysUtils;
            begin
            end.
            """.trimIndent()
        )
        val preview = previewOf("Remove duplicate unit")

        assertFalse("the preview must not be empty", preview.isBlank())
        assertEquals(
            "the preview must show one SysUtils removed",
            1,
            Regex("SysUtils", RegexOption.IGNORE_CASE).findAll(preview).count(),
        )
    }

    fun testRenameUnitToMatchFilePreview() {
        myFixture.enableInspections(PascalUnitNameMismatchInspection())
        myFixture.configureByText(
            "mathutils.pas",
            """
            unit Wrong;
            interface
            implementation
            end.
            """.trimIndent()
        )
        val preview = previewOf("Rename unit to")

        assertFalse("the preview must not be empty", preview.isBlank())
        assertTrue("the preview must show the corrected name: $preview", preview.contains("mathutils", true))
    }

    fun testImplementRoutinePreview() {
        myFixture.enableInspections(PascalMissingImplementationInspection())
        myFixture.configureByText(
            "MathUtils.pas",
            """
            unit MathUtils;
            interface
            function Add(A, B: Integer): Integer;
            implementation
            end.
            """.trimIndent()
        )
        val preview = previewOf("Generate implementation")

        assertFalse(
            "a Document-based fix can silently produce no preview — that is what this checks",
            preview.isBlank(),
        )
        assertTrue("the preview must show the generated body: $preview", preview.contains("begin"))
        assertEquals(
            "the generated heading is shown, so Add appears twice",
            2,
            Regex("\\bAdd\\b").findAll(preview).count(),
        )
    }

    fun testAddUnitToUsesPreview() {
        myFixture.addFileToProject(
            "helper.pas",
            """
            unit Helper;
            interface
            procedure Ping;
            implementation
            procedure Ping;
            begin
            end;
            end.
            """.trimIndent()
        )
        myFixture.enableInspections(PascalUnresolvedReferenceInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            begin
              Ping;
            end.
            """.trimIndent()
        )
        val preview = previewOf("Add ")

        assertFalse("the preview must not be empty", preview.isBlank())
        assertTrue("the preview must show the new uses clause: $preview", preview.contains("Helper", true))
    }
}
