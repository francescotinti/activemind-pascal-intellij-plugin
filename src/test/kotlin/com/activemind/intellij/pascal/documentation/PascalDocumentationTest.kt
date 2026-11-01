package com.activemind.intellij.pascal.documentation

import com.intellij.testFramework.fixtures.BasePlatformTestCase

class PascalDocumentationTest : BasePlatformTestCase() {

    /** Renders quick documentation for the declaration the caret's reference resolves to. */
    private fun documentationAtCaret(text: String): String? {
        myFixture.configureByText("Test.pas", text)
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
            ?: return null
        // Render directly: the platform's DocumentationResult does not expose its html, and the
        // rendering logic is what this test is about.
        return PascalDocumentationRenderer.render(target)
    }

    fun testShowsSignatureAndKind() {
        val html = documentationAtCaret(
            """
            program P;
            var
              Total: Integer;
            begin
              Tot<caret>al := 1;
            end.
            """.trimIndent()
        )
        assertNotNull("expected documentation html", html)
        assertTrue("must show the declaration, got: $html", html!!.contains("Total"))
        assertTrue("must state the kind, got: $html", html.contains("variable"))
    }

    fun testIncludesPrecedingComment() {
        val html = documentationAtCaret(
            """
            program P;
            // Counts processed records
            procedure DoWork;
            begin
            end;
            begin
              DoW<caret>ork;
            end.
            """.trimIndent()
        )
        assertNotNull(html)
        assertTrue("preceding comment must be used as documentation, got: $html",
            html!!.contains("Counts processed records"))
    }

    fun testDirectiveIsNotUsedAsDocumentation() {
        val html = documentationAtCaret(
            """
            program P;
            {${'$'}IFDEF DEBUG}
            procedure DoWork;
            begin
            end;
            begin
              DoW<caret>ork;
            end.
            """.trimIndent()
        )
        assertNotNull(html)
        assertFalse("a compiler directive is not documentation, got: $html", html!!.contains("IFDEF"))
    }

    fun testHtmlIsEscaped() {
        val html = documentationAtCaret(
            """
            program P;
            var
              Items: array[1..10] of Integer;
            begin
              Ite<caret>ms[1] := 0;
            end.
            """.trimIndent()
        )
        assertNotNull(html)
        assertFalse("raw angle brackets would break rendering", html!!.contains("<array"))
    }

    /**
     * The documentation card beside the completion popup (1.34.0) reads the lookup's `psiElement` through the same
     * provider as Ctrl+Q in the editor: a member lookup must carry one, and the provider must answer for it.
     */
    fun testACompletionItemHasDocumentation() {
        myFixture.configureByText("T.pas", "program P;\ntype\n  TThing = class\n    { Says hello. }\n    procedure Greet(Times: Integer);\n  end;\nvar T: TThing;\nbegin\n  T.<caret>\nend.")
        val element = myFixture.completeBasic().orEmpty().firstOrNull { it.lookupString == "Greet" }
        assertNotNull("Greet is offered", element)
        val psi = element!!.psiElement
        assertNotNull("the lookup carries its declaration", psi)
        val target = PascalDocumentationTargetProvider().documentationTarget(psi!!, null)
        assertNotNull("the provider documents it", target)
        val html = PascalDocumentationRenderer.render(psi)
        assertTrue(html, html.contains("Greet(Times: Integer)") && html.contains("Says hello"))
    }
}
