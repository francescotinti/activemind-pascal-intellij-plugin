package com.activemind.intellij.pascal.index

import com.intellij.testFramework.DumbModeTestUtils
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Behaviour while the IDE is indexing (CLAUDE.md §11.6).
 *
 * `PascalCompletionContributor` declares itself `DumbAware`, which is a promise: it must keep working
 * during indexing. The promise was not kept — the contributor reaches `uses` resolution, which
 * queries a file-based index, and index queries throw `IndexNotReadyException` in dumb mode. The
 * failure needed a project with a `uses` clause to show up, which is why ordinary tests never saw it.
 *
 * The contract asserted here is *degrade, never throw*: local declarations must still be offered,
 * imported ones may be missing.
 */
class PascalDumbModeTest : BasePlatformTestCase() {

    private fun addUsedUnit() {
        myFixture.addFileToProject(
            "helpers.pas",
            """
            unit Helpers;
            interface
            const
              ImportedConstant = 1;
            implementation
            end.
            """.trimIndent()
        )
    }

    fun testCompletionDoesNotThrowWhileIndexing() {
        addUsedUnit()
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            uses
              Helpers;
            var
              LocalVariable: Integer;
            begin
              <caret>
            end.
            """.trimIndent()
        )

        val items = DumbModeTestUtils.computeInDumbModeSynchronously(project) {
            myFixture.completeBasic()
            myFixture.lookupElementStrings.orEmpty()
        }

        assertTrue(
            "local declarations must still be offered during indexing, got $items",
            items.contains("LocalVariable"),
        )
    }

    fun testUnitReferenceDoesNotThrowWhileIndexing() {
        addUsedUnit()
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            uses
              Help<caret>ers;
            begin
            end.
            """.trimIndent()
        )
        val caret = myFixture.caretOffset

        // Resolving a unit name needs the file-type index. In dumb mode it must return null rather
        // than propagate IndexNotReadyException into the editor.
        DumbModeTestUtils.runInDumbModeSynchronously(project) {
            myFixture.file.findReferenceAt(caret)?.resolve()
        }
    }

    fun testMemberCompletionDoesNotThrowWhileIndexing() {
        addUsedUnit()
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            uses
              Helpers;
            type
              TPerson = class
              public
                Name: AnsiString;
              end;
            var
              Person: TPerson;
            begin
              Person.<caret>
            end.
            """.trimIndent()
        )

        val items = DumbModeTestUtils.computeInDumbModeSynchronously(project) {
            myFixture.completeBasic()
            myFixture.lookupElementStrings.orEmpty()
        }

        assertTrue(
            "members come from the local PSI and must survive indexing, got $items",
            items.contains("Name"),
        )
    }
}
