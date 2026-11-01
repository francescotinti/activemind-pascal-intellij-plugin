package com.activemind.intellij.pascal.documentation

import com.activemind.intellij.pascal.resolve.PascalBuiltins
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Quick Documentation on a compiler builtin (1.33.0). `WriteLn` has no declaration anywhere, so `Ctrl+B` cannot
 * help; `Ctrl+Q` describes it instead. Only names that do not resolve get the builtin text: a real `Abs` from the
 * RTL, or a user's own `Length`, is documented from its declaration as before.
 */
class PascalBuiltinDocumentationTest : BasePlatformTestCase() {

    private val provider = PascalBuiltinDocumentationTargetProvider()

    private fun targetsAtCaret(text: String) = myFixture.configureByText("Test.pas", text).let { provider.documentationTargets(it, myFixture.caretOffset) }

    fun testWriteLnHasBuiltinDocumentation() {
        val targets = targetsAtCaret("program P;\nbegin\n  Write<caret>Ln('x');\nend.")
        assertEquals("one builtin target", 1, targets.size)
        assertEquals("WriteLn", targets.single().computePresentation().presentableText)
        val html = PascalBuiltinDocumentation.render("writeln")
        assertNotNull(html)
        assertTrue("signature and description, got: $html", html!!.contains("WriteLn") && html.contains("procedure") && html.contains("built-in"))
    }

    fun testADeclaredNameIsNotABuiltin() {
        val targets = targetsAtCaret("program P;\nfunction Length(S: string): Integer; begin Result := 1; end;\nbegin\n  Len<caret>gth('x');\nend.")
        assertTrue("a user's own Length is documented from its declaration, not here", targets.isEmpty())
        assertTrue(targetsAtCaret("program P;\nbegin\n  Unkn<caret>own;\nend.").isEmpty())
    }

    fun testEveryBuiltinIsDocumented() {
        val missing = (PascalBuiltins.TYPES + PascalBuiltins.ROUTINES + PascalBuiltins.CONSTANTS).filter { PascalBuiltinDocumentation.render(it) == null }
        assertEquals("every builtin in the table has a description", emptyList<String>(), missing)
    }
}
