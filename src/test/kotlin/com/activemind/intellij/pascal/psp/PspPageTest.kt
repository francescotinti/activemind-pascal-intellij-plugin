package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.inspections.PascalUnresolvedReferenceInspection
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.lang.html.HTMLLanguage
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.codeStyle.CodeStyleManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.psi.xml.XmlTag
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * A Pascal Server Page: HTML with `<% statements %>`, `<%= expression %>` and `<%! declarations %>`, the
 * whole page being ONE script (the format of the server's `psptranslate.pas`, read on 2026-12-07). The
 * fixtures are cut from the server project's own `www/index.psp` and `www/saluto.psp`.
 */
class PspPageTest : BasePlatformTestCase() {

    private val page = """
        <%!
        type
          TVoce = record
            Nome: string;
            Prezzo: Double;
          end;
        var
          Voci: array of TVoce;
          I: Integer;
          Totale: Double;

        procedure Aggiungi(const Nome: string; Prezzo: Double);
        begin
          SetLength(Voci, Length(Voci) + 1);
          Voci[Length(Voci) - 1].Nome := Nome;
        end;
        %><!DOCTYPE html>
        <html lang="it">
        <body>
        <%
          Aggiungi('Caffè', 1.2);
          Totale := 0;
        %>
          <table>
        <% for I := 0 to Length(Voci) - 1 do begin
             Totale := Totale + Voci[I].Prezzo; %>
            <tr><td><%= I + 1 %></td><td><%= Server.HTMLEncode(Voci[I].Nome) %></td></tr>
        <% end; %>
          </table>
          <p><% if Totale > 5 then begin %>sopra<% end else begin %>sotto<% end; %></p>
        </body>
        </html>
    """.trimIndent()

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { "${it.errorDescription} @${it.textOffset}" }

    private fun pascalTreeOf(file: PsiFile): PsiFile = file.viewProvider.getPsi(PspLanguage)!!

    fun testAPageIsOneScriptAcrossItsBlocks() {
        val file = pascalTreeOf(myFixture.configureByText("index.psp", page))

        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(listOf("TVoce"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        assertEquals(listOf("Aggiungi"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
        assertTrue(PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).any { it.text.startsWith("Voci") })
        assertEquals(page, file.text)
    }

    fun testANameUsedInOneBlockResolvesToItsDeclarationInAnother() {
        myFixture.configureByText("index.psp", page.replace("<%= I + 1 %>", "<%= <caret>I + 1 %>"))
        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue("resolved to: ${target?.text}", target is PascalVarDecl && target.text.startsWith("I: Integer"))

        myFixture.configureByText("index2.psp", page.replace("Aggiungi('Caffè'", "<caret>Aggiungi('Caffè'"))
        val routine = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue("resolved to: ${routine?.text}", routine is PascalRoutineDecl)
    }

    fun testTheTextOutsideTheBlocksIsHtml() {
        val file = myFixture.configureByText("index.psp", page)
        val html = file.viewProvider.getPsi(HTMLLanguage.INSTANCE)
        assertNotNull("no HTML tree", html)
        val tags = PsiTreeUtil.findChildrenOfType(html, XmlTag::class.java).map { it.name }
        assertTrue("tags: $tags", tags.containsAll(listOf("html", "body", "table", "tr", "td", "p")))
        assertEquals(page, html!!.text)
    }

    /** The server's own `www/prove/errore-compilazione.psp`. */
    fun testABrokenExpressionIsAnError() {
        val file = pascalTreeOf(myFixture.configureByText("bad.psp", "<p>prima</p>\n<p><%= 1 + %></p>\n"))
        assertTrue("errors: ${errorsOf(file)}", errorsOf(file).isNotEmpty())
    }

    fun testAStatementRightAfterADeclarationBlockIsNotLost() {
        val file = pascalTreeOf(myFixture.configureByText("f.psp", "<%! var I: Integer; %><% for I := 1 to 3 do begin %><b><%= I %></b><% end; %>"))
        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(1, PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalForStatement::class.java).size)
    }

    fun testAnEndWithoutABeginIsOneErrorAndThePageGoesOn() {
        val file = pascalTreeOf(myFixture.configureByText("e.psp", "<% end; %><%! var I: Integer; %><%= I %>"))
        assertEquals(1, errorsOf(file).size)
        assertEquals(listOf("I"), PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name })
    }

    /** `Request`, `Session`, `Write`… are registered by the server at run time: nothing here can know them. */
    fun testNamesTheServerProvidesAreNotReportedAsUnresolved() {
        myFixture.enableInspections(PascalUnresolvedReferenceInspection())
        myFixture.configureByText(
            "saluto.psp",
            "<%! var Nome: string; %><% Nome := Request.Form('nome'); Pippo(Nome); %><p><%= Sconosciuto %></p>",
        )
        val problems = myFixture.doHighlighting().filter { it.description?.contains("Cannot resolve") == true }
        assertEquals(emptyList<String>(), problems.map { it.description })
    }

    fun testCompletionOffersTheNamesOfThePage() {
        myFixture.configureByText("c.psp", "<%! var Contatore: Integer; %><p><%= Conta<caret> %></p>")
        myFixture.completeBasic()
        val offered = myFixture.lookupElementStrings
        assertTrue("offered: $offered; text: ${myFixture.editor.document.text}",
            offered?.contains("Contatore") == true || myFixture.editor.document.text.contains("<%= Contatore %>"))
    }

    fun testReformatLeavesAPageAlone() {
        val file = myFixture.configureByText("index.psp", page)
        WriteCommandAction.runWriteCommandAction(project) { CodeStyleManager.getInstance(project).reformat(file) }
        assertEquals(page, myFixture.editor.document.text)
    }

    fun testAnUnclosedBlockIsStillAPage() {
        val text = "<p>a</p><% if X then begin"
        val file = myFixture.configureByText("u.psp", text)
        assertEquals(text, pascalTreeOf(file).text)
        assertEquals(text, file.viewProvider.getPsi(HTMLLanguage.INSTANCE)!!.text)
    }

    /** The colours come from the lexers: Pascal's inside a block, HTML's own outside, the delimiters apart. */
    fun testTheEditorHighlighterLayersHtmlUnderThePage() {
        myFixture.configureByText("h.psp", "<p class=\"a\"><%= Nome %></p>")
        val iterator = (myFixture.editor as com.intellij.openapi.editor.ex.EditorEx).highlighter.createIterator(0)
        val types = mutableListOf<String>()
        while (!iterator.atEnd()) { types += iterator.tokenType.toString(); iterator.advance() }
        assertTrue("types: $types", types.containsAll(listOf("XML_NAME", "XML_ATTRIBUTE_VALUE_TOKEN", "PSP_EXPR_OPEN", "Pascal:IDENTIFIER", "PSP_EXPR_CLOSE")))
    }

    /** What a page declares belongs to the page: a unit of the project does not see it. */
    fun testAPageDeclarationIsNotVisibleFromAUnit() {
        myFixture.addFileToProject("pagina.psp", "<%! type TSoloPagina = Integer; %><p></p>")
        myFixture.configureByText("Uso.pas", "program Uso;\nvar X: <caret>TSoloPagina;\nbegin\nend.")
        assertNull(myFixture.getReferenceAtCaretPositionWithAssertion().resolve())
    }

    fun testRenameReachesEveryBlockAndLeavesTheHtmlAlone() {
        myFixture.configureByText("r.psp", "<%! var Conto: Integer; %><p id=\"Conto\"><% Co<caret>nto := 1; %><%= Conto %></p>")
        myFixture.renameElementAtCaret("Totale")
        assertEquals("<%! var Totale: Integer; %><p id=\"Conto\"><% Totale := 1; %><%= Totale %></p>", myFixture.editor.document.text)
    }
}
