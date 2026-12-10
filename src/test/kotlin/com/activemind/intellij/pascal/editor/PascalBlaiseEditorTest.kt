package com.activemind.intellij.pascal.editor

import com.activemind.intellij.pascal.editor.highlighting.PascalSyntaxHighlighter
import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.refactoring.PascalRenameInputValidator
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.intellij.codeInsight.template.postfix.templates.LanguagePostfixTemplate
import com.intellij.codeInsight.template.postfix.templates.PostfixLiveTemplate
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.util.ProcessingContext

/**
 * The editor follows the project's compiler too (ADR-0005): what completion offers as a keyword, what a
 * postfix key expands to, which words read as keywords, and what a rename accepts as a name. Each test has
 * its Free Pascal half.
 */
class PascalBlaiseEditorTest : BasePlatformTestCase() {

    override fun tearDown() {
        try {
            compiler(PascalCompilerKind.FPC)
        } finally {
            super.tearDown()
        }
    }

    private fun compiler(kind: PascalCompilerKind) {
        PascalToolchainSettings.getInstance(project).state.compilerKind = kind.name
        PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    private fun keywordsOffered(text: String): List<String> {
        myFixture.configureByText("K.pas", text)
        return myFixture.completeBasic().orEmpty().filter { it.allLookupStrings.size == 1 }.map { it.lookupString }
    }

    private val statement = "program K;\nbegin\n  <caret>\nend."
    private val declaration = "program K;\n<caret>\nbegin\nend."

    fun testCompletionOffersTheKeywordsOfTheProjectsCompiler() {
        compiler(PascalCompilerKind.BLAISE)
        val statements = keywordsOffered(statement)
        assertTrue(statements.toString(), statements.containsAll(listOf("begin", "if", "while", "sar")))
        assertFalse("Blaise has no with", "with" in statements)
        val declarations = keywordsOffered(declaration)
        assertTrue(declarations.toString(), declarations.containsAll(listOf("type", "var", "static", "reference")))
        listOf("resourcestring", "object", "library").forEach { assertFalse(it, it in declarations) }

        compiler(PascalCompilerKind.FPC)
        val fpcStatements = keywordsOffered(statement)
        assertTrue(fpcStatements.toString(), "with" in fpcStatements)
        assertFalse("sar is a name to fpc", "sar" in fpcStatements)
        val fpcDeclarations = keywordsOffered(declaration)
        assertTrue(fpcDeclarations.toString(), fpcDeclarations.containsAll(listOf("resourcestring", "object")))
        assertFalse("static" in fpcDeclarations)
    }

    private fun postfixOffered(key: String): Boolean {
        myFixture.configureByText(
            "O.pas",
            "program P;\ntype\n  TPoint = record\n    X: Byte;\n  end;\nvar\n  Pt: TPoint;\nbegin\n  Pt$key<caret>\nend.",
        )
        val provider = LanguagePostfixTemplate.LANG_EP.forLanguage(PascalLanguage)
        return PostfixLiveTemplate.isApplicableTemplate(provider, key, myFixture.file, myFixture.editor)
    }

    /** `with` does not exist in Blaise ("'with' is not supported in Blaise", 0.16.2): the key would write an error. */
    fun testThePostfixWithIsNotOfferedInABlaiseProject() {
        compiler(PascalCompilerKind.BLAISE)
        assertFalse(postfixOffered(".with"))
        assertTrue("the others still are", postfixOffered(".if"))

        compiler(PascalCompilerKind.FPC)
        assertTrue(postfixOffered(".with"))
    }

    private fun keywordRangesIn(text: String): List<String> {
        myFixture.configureByText("T.pas", text)
        val expectedKey = PascalSyntaxHighlighter.KEYWORD.externalName
        return myFixture.doHighlighting()
            .filter { it.forcedTextAttributesKey?.externalName == expectedKey }
            .map { myFixture.file.text.substring(it.startOffset, it.endOffset) }
    }

    private val contextual = """
        program T;
        type
          TGet = reference to function(): Int32;
          TFoo = class
            static function Make(): Int32;
            Reference: Int32;
          end;
        static function TFoo.Make(): Int32;
        begin
          Result := 1;
        end;
        var
          Static: Int32;
          G: TGet;
        begin
          G := function [Weak G] (): Int32 begin Result := Static; end;
        end.
    """.trimIndent()

    /** `static`, `reference` and `Weak` are words of the language where they stand, and names everywhere else. */
    fun testBlaisesContextualWordsReadAsKeywordsOnlyWhereTheyAreOne() {
        compiler(PascalCompilerKind.BLAISE)

        val highlighted = keywordRangesIn(contextual)

        assertEquals(listOf("reference", "static", "static", "Weak"), highlighted.filter { it.lowercase() in setOf("static", "reference", "weak") })
    }

    fun testANameIsWhatTheProjectsCompilerSaysItIs() {
        // Blaise does not reserve `with` and `label`; it does reserve `sar`, `Exit`, `virtual` (measured on 0.16.2).
        listOf("with", "Label", "Exports").forEach {
            assertTrue(it, PascalIdentifiers.isValidIdentifier(it, PascalDialect.BLAISE))
            assertFalse(it, PascalIdentifiers.isValidIdentifier(it, PascalDialect.FREE_PASCAL))
        }
        listOf("sar", "Exit", "break", "Continue", "virtual", "Override", "external").forEach {
            assertFalse(it, PascalIdentifiers.isValidIdentifier(it, PascalDialect.BLAISE))
            assertTrue(it, PascalIdentifiers.isReservedWord(it, PascalDialect.BLAISE))
            assertTrue(it, PascalIdentifiers.isValidIdentifier(it, PascalDialect.FREE_PASCAL))
        }
        assertFalse("&begin is no escape in Blaise", PascalIdentifiers.isValidIdentifier("&begin", PascalDialect.BLAISE))
        assertTrue(PascalIdentifiers.isValidIdentifier("Total", PascalDialect.BLAISE))
    }

    fun testRenameAsksTheDialectOfTheFile() {
        val text = "program R;\nvar\n  Cou<caret>nt: Byte;\nbegin\nend."
        val validator = PascalRenameInputValidator()

        compiler(PascalCompilerKind.BLAISE)
        myFixture.configureByText("R.pas", text)
        var element = myFixture.elementAtCaret
        assertFalse(validator.isInputValid("Exit", element, ProcessingContext()))
        assertTrue(validator.isInputValid("With", element, ProcessingContext()))

        compiler(PascalCompilerKind.FPC)
        myFixture.configureByText("R.pas", text)
        element = myFixture.elementAtCaret
        assertTrue(validator.isInputValid("Exit", element, ProcessingContext()))
        assertFalse(validator.isInputValid("With", element, ProcessingContext()))
    }
}
