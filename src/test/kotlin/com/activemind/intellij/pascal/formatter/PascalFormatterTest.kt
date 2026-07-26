package com.activemind.intellij.pascal.formatter

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalFormatterTest : BasePlatformTestCase() {

    private fun format(source: String): String {
        val file = myFixture.configureByText("T.pas", source)
        // Reformatting mutates the PSI, so it must run inside a command (the platform asserts
        // this): WriteAction alone is not enough.
        WriteCommandAction.runWriteCommandAction(project) {
            CodeStyleManager.getInstance(project).reformat(file)
        }
        return file.text
    }

    /** format(format(x)) == format(x) — the core guarantee (CLAUDE.md §10.8). */
    private fun assertIdempotent(source: String) {
        val once = format(source)
        val twice = format(once)
        assertEquals("formatter must be idempotent", once, twice)
    }

    fun testIdempotentOnProgram() = assertIdempotent(
        """
        program P;
        var I: Integer;
        begin
          I := 1 + 2;
          WriteLn(I);
        end.
        """.trimIndent()
    )

    fun testIdempotentOnUnitWithClass() = assertIdempotent(
        """
        unit U;
        interface
        type
          TPerson = class
            Name: string;
          end;
        implementation
        end.
        """.trimIndent()
    )

    fun testIdempotentOnControlFlow() = assertIdempotent(
        """
        program P;
        var I: Integer;
        begin
          if I > 0 then
            WriteLn('pos')
          else
            WriteLn('neg');
          try
            WriteLn('x');
          finally
            WriteLn('y');
          end;
        end.
        """.trimIndent()
    )

    fun testIdempotentWithCommentsAndDirectives() = assertIdempotent(
        """
        {${'$'}mode objfpc}
        program P;
        // a line comment
        begin
          {${'$'}IFDEF DEBUG}
          WriteLn('debug');
          {${'$'}ENDIF}
        end.
        """.trimIndent()
    )

    fun testIdempotentOnClassWithHeritage() = assertIdempotent(
        """
        unit U;
        interface
        type
          IBaz = interface
          end;
          TBar = class
          end;
          TFoo = class(TBar, IBaz)
          public
            Name: string;
          end;
        implementation
        end.
        """.trimIndent()
    )

    /** Gate 6 for helpers: the construct must survive formatting unchanged. */
    fun testIdempotentOnHelpers() = assertIdempotent(
        """
        unit U;
        interface
        type
          TBar = class
          end;
          TBarHelper = class helper for TBar
            function Doubled: Integer;
          end;
          TDerivedHelper = class helper(TBarHelper) for TBar
          end;
          TStringHelper = type helper for AnsiString
            function Shout: AnsiString;
          end;
        implementation
        end.
        """.trimIndent()
    )

    fun testFormatterPreservesStringContents() {
        val source = "program P;\nbegin\n  WriteLn('a  ,  b := c');\nend."
        val formatted = format(source)
        assertTrue("string literal must be untouched", formatted.contains("'a  ,  b := c'"))
    }

    fun testFormatterKeepsDirectivesInPlace() {
        val source = "{\$mode objfpc}\nprogram P;\nbegin\nend."
        val formatted = format(source)
        assertTrue("directive must stay first", formatted.trimStart().startsWith("{\$mode objfpc}"))
    }

    fun testFormatterAddsSpaceAfterComma() {
        val formatted = format("program P;\nvar A,B: Integer;\nbegin\nend.")
        assertTrue("expected a space after the comma, got: $formatted", formatted.contains("A, B"))
    }
}
