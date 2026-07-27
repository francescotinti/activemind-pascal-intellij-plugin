package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.util.ProcessingContext
import com.intellij.util.containers.MultiMap
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Rename safety (CLAUDE.md §14.3, §14.5).
 *
 * Three separate guarantees, tested separately because they fail separately: an invalid name is refused
 * before anything is edited, a collision is reported rather than silently created, and renaming a unit
 * takes its file with it.
 */
class PascalRenameHardeningTest : BasePlatformTestCase() {

    private fun elementAtCaret(): PsiElement =
        PsiTreeUtil.getParentOfType(
            myFixture.file.findElementAt(myFixture.caretOffset),
            PascalNamedElement::class.java,
        ) ?: error("no named element at the caret")

    // ---------------------------------------------------------------- validation

    fun testAReservedWordIsRefusedAsANewName() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              To<caret>tal: Integer;
            begin
            end.
            """.trimIndent()
        )
        val validator = PascalRenameInputValidator()
        val element = elementAtCaret()
        val context = ProcessingContext()

        assertFalse("'begin' is reserved", validator.isInputValid("begin", element, context))
        assertFalse("casing does not help — Pascal is case-insensitive",
            validator.isInputValid("Begin", element, context))
        assertTrue("an ordinary name is fine", validator.isInputValid("Counter", element, context))
        assertTrue("an escaped reserved word is a legal name",
            validator.isInputValid("&begin", element, context))
    }

    fun testAMalformedNameIsRefused() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              To<caret>tal: Integer;
            begin
            end.
            """.trimIndent()
        )
        val validator = PascalRenameInputValidator()
        val element = elementAtCaret()
        listOf("", "2Items", "has space", "a.b").forEach {
            assertFalse("'$it' must be refused", validator.isInputValid(it, element, ProcessingContext()))
        }
    }

    // ---------------------------------------------------------------- collisions

    fun testARenameOntoAVisibleNameIsReportedAsAConflict() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              Existing: Integer;
              Ta<caret>rget: Integer;
            begin
            end.
            """.trimIndent()
        )
        val conflicts = MultiMap.create<PsiElement, String>()
        PascalRenameProcessor().findExistingNameConflicts(elementAtCaret(), "Existing", conflicts)

        assertFalse("renaming onto a visible declaration must be reported", conflicts.isEmpty)
        assertTrue(
            "the message must name the collision: ${conflicts.values()}",
            conflicts.values().single().contains("Existing"),
        )
    }

    /** Case-insensitively, since that is what the compiler does. */
    fun testCollisionDetectionIsCaseInsensitive() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              Existing: Integer;
              Ta<caret>rget: Integer;
            begin
            end.
            """.trimIndent()
        )
        val conflicts = MultiMap.create<PsiElement, String>()
        PascalRenameProcessor().findExistingNameConflicts(elementAtCaret(), "EXISTING", conflicts)
        assertFalse("EXISTING and Existing are the same name in Pascal", conflicts.isEmpty)
    }

    /** Every name of a multi-name declaration counts, not just the first. */
    fun testCollisionWithTheSecondNameOfADeclarationList() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              Alpha, Beta: Integer;
              Ta<caret>rget: Integer;
            begin
            end.
            """.trimIndent()
        )
        val conflicts = MultiMap.create<PsiElement, String>()
        PascalRenameProcessor().findExistingNameConflicts(elementAtCaret(), "Beta", conflicts)
        assertFalse("Beta is declared, even though it is not the declaration's first name", conflicts.isEmpty)
    }

    fun testAFreeNameProducesNoConflict() {
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              Ta<caret>rget: Integer;
            begin
            end.
            """.trimIndent()
        )
        val conflicts = MultiMap.create<PsiElement, String>()
        PascalRenameProcessor().findExistingNameConflicts(elementAtCaret(), "Unused", conflicts)
        assertTrue("nothing to report: ${conflicts.values()}", conflicts.isEmpty)
    }

    // ---------------------------------------------------------------- unit rename

    fun testRenamingAUnitAlsoRenamesItsFile() {
        myFixture.configureByText(
            "mathutils.pas",
            """
            unit Math<caret>Utils;
            interface
            implementation
            end.
            """.trimIndent()
        )
        val header = elementAtCaret()
        val renames = mutableMapOf<PsiElement, String>()
        PascalUnitRenameProcessor().prepareRenaming(header, "Numerics", renames)

        assertEquals(
            "the file must be renamed with the declaration, or the unit stops compiling",
            "numerics.pas".lowercase(),
            renames.values.single().lowercase(),
        )
    }

    /** A namespaced unit stored under its last segment keeps that convention. */
    fun testANamespacedUnitStoredUnderItsLastSegmentKeepsThatShape() {
        myFixture.configureByText(
            "person.pas",
            """
            unit Models.Per<caret>son;
            interface
            implementation
            end.
            """.trimIndent()
        )
        val renames = mutableMapOf<PsiElement, String>()
        PascalUnitRenameProcessor().prepareRenaming(elementAtCaret(), "Models.Customer", renames)

        assertEquals(
            "the file follows the convention it already had",
            "customer.pas",
            renames.values.single().lowercase(),
        )
    }

    /** Renaming to the name the file already has must not queue a pointless file rename. */
    fun testNoFileRenameWhenTheNameAlreadyMatches() {
        myFixture.configureByText(
            "mathutils.pas",
            """
            unit Math<caret>Utils;
            interface
            implementation
            end.
            """.trimIndent()
        )
        val renames = mutableMapOf<PsiElement, String>()
        PascalUnitRenameProcessor().prepareRenaming(elementAtCaret(), "MATHUTILS", renames)
        assertTrue("the file already has this name: $renames", renames.isEmpty())
    }
}
