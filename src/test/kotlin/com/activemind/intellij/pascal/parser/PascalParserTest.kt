package com.activemind.intellij.pascal.parser

import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalParserTest : BasePlatformTestCase() {

    private fun parse(text: String): PsiFile = myFixture.configureByText("Test.pas", text)

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }

    private fun assertParsesCleanly(text: String) {
        val file = parse(text)
        assertEquals("unexpected parse errors", emptyList<String>(), errorsOf(file))
    }

    fun testMinimalProgram() = assertParsesCleanly(
        """
        program Hello;
        begin
          WriteLn('Hello');
        end.
        """.trimIndent()
    )

    fun testMinimalUnit() = assertParsesCleanly(
        """
        unit MathUtils;

        interface

        function Add(A, B: Integer): Integer;

        implementation

        function Add(A, B: Integer): Integer;
        begin
          Result := A + B;
        end;

        end.
        """.trimIndent()
    )

    fun testUsesClause() = assertParsesCleanly(
        """
        unit U;
        interface
        uses
          SysUtils, Classes, Models.Person in 'models/person.pas';
        implementation
        end.
        """.trimIndent()
    )

    fun testDeclarationSections() = assertParsesCleanly(
        """
        unit U;
        interface
        const
          Max = 100;
          Greeting = 'hi';
        type
          TId = Integer;
          TNames = array of string;
        var
          Counter: Integer;
          A, B: string;
        implementation
        end.
        """.trimIndent()
    )

    fun testControlFlow() = assertParsesCleanly(
        """
        program P;
        var I: Integer;
        begin
          if I > 0 then WriteLn('pos') else WriteLn('neg');
          for I := 1 to 10 do WriteLn(I);
          while I < 5 do I := I + 1;
          repeat I := I - 1 until I = 0;
          case I of
            1: WriteLn('one');
            2, 3: WriteLn('few');
          else
            WriteLn('many');
          end;
          try
            WriteLn('body');
          finally
            WriteLn('cleanup');
          end;
        end.
        """.trimIndent()
    )

    fun testClassWithFieldsMethodsAndVisibility() = assertParsesCleanly(
        """
        unit U;
        interface
        type
          TPerson = class
          private
            FName: string;
          public
            Age: Integer;
            function Describe: string;
            property Name: string read FName;
          end;
        implementation
        end.
        """.trimIndent()
    )

    fun testRecordWithFields() = assertParsesCleanly(
        """
        unit U;
        interface
        type
          TPoint = record
            X: Integer;
            Y: Integer;
          end;
        implementation
        end.
        """.trimIndent()
    )

    fun testClassWithBaseAndInterfaces() = assertParsesCleanly(
        """
        unit U;
        interface
        type
          IBaz = interface
            procedure Go;
          end;
          TBar = class
          end;
          TFoo = class(TBar, IBaz)
            procedure Go;
          end;
        implementation
        end.
        """.trimIndent()
    )

    fun testInterfaceWithParentInterface() = assertParsesCleanly(
        """
        unit U;
        interface
        type
          IBase = interface
          end;
          IChild = interface(IBase)
          end;
        implementation
        end.
        """.trimIndent()
    )

    fun testTruncatedHeritageRecovers() = assertRecovers("type TFoo = class(TBar,")

    fun testMixedCaseKeywords() = assertParsesCleanly(
        """
        PROGRAM P;
        Begin
          WriteLn('x');
        END.
        """.trimIndent()
    )

    fun testDirectivesBetweenTokens() = assertParsesCleanly(
        """
        {${'$'}mode objfpc}
        program P;
        {${'$'}H+}
        begin
          {${'$'}IFDEF DEBUG}
          WriteLn('debug');
          {${'$'}ENDIF}
        end.
        """.trimIndent()
    )

    fun testEmptyFileDoesNotCrash() {
        val file = parse("")
        assertNotNull(file)
    }

    // --- error recovery: incomplete input must still yield useful PSI -----------------

    private fun assertRecovers(text: String, maxErrors: Int = 3) {
        val file = parse(text)
        val errors = errorsOf(file)
        assertTrue("expected at most $maxErrors errors but got ${errors.size}: $errors", errors.size <= maxErrors)
        assertTrue("file must still produce PSI", file.children.isNotEmpty())
    }

    fun testTruncatedRoutineHeading() = assertRecovers("function Add(A, B: Integer):")

    // `inherited` in its three forms, and truncated after the keyword (1.22.0: the nodes gained a mixin).
    fun testInheritedForms() = assertParsesCleanly(
        """
        unit U;
        interface
        type
          TA = class procedure Go(X: Integer); virtual; function Calc: Integer; virtual; end;
          TB = class(TA) procedure Go(X: Integer); override; function Calc: Integer; override; end;
        implementation
        procedure TA.Go(X: Integer); begin end;
        function TA.Calc: Integer; begin Result := 1; end;
        procedure TB.Go(X: Integer);
        begin
          inherited;
          inherited Go(X);
        end;
        function TB.Calc: Integer;
        begin
          Result := inherited Calc + 1;
        end;
        end.
        """.trimIndent()
    )

    fun testTruncatedInheritedRecovers() = assertRecovers("procedure TB.Go; begin inherited G")

    fun testUnclosedClass() = assertRecovers(
        """
        type
          TPerson = class
            Name: string;
        """.trimIndent()
    )

    fun testDanglingAssignment() = assertRecovers(
        """
        begin
          Result :=
        end;
        """.trimIndent()
    )

    fun testUsesWithoutTerminator() = assertRecovers(
        """
        uses
          SysUtils,
          Classes
        """.trimIndent()
    )

    /** A broken declaration must not swallow what follows it (CLAUDE.md §9.8). */
    fun testBrokenDeclarationDoesNotSwallowRest() {
        val file = parse(
            """
            unit U;
            interface
            const
              Broken = ;
            var
              Survivor: Integer;
            implementation
            end.
            """.trimIndent()
        )
        assertTrue(
            "declaration after the broken one must still be parsed",
            file.text.contains("Survivor") && file.children.isNotEmpty()
        )
    }
}
