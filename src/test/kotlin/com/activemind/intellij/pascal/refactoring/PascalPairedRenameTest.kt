package com.activemind.intellij.pascal.refactoring

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Renaming a routine renames **both halves** of it (CLAUDE.md §14.3, §20.6).
 *
 * A unit declares a routine in its `interface` and defines it in its `implementation`. The two are
 * separate declarations, not references to one another, so a rename that reaches only the one under the
 * caret leaves a unit that no longer compiles — the worst possible outcome for a refactoring, because it
 * looks like it worked.
 *
 * Pairing is by name **and arity**: §20.6 forbids pairing by name alone, since overloads share a name.
 */
class PascalPairedRenameTest : BasePlatformTestCase() {

    private fun renameAndGetText(source: String, newName: String): String {
        myFixture.configureByText("MathUtils.pas", source)
        myFixture.renameElementAtCaret(newName)
        return myFixture.file.text
    }

    fun testRenamingAnInterfaceRoutineRenamesItsImplementation() {
        val result = renameAndGetText(
            """
            unit MathUtils;
            interface
            function Ad<caret>d(A, B: Integer): Integer;
            implementation
            function Add(A, B: Integer): Integer;
            begin
              Result := A + B;
            end;
            end.
            """.trimIndent(),
            "Sum",
        )

        assertFalse("no half may keep the old name:\n$result", result.contains("Add"))
        assertEquals("both halves must be renamed:\n$result", 2, Regex("\\bSum\\b").findAll(result).count())
    }

    fun testRenamingFromTheImplementationRenamesTheDeclaration() {
        val result = renameAndGetText(
            """
            unit MathUtils;
            interface
            function Add(A, B: Integer): Integer;
            implementation
            function Ad<caret>d(A, B: Integer): Integer;
            begin
              Result := A + B;
            end;
            end.
            """.trimIndent(),
            "Sum",
        )

        assertFalse("renaming works in both directions:\n$result", result.contains("Add"))
    }

    fun testAnOverloadWithADifferentArityIsNotDraggedAlong() {
        val result = renameAndGetText(
            """
            unit MathUtils;
            interface
            function Ad<caret>d(A, B: Integer): Integer;
            function Add(A, B, C: Integer): Integer;
            implementation
            function Add(A, B: Integer): Integer;
            begin
            end;
            function Add(A, B, C: Integer): Integer;
            begin
            end;
            end.
            """.trimIndent(),
            "Sum",
        )

        assertEquals("only the two-parameter pair moves:\n$result", 2, Regex("\\bSum\\b").findAll(result).count())
        assertEquals("the three-parameter overload keeps its name:\n$result", 2, Regex("\\bAdd\\b").findAll(result).count())
    }

    fun testRenamingAMethodRenamesItsImplementation() {
        val result = renameAndGetText(
            """
            unit MathUtils;
            interface
            type
              TPerson = class
                procedure Desc<caret>ribe;
              end;
            implementation
            procedure TPerson.Describe;
            begin
            end;
            end.
            """.trimIndent(),
            "Present",
        )

        assertFalse("the method body must follow the declaration:\n$result", result.contains("Describe"))
        assertTrue("the qualifier stays:\n$result", result.contains("TPerson.Present"))
    }

    fun testRenamingAConstructorRenamesItsImplementation() {
        val result = renameAndGetText(
            """
            unit MathUtils;
            interface
            type
              TPerson = class
                constructor Cre<caret>ate;
                destructor Destroy; override;
              end;
            implementation
            constructor TPerson.Create;
            begin
            end;
            destructor TPerson.Destroy;
            begin
            end;
            end.
            """.trimIndent(),
            "Build",
        )

        assertFalse("a constructor has two halves like any routine:\n$result", result.contains("Create"))
        assertTrue("and the destructor is untouched:\n$result", result.contains("TPerson.Destroy"))
    }

    fun testRenamingAClassRenamesTheQualifiersOfItsMethods() {
        val result = renameAndGetText(
            """
            unit MathUtils;
            interface
            type
              TPer<caret>son = class
                procedure Describe;
              end;
            implementation
            procedure TPerson.Describe;
            begin
            end;
            end.
            """.trimIndent(),
            "TIndividual",
        )

        assertFalse("every mention of the class moves:\n$result", result.contains("TPerson"))
        assertTrue("including the method qualifier:\n$result", result.contains("TIndividual.Describe"))
    }
}
