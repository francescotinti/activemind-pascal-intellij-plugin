package com.activemind.intellij.pascal.parser

import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * `.inc` files are contextual fragments: they have no unit header, so they must still yield
 * highlighting and partial PSI instead of an error cascade (CLAUDE.md §3.2).
 */
class PascalIncludeFragmentTest : BasePlatformTestCase() {

    private fun errorCount(fileName: String, text: String): Int {
        val file = myFixture.configureByText(fileName, text)
        return PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).size
    }

    fun testDeclarationFragmentParsesWithoutCascade() {
        val errors = errorCount(
            "shared.inc",
            """
            const
              SharedMax = 10;

            procedure SharedHelper;
            """.trimIndent()
        )
        assertTrue("a declaration fragment must not cascade, got $errors errors", errors <= 1)
    }

    fun testStatementFragmentParsesWithoutCascade() {
        val errors = errorCount(
            "body.inc",
            """
            WriteLn('one');
            WriteLn('two');
            """.trimIndent()
        )
        assertTrue("a statement fragment must not cascade, got $errors errors", errors <= 1)
    }

    fun testFragmentIsRecognizedAsPascal() {
        val file = myFixture.configureByText("shared.inc", "const A = 1;")
        assertEquals("Object Pascal", file.language.id)
    }

    fun testDirectiveOnlyFragment() {
        val errors = errorCount("defs.inc", "{\$IFDEF DEBUG}\n{\$DEFINE VERBOSE}\n{\$ENDIF}")
        assertEquals("directives alone must parse cleanly", 0, errors)
    }
}
