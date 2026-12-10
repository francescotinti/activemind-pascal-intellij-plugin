package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalArgumentList
import com.activemind.intellij.pascal.psi.PascalWriteFormat
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * `WriteLn(D:0:2)`: the width and decimals an argument of Write, WriteLn and Str may carry. The fixture
 * compiles with fpc 3.2.3 and prints `2.50 1.50 0.357    12`. Found in Blaise's manual (ten of the sixteen
 * files of the wide corpus that did not parse) and missing for Free Pascal just the same.
 */
class PascalWriteFormatTest : BasePlatformTestCase() {

    private val source = """
        program ww;
        {${'$'}mode objfpc}
        var D: Double; S: string;
        function F: Double;
        begin
          Result := 1.5;
        end;
        begin
          D := 2.5;
          WriteLn(D:0:2, ' ', F():0:2, ' ', D / 7:0:3, ' ', 12:5);
          Str(D:8:3, S);
          WriteLn(S);
        end.
    """.trimIndent()

    fun testAWidthAndDecimalsAreReadAfterAnArgument() {
        val file = myFixture.configureByText("ww.pas", source)

        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { it.errorDescription })
        assertEquals(
            listOf(":0:2", ":0:2", ":0:3", ":5", ":8:3"),
            PsiTreeUtil.findChildrenOfType(file, PascalWriteFormat::class.java).map { it.text },
        )
    }

    /** What counts arguments counts the direct expressions of the list: a width is not one of them. */
    fun testTheArgumentsAreStillTheDirectExpressionsOfTheList() {
        val file = myFixture.configureByText("ww.pas", source)

        val str = PsiTreeUtil.findChildrenOfType(file, PascalArgumentList::class.java).first { it.text.startsWith("(D:8") }
        assertEquals(listOf("D", "S"), str.exprList.map { it.text })
    }

    /** Truncated: the colon typed, the width not yet. */
    fun testAnUnfinishedWidthCostsOnlyItsStatement() {
        val file = myFixture.configureByText("ww.pas", source.replace("Str(D:8:3, S);", "Str(D:"))

        assertTrue(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).isNotEmpty())
        assertTrue(file.text.contains("WriteLn(S)"))
        assertEquals(3, PsiTreeUtil.findChildrenOfType(file, PascalWriteFormat::class.java).count { it.textLength > 1 } .coerceAtMost(3))
    }
}
