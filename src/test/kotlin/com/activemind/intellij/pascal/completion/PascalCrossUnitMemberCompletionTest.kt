package com.activemind.intellij.pascal.completion

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Members of a type declared in another unit (CLAUDE.md §13.1 level 4).
 *
 * Completion after `Value.` worked inside the unit that declares the type and nowhere else, which is the
 * half that matters least: a type is declared once and used everywhere, so the interesting case is
 * always the one across the unit boundary.
 */
class PascalCrossUnitMemberCompletionTest : BasePlatformTestCase() {

    private fun addDeclaringUnit() {
        myFixture.addFileToProject(
            "unit003.pas",
            """
            unit unit003;
            interface
              type PackedRecord = packed record
                  Id: Integer;
                  RecordName: String;
                  OptionValue: Variant;
                end;
              type TThing = class
                  Caption: AnsiString;
                  procedure Run;
                end;
            implementation
            procedure TThing.Run;
            begin
            end;
            end.
            """.trimIndent(),
        )
    }

    private fun membersOffered(text: String): List<String> {
        addDeclaringUnit()
        myFixture.configureByText("pascal001.lpr", text)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings.orEmpty()
    }

    /** The reported case: a record variable in a program that imports the declaring unit. */
    fun testARecordDeclaredInAnImportedUnitOffersItsFields() {
        val items = membersOffered(
            """
            program pascal001;
            uses
              unit003;
            var
              rec: PackedRecord;
            begin
              rec.<caret>
            end.
            """.trimIndent()
        )

        assertTrue("Id must be offered, got $items", items.contains("Id"))
        assertTrue("RecordName must be offered, got $items", items.contains("RecordName"))
        assertTrue("OptionValue must be offered, got $items", items.contains("OptionValue"))
    }

    fun testAClassDeclaredInAnImportedUnitOffersItsMembers() {
        val items = membersOffered(
            """
            program pascal001;
            uses
              unit003;
            var
              T: TThing;
            begin
              T.<caret>
            end.
            """.trimIndent()
        )

        assertTrue("the field must be offered, got $items", items.contains("Caption"))
        assertTrue("the method must be offered, got $items", items.contains("Run"))
    }

    /** The same from another unit, not only from a program: the import path is the same one. */
    fun testTheSameHoldsFromAnotherUnit() {
        addDeclaringUnit()
        myFixture.configureByText(
            "consumer.pas",
            """
            unit consumer;
            interface
            uses
              unit003;
            implementation
            procedure Use;
            var
              rec: PackedRecord;
            begin
              rec.<caret>
            end;
            end.
            """.trimIndent(),
        )
        myFixture.completeBasic()

        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("Id must be offered, got $items", items.contains("Id"))
    }

    /** What already worked must keep working: the declaring unit's own view of the type. */
    fun testMembersAreStillOfferedInsideTheDeclaringUnit() {
        myFixture.configureByText(
            "unit003.pas",
            """
            unit unit003;
            interface
              type PackedRecord = packed record
                  Id: Integer;
                  RecordName: String;
                end;
            implementation
            procedure Test001;
              var r: PackedRecord;
              begin
                r.<caret>
              end;
            end.
            """.trimIndent(),
        )
        myFixture.completeBasic()

        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue("Id must be offered, got $items", items.contains("Id"))
    }

}
