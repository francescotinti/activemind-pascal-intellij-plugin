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

    private fun compiler(kind: com.activemind.intellij.pascal.toolchain.PascalCompilerKind) {
        com.activemind.intellij.pascal.toolchain.PascalToolchainSettings.getInstance(project).state.compilerKind = kind.name
        com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    /**
     * In a Blaise project the card is Blaise's (ADR-0005): `Pos` counts from zero there, `MaxInt` is 64 bits,
     * `Int` is a type — each measured by running a program built with 0.16.2. Free Pascal's text would be wrong.
     */
    fun testInABlaiseProjectTheCardIsBlaises() {
        compiler(com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE)
        try {
            val pos = targetsAtCaret("program P;\nbegin\n  WriteLn(Po<caret>s('b', 'abc'));\nend.").single()
            assertEquals("Pos", pos.computePresentation().presentableText)
            assertNotNull(pos.computeDocumentation())
            val html = BlaiseBuiltinDocumentation.render("pos")!!
            assertTrue(html, html.contains("counted from zero") && html.contains("Pos(Sub, S)"))

            assertEquals("Int32", targetsAtCaret("program P;\nvar\n  N: In<caret>t32;\nbegin\nend.").single().computePresentation().presentableText)
            assertTrue(BlaiseBuiltinDocumentation.render("maxint")!!.contains("9223372036854775807"))
            // A name Blaise provides and nobody measured has no card rather than a guessed one.
            assertTrue(targetsAtCaret("program P;\nbegin\n  ProcessCr<caret>eate();\nend.").isEmpty())
            // And a Free Pascal name is not described at all: Blaise does not have it.
            assertTrue(targetsAtCaret("program P;\nvar\n  N: Inte<caret>ger;\nbegin\nend.").isEmpty())
        } finally {
            compiler(com.activemind.intellij.pascal.toolchain.PascalCompilerKind.FPC)
        }
    }

    /** No card for a name the compiler does not provide: the table of cards stays inside the table of names. */
    fun testEveryBlaiseCardIsForANameBlaiseHas() {
        val strangers = BlaiseBuiltinDocumentation.DOCUMENTED.filterNot { com.activemind.intellij.pascal.resolve.BlaiseBuiltins.isBuiltin(it) }
        assertEquals(emptyList<String>(), strangers)
        assertNull("Free Pascal's card says something else", PascalBuiltinDocumentation.render("Int32"))
    }
}
