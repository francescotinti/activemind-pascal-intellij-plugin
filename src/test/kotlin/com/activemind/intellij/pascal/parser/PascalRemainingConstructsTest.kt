package com.activemind.intellij.pascal.parser

import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The constructs that used to be tokenized but not parsed (docs/GRAMMAR-COVERAGE.md tranche E).
 *
 * Every fixture was compiled with fpc 3.2.3 first, so a failure means the plugin disagrees with the
 * compiler rather than with an assumption.
 */
class PascalRemainingConstructsTest : BasePlatformTestCase() {

    private fun assertParses(text: String) {
        val file = myFixture.configureByText("t.pas", text)
        val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(16)}'" }
        assertEquals("unexpected parse errors", emptyList<String>(), errors)
    }

    fun testOperatorOverloading() = assertParses(
        """
        program O;
        type
          TV = record
            X: Integer;
          end;
        operator + (const A, B: TV): TV;
        begin
        end;
        operator := (const A: Integer): TV;
        begin
        end;
        begin
        end.
        """.trimIndent()
    )

    fun testExportsClause() = assertParses(
        """
        library L;
        procedure Foo;
        begin
        end;
        exports
          Foo, Foo name 'Bar';
        begin
        end.
        """.trimIndent()
    )

    fun testNumericAndIdentifierLabels() = assertParses(
        """
        program L;
        label
          1, Done;
        begin
          goto 1;
        1:
          goto Done;
        Done:
        end.
        """.trimIndent()
    )

    fun testEscapedIdentifier() = assertParses(
        """
        program E;
        var
          &begin: Integer;
        begin
          &begin := 1;
        end.
        """.trimIndent()
    )

    /** An escaped identifier must not be confused with an octal literal — both start with `&`. */
    fun testEscapedIdentifierAndOctalLiteralCoexist() = assertParses(
        """
        program E;
        var
          &end: Integer;
        begin
          &end := &777;
        end.
        """.trimIndent()
    )

    /**
     * `asm … end` parses as an opaque block.
     *
     * The plugin does not understand assembly and does not pretend to: the body is consumed token by
     * token, which is enough to know where the block ends and to keep the rest of the routine parsing.
     */
    fun testAsmBlock() = assertParses(
        """
        program A;
        begin
          asm
            nop
            mov eax, 1
          end;
          WriteLn('after');
        end.
        """.trimIndent()
    )

    /** The statement after an `asm` block must still parse — the point of knowing where it ends. */
    fun testCodeAfterAnAsmBlockStillParses() {
        val file = myFixture.configureByText(
            "t.pas",
            """
            program A;
            var
              Survivor: Integer;
            begin
              asm
                nop
              end;
              Survivor := 1;
            end.
            """.trimIndent()
        )
        assertTrue(
            "the assignment after the asm block must survive",
            PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalAssignmentOrCall::class.java)
                .any { it.text.contains("Survivor") },
        )
    }

    fun testAsmInsideARoutine() = assertParses(
        """
        program A;
        procedure Fast;
        begin
          asm
            nop
          end;
        end;
        begin
        end.
        """.trimIndent()
    )
}
