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

    /** Gate 6 for generics: the construct must survive formatting unchanged. */
    fun testIdempotentOnGenerics() = assertIdempotent(
        """
        unit U;
        interface
        type
          generic TList<T> = class
            Item: T;
            function Get: T;
          end;
          generic TPair<TKey, TValue> = record
            Key: TKey;
            Value: TValue;
          end;
          TDerived = class(specialize TList<Integer>)
          end;
        var
          L: specialize TList<Integer>;
          N: specialize TList<specialize TList<Integer>>;
        implementation
        end.
        """.trimIndent()
    )

    /**
     * `<` and `>` are spaced as operators, but inside a type-parameter or type-argument list they are
     * brackets. Without this distinction the formatter rewrites `TList<Integer>` as
     * `TList < Integer >`, which no longer compiles — the exact trap flagged before generics landed.
     */
    fun testGenericBracketsAreNotSpacedLikeOperators() {
        val formatted = format(
            """
            program P;
            type
              generic TList<T> = class
                Item: T;
              end;
              generic TPair<TKey, TValue> = record
                Key: TKey;
              end;
            var
              L: specialize TList<Integer>;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("type parameter list must keep its brackets tight:\n$formatted",
            formatted.contains("TList<T>"))
        assertTrue("two type parameters keep one space after the comma:\n$formatted",
            formatted.contains("TPair<TKey, TValue>"))
        assertTrue("type argument list must keep its brackets tight:\n$formatted",
            formatted.contains("TList<Integer>"))
    }

    /** Comparisons must keep their spacing: the fix above must not disable operator spacing. */
    fun testComparisonOperatorsAreStillSpaced() {
        val formatted = format("program P;\nvar\n  A, B: Integer;\nbegin\n  if A<B then\n    A := A+1;\nend.")
        assertTrue("`<` as an operator keeps its spaces:\n$formatted", formatted.contains("A < B"))
    }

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

    /**
     * Reformatting a real program (CLAUDE.md §10.7).
     *
     * These shapes come from a user's file that Reformat Code left untouched: a `uses` list flush
     * against the left margin and the body of a `try` at the same level as the `try` itself. The
     * formatter indented compound blocks and declaration sections and nothing else, so a statement that
     * lived inside anything other than `begin`/`end` kept whatever indentation it arrived with.
     */
    fun testUsesItemsAreIndented() {
        val formatted = format(
            """
            program P;
            uses
            SysUtils,
            Classes;
            begin
            end.
            """.trimIndent()
        )

        assertTrue("uses items must sit under the keyword:\n$formatted",
            formatted.contains("uses\n  SysUtils,\n  Classes;"))
    }

    fun testTheBodyOfATryIsIndented() {
        val formatted = format(
            """
            program P;
            begin
              try
              WriteLn('a');
              finally
              WriteLn('b');
              end;
            end.
            """.trimIndent()
        )

        assertTrue("the guarded statements must be indented under try:\n$formatted",
            formatted.contains("  try\n    WriteLn('a');"))
        assertTrue("finally must sit at the level of try:\n$formatted",
            formatted.contains("\n  finally\n    WriteLn('b');"))
        assertTrue("end must close at the level of try:\n$formatted",
            formatted.contains("\n  end;"))
    }

    fun testTheBodyOfAnExceptIsIndented() {
        val formatted = format(
            """
            program P;
            begin
              try
              WriteLn('a');
              except
              WriteLn('b');
              end;
            end.
            """.trimIndent()
        )

        assertTrue("except handlers must be indented:\n$formatted",
            formatted.contains("\n  except\n    WriteLn('b');"))
    }

    fun testTheBodyOfARepeatIsIndented() {
        val formatted = format(
            """
            program P;
            begin
              repeat
              WriteLn('a');
              until True;
            end.
            """.trimIndent()
        )

        assertTrue("the loop body must be indented:\n$formatted",
            formatted.contains("  repeat\n    WriteLn('a');\n  until"))
    }

    fun testCaseBranchesAreIndented() {
        val formatted = format(
            """
            program P;
            var I: Integer;
            begin
              case I of
              1: WriteLn('a');
              2: WriteLn('b');
              end;
            end.
            """.trimIndent()
        )

        assertTrue("branches must be indented under case:\n$formatted",
            formatted.contains("  case I of\n    1: WriteLn('a');"))
    }

    /** A statement governed by `if`, `while` or `for` without a `begin` still belongs to it. */
    fun testAGovernedStatementIsIndented() {
        val formatted = format(
            """
            program P;
            var I: Integer;
            begin
              if I > 0 then
              WriteLn('a')
              else
              WriteLn('b');
              while I > 0 do
              Dec(I);
            end.
            """.trimIndent()
        )

        assertTrue("the then branch must be indented:\n$formatted",
            formatted.contains("  if I > 0 then\n    WriteLn('a')"))
        assertTrue("else must sit at the level of if:\n$formatted",
            formatted.contains("\n  else\n    WriteLn('b');"))
        assertTrue("the loop body must be indented:\n$formatted",
            formatted.contains("  while I > 0 do\n    Dec(I);"))
    }

    /** Nothing above is worth having if a second pass moves the code again. */
    fun testIdempotentOnTheseShapes() = assertIdempotent(
        """
        program P;
        uses
        SysUtils;
        var I: Integer;
        begin
          try
          for I := 0 to 10 do
          begin
          WriteLn(I);
          end;
          finally
          WriteLn('done');
          end;
        end.
        """.trimIndent()
    )

    /**
     * A class body, laid out the way every Pascal editor lays one out.
     *
     * The visibility markers sit with `class` and `end`; the members they govern sit one level in.
     */
    fun testAClassBodyIsIndentedWithItsVisibilityMarkers() {
        val formatted = format(
            """
            unit U;
            interface
            type
            TThing = class(TObject)
            private
            FValue: Integer;
            public
            procedure Run;
            end;
            implementation
            end.
            """.trimIndent()
        )

        // Two levels in: the interface section indents its contents, and the type section indents again.
        assertTrue("the class must sit under type:\n$formatted", formatted.contains("type\n    TThing = class"))
        assertTrue("private must sit with the class:\n$formatted", formatted.contains("\n    private\n      FValue"))
        assertTrue("public must sit with the class:\n$formatted", formatted.contains("\n    public\n      procedure Run;"))
        assertTrue("end must close at the class's level:\n$formatted", formatted.contains("\n    end;"))
    }

    /**
     * A declaration split over several lines reads as one thing only if its continuation is set in.
     * Both shapes come from a real unit.
     */
    fun testContinuationLinesAreIndented() {
        val formatted = format(
            """
            unit U;
            interface
            type
              TThing = class
                function GetItem(I: Integer): Integer;
                property Items[I: Integer]: Integer
                read GetItem;
                default;
              end;
              TAlias =
              specialize TList<Integer>;
            implementation
            end.
            """.trimIndent()
        )

        assertTrue("the accessor must be set in under its property:\n$formatted",
            formatted.contains("property Items[I: Integer]: Integer\n          read GetItem;"))
        assertTrue("the alias continuation must be set in:\n$formatted",
            formatted.contains("TAlias =\n        specialize"))
    }

    /** `TList < Integer >` does not compile as written; the brackets bind to the name. */
    fun testGenericBracketsBindToTheName() {
        val formatted = format(
            """
            unit U;
            interface
            type
              TAlias = specialize TList < Integer >;
            implementation
            end.
            """.trimIndent()
        )

        assertTrue("no space before the bracket:\n$formatted", formatted.contains("TList<Integer>"))
    }

    /**
     * The Code Style page's switches must do something.
     *
     * They were offered and ignored: the spacing was fixed in the builder, so a user could turn
     * "space around assignment operators" off and watch nothing happen. A setting that is shown and
     * inert is worse than one that is not offered, because it costs the page its credibility.
     */
    fun testTheSpacingSettingsAreHonoured() {
        val source = """
            program P;
            var I: Integer;
            begin
              I := 1 + 2;
            end.
        """.trimIndent()

        assertTrue("spaces by default", format(source).contains("I := 1 + 2;"))

        val settings = com.intellij.psi.codeStyle.CodeStyleSettingsManager.getInstance(project).currentSettings
            .getCommonSettings(com.activemind.intellij.pascal.lang.PascalLanguage)
        val assignment = settings.SPACE_AROUND_ASSIGNMENT_OPERATORS
        val additive = settings.SPACE_AROUND_ADDITIVE_OPERATORS
        try {
            settings.SPACE_AROUND_ASSIGNMENT_OPERATORS = false
            settings.SPACE_AROUND_ADDITIVE_OPERATORS = false

            val tightened = format(source)
            assertTrue("both switches must take effect:\n$tightened", tightened.contains("I:=1+2;"))
        } finally {
            settings.SPACE_AROUND_ASSIGNMENT_OPERATORS = assignment
            settings.SPACE_AROUND_ADDITIVE_OPERATORS = additive
        }
    }

    /** Generic brackets are not relational operators, whatever the operator setting says. */
    fun testTheGenericBracketsIgnoreTheOperatorSetting() {
        val settings = com.intellij.psi.codeStyle.CodeStyleSettingsManager.getInstance(project).currentSettings
            .getCommonSettings(com.activemind.intellij.pascal.lang.PascalLanguage)
        val relational = settings.SPACE_AROUND_RELATIONAL_OPERATORS
        try {
            settings.SPACE_AROUND_RELATIONAL_OPERATORS = true

            val formatted = format(
                """
                unit U;
                interface
                type
                  TAlias = specialize TList<Integer>;
                implementation
                end.
                """.trimIndent()
            )
            assertTrue("a space here would not compile:\n$formatted", formatted.contains("TList<Integer>"))
        } finally {
            settings.SPACE_AROUND_RELATIONAL_OPERATORS = relational
        }
    }
}
