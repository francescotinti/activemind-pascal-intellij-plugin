package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.resolve.PascalBuiltins
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The unresolved-reference inspection (CLAUDE.md §17.1 point 1).
 *
 * The negative cases carry the weight. This is the inspection with the most ways to be wrong, and §34
 * records semantic false positives as a top risk: it underlining a correct program is a far worse outcome
 * than it missing a genuine typo.
 */
class PascalUnresolvedReferenceTest : BasePlatformTestCase() {

    private fun check(text: String) {
        myFixture.enableInspections(PascalUnresolvedReferenceInspection())
        myFixture.configureByText("Test.pas", text)
        myFixture.checkHighlighting()
    }

    fun testAnUnknownNameIsReported() = check(
        """
        program P;
        var
          Total: Integer;
        begin
          Total := <error descr="Cannot resolve 'Missing'">Missing</error>;
        end.
        """.trimIndent()
    )

    fun testADeclaredLocalIsNotReported() = check(
        """
        program P;
        var
          Total: Integer;
        begin
          Total := 1;
        end.
        """.trimIndent()
    )

    /** The reason this inspection waited for §12.7: without builtins, this program would be all red. */
    fun testBuiltinsAreNotReported() = check(
        """
        program P;
        var
          Value: Integer;
          Text: string;
        begin
          Value := Length(Text);
          Inc(Value);
          WriteLn(Value);
          SetLength(Text, 10);
          Value := Ord('a');
          if Assigned(nil) then
            Halt(0);
        end.
        """.trimIndent()
    )

    fun testResultInsideAFunctionIsNotReported() = check(
        """
        program P;
        function Add(A, B: Integer): Integer;
        begin
          Result := A + B;
        end;
        begin
        end.
        """.trimIndent()
    )

    fun testPrimitiveTypeNamesAreNotReported() = check(
        """
        program P;
        var
          A: Integer;
          B: string;
          C: Boolean;
          D: Double;
        begin
        end.
        """.trimIndent()
    )

    /** A broken file makes every scope unreliable, and the parser has already complained. */
    fun testNothingIsReportedInAFileWithParseErrors() {
        myFixture.enableInspections(PascalUnresolvedReferenceInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            var
              A: ;
            begin
              B := C;
            end.
            """.trimIndent()
        )
        myFixture.doHighlighting()
        val errors = myFixture.doHighlighting().filter { it.description?.startsWith("Cannot resolve") == true }
        assertTrue("a broken file must not be flooded with resolution errors: $errors", errors.isEmpty())
    }

    /**
     * Conditional compilation is not evaluated yet (§20.4), so a declaration may sit in a branch the
     * plugin cannot see. Reporting would blame the user for the plugin's gap.
     */
    fun testNothingIsReportedInAFileUsingCompilerDirectives() {
        myFixture.enableInspections(PascalUnresolvedReferenceInspection())
        myFixture.configureByText(
            "Test.pas",
            """
            program P;
            {${'$'}IFDEF SOMETHING}
            var
              Conditional: Integer;
            {${'$'}ENDIF}
            begin
              Conditional := 1;
            end.
            """.trimIndent()
        )
        val errors = myFixture.doHighlighting().filter { it.description?.startsWith("Cannot resolve") == true }
        assertTrue("directives mean the plugin cannot be sure: $errors", errors.isEmpty())
    }

    /** A member of a type is a different diagnostic, driven by the receiver's type. */
    fun testQualifiedNamesAreNotReported() = check(
        """
        program P;
        type
          TPerson = class
          public
            Name: string;
          end;
        var
          Someone: TPerson;
        begin
          Someone.Name := 'x';
        end.
        """.trimIndent()
    )

    fun testASymbolImportedFromAnotherUnitIsNotReported() {
        myFixture.addFileToProject(
            "helpers.pas",
            """
            unit Helpers;
            interface
            const
              Shared = 1;
            implementation
            end.
            """.trimIndent()
        )
        check(
            """
            program P;
            uses
              Helpers;
            var
              Value: Integer;
            begin
              Value := Shared;
            end.
            """.trimIndent()
        )
    }

    // ---------------------------------------------------------------- the table itself

    fun testBuiltinTableIsCaseInsensitive() {
        assertTrue(PascalBuiltins.isBuiltin("WriteLn"))
        assertTrue(PascalBuiltins.isBuiltin("writeln"))
        assertTrue(PascalBuiltins.isBuiltin("WRITELN"))
    }

    /**
     * Verified with fpc 3.2.3: these compile with no `uses` clause, and these do not.
     *
     * `IntToStr` and `StrToInt` feel like intrinsics but live in `SysUtils` — listing them would make the
     * plugin accept code the compiler rejects, which is the opposite failure and just as bad.
     */
    fun testTheTableMatchesWhatTheCompilerProvides() {
        listOf("WriteLn", "Length", "SetLength", "Inc", "Assigned", "High", "SizeOf", "Halt",
               "Integer", "string", "Boolean", "True", "Result", "Self")
            .forEach { assertTrue("$it is provided by the compiler", PascalBuiltins.isBuiltin(it)) }

        listOf("IntToStr", "StrToInt", "Format", "TStringList")
            .forEach { assertFalse("$it comes from a unit, not the compiler", PascalBuiltins.isBuiltin(it)) }
    }
}
