package com.activemind.intellij.pascal.editor

import com.intellij.codeInsight.highlighting.BraceMatchingUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * `end` closes `begin`, but also `case`, `class`, `record`, `object` and `try`. A token-level
 * matcher cannot tell them apart; these tests pin the contextual behaviour (CLAUDE.md §10.4).
 */
class PascalBraceMatcherTest : BasePlatformTestCase() {

    /** Text around the opener that the caret's `end` matches. */
    private fun openerMatchedAtCaret(text: String): String? {
        myFixture.configureByText("T.pas", text)
        val offset = BraceMatchingUtil.getMatchedBraceOffset(myFixture.editor, false, myFixture.file)
        if (offset < 0) return null
        val fileText = myFixture.file.text
        return fileText.substring(offset, minOf(offset + 8, fileText.length))
    }

    fun testEndOfBeginMatchesBegin() {
        val opener = openerMatchedAtCaret(
            """
            program P;
            begin
              WriteLn('x');
            <caret>end.
            """.trimIndent()
        )
        assertNotNull("expected a match", opener)
        assertTrue("must match 'begin', matched '$opener'", opener!!.startsWith("begin"))
    }

    fun testEndOfCaseMatchesCaseNotOuterBegin() {
        val opener = openerMatchedAtCaret(
            """
            program P;
            var I: Integer;
            begin
              case I of
                1: WriteLn('a');
              <caret>end;
            end.
            """.trimIndent()
        )
        assertNotNull("expected a match", opener)
        assertTrue("must match 'case', not the outer 'begin'; matched '$opener'", opener!!.startsWith("case"))
    }

    fun testEndOfClassMatchesClass() {
        val opener = openerMatchedAtCaret(
            """
            unit U;
            interface
            type
              TFoo = class
                Name: string;
              <caret>end;
            implementation
            end.
            """.trimIndent()
        )
        assertNotNull("expected a match", opener)
        assertTrue("must match 'class', matched '$opener'", opener!!.startsWith("class"))
    }

    fun testEndOfRecordMatchesRecord() {
        val opener = openerMatchedAtCaret(
            """
            unit U;
            interface
            type
              TPoint = record
                X: Integer;
              <caret>end;
            implementation
            end.
            """.trimIndent()
        )
        assertNotNull("expected a match", opener)
        assertTrue("must match 'record', matched '$opener'", opener!!.startsWith("record"))
    }

    fun testEndOfTryMatchesTry() {
        val opener = openerMatchedAtCaret(
            """
            program P;
            begin
              try
                WriteLn('x');
              finally
                WriteLn('y');
              <caret>end;
            end.
            """.trimIndent()
        )
        assertNotNull("expected a match", opener)
        assertTrue("must match 'try', matched '$opener'", opener!!.startsWith("try"))
    }

    fun testUntilMatchesRepeat() {
        val opener = openerMatchedAtCaret(
            """
            program P;
            var I: Integer;
            begin
              repeat
                I := I - 1;
              <caret>until I = 0;
            end.
            """.trimIndent()
        )
        assertNotNull("expected a match", opener)
        assertTrue("must match 'repeat', matched '$opener'", opener!!.startsWith("repeat"))
    }

    /** A broken file must not crash the matcher. */
    fun testBrokenFileDoesNotCrash() {
        myFixture.configureByText("T.pas", "program P; begin case <caret>end")
        BraceMatchingUtil.getMatchedBraceOffset(myFixture.editor, false, myFixture.file)
    }
}
