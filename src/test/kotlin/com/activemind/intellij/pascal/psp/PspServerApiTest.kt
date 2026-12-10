package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.inspections.PascalUnresolvedReferenceInspection
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * What the server gives a page — `Request`, `Response`, `Server`, `Session`, `Application`, `DB`, `Write`… —
 * is completed and resolved in the editor (1.49.0), from the declarations in `psp/PspServerApi.pas`. And what
 * the page's compiler does not have is not offered: Free Pascal's own names, and a `uses` clause.
 *
 * The names were measured on the server on 2026-12-10 (`pspd --dev`, one page per name, server commit
 * c089623): everything asserted "offered" below compiled there, everything asserted "not offered" answered
 * "Unknown identifier" / "Unknown type".
 */
class PspServerApiTest : BasePlatformTestCase() {

    /** What completion offers at the caret; when the only candidate was inserted, the text says so instead. */
    private fun offeredIn(page: String, name: String = "p.psp"): List<String> {
        myFixture.configureByText(name, page)
        myFixture.completeBasic()
        return myFixture.lookupElementStrings ?: listOf("inserted: " + myFixture.editor.document.text)
    }

    private fun assertOffers(page: String, vararg names: String) {
        val offered = offeredIn(page)
        val text = myFixture.editor.document.text
        names.forEach { assertTrue("$it not offered in $page: $offered", it in offered || (offered.size == 1 && text.contains(it))) }
    }

    fun testTheMembersOfAServerObjectAreOffered() {
        assertOffers("<% Request.<caret> %>", "Form", "QueryString", "FileCount", "Item")
        assertOffers("<% Response.<caret> %>", "Redirect", "ContentType", "SetCookie")
        assertOffers("<% Server.<caret> %>", "HTMLEncode", "SendMail")
        assertOffers("<% Session.<caret> %>", "CsrfToken", "Abandon")
        assertOffers("<% Application.<caret> %>", "Lock", "Contents")
        assertOffers("<% DB.<caret> %>", "Query", "BeginTransaction")
    }

    fun testTheServerObjectsAndFunctionsAreOffered() {
        assertOffers("<% Res<caret> %>", "Response")
        assertOffers("<% Appl<caret> %>", "Application")
        assertOffers("<%= Format<caret> %>", "FormatDateTime", "FormatMoney", "FormatNumber")
        assertOffers("<%! var Q: TPsp<caret>; %>", "TPspQuery")
    }

    fun testAQueryIsCompletedThroughItsVariableAndThroughTheCall() {
        assertOffers("<%! var Q: TPspQuery; %><% Q.<caret> %>", "EOF", "Field", "Next")
        assertOffers("<% DB.Query('c', 'select 1').<caret> %>", "EOF", "FieldName")
    }

    fun testAServerNameResolvesToItsDeclaration() {
        myFixture.configureByText("r.psp", "<%! var S: string; %><%= Server.HTML<caret>Encode(S) %>")
        val method = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue("resolved to: ${method?.text}", method is PascalRoutineDecl && method.text.startsWith("function HTMLEncode("))
        assertEquals(PspServerApi.FILE_NAME, method!!.containingFile.name)

        myFixture.configureByText("v.psp", "<% Sess<caret>ion.Abandon; %>")
        val variable = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue("resolved to: ${variable?.text}", variable is PascalVarDecl && variable.text.startsWith("Session: TPspSession"))
    }

    /** Pascal Script refuses `uses`: accepting a name of another unit must not write one into the page. */
    fun testCompletionNeverWritesAUsesClauseIntoAPage() {
        myFixture.addFileToProject("Altra.pas", "unit Altra;\ninterface\nfunction LontanaDallaPagina: Integer;\nimplementation\nfunction LontanaDallaPagina: Integer;\nbegin\n  Result := 1;\nend;\nend.")
        val offered = offeredIn("<% Lontana<caret> %>")
        assertFalse("offered: $offered", offered.any { it.contains("LontanaDallaPagina") })
        assertFalse(myFixture.editor.document.text, myFixture.editor.document.text.contains("uses"))

        // The same name in a Pascal file IS offered: the stage is silent for pages only.
        val inAUnit = offeredIn("program P;\nbegin\n  Lontana<caret>\nend.", "P.pas")
        assertTrue("offered: $inAUnit", inAUnit.any { it.contains("LontanaDallaPagina") })
    }

    fun testTheBuiltinsOfAPageArePascalScriptsNotFreePascals() {
        val writes = offeredIn("<% Writ<caret> %>")
        assertFalse("offered: $writes", "WriteLn" in writes)
        assertOffers("<% IntTo<caret> %>", "IntToStr")
        assertOffers("<% Pad<caret> %>", "PadL", "PadR", "PadZ")
        assertOffers("<%! var E: Ext<caret>; %>", "Extended")
        val types = offeredIn("<%! var X: T<caret>; %>")
        assertFalse("offered: $types", "TObject" in types)
        assertFalse("offered: $types", "TDateTime" in types)

        // In a Pascal file nothing changes: Free Pascal's names, and none of the server's.
        val unit = offeredIn("program P;\nbegin\n  Writ<caret>\nend.", "P.pas")
        assertTrue("offered: $unit", "WriteLn" in unit)
        val server = offeredIn("program Q;\nbegin\n  Reque<caret>\nend.", "Q.pas")
        assertFalse("offered: $server", server.any { it.contains("Request") })
    }

    /** With the Free Pascal sources configured a Pascal file sees `System`; a page never does. */
    fun testAPageDoesNotSeeTheSystemUnitNorTObject() {
        myFixture.addFileToProject(
            "System.pas",
            "unit System;\ninterface\ntype\n  TObject = class\n  public\n    procedure Free;\n  end;\nfunction SoloDiFreePascal: Integer;\nimplementation\nprocedure TObject.Free;\nbegin\nend;\nfunction SoloDiFreePascal: Integer;\nbegin\n  Result := 1;\nend;\nend.",
        )
        val inAUnit = offeredIn("program P;\nbegin\n  SoloDi<caret>\nend.", "P.pas")
        assertTrue("the fixture does not reach System: $inAUnit", inAUnit.any { it.contains("SoloDiFreePascal") })

        val inAPage = offeredIn("<% SoloDi<caret> %>")
        assertFalse("offered: $inAPage", inAPage.any { it.contains("SoloDiFreePascal") })
        val members = offeredIn("<% Request.<caret> %>")
        assertTrue("offered: $members", "Form" in members)
        assertFalse("measured: Request.Free is 'Unknown identifier'. offered: $members", "Free" in members)
    }

    fun testTheKeywordsOfAPageAreTheOnesPascalScriptAccepts() {
        assertOffers("<% whi<caret> %>", "while")
        assertOffers("<% proc<caret> %>", "procedure")
        listOf("rai" to "raise", "inher" to "inherited", "us" to "uses", "cla" to "class", "resour" to "resourcestring").forEach { (typed, word) ->
            val offered = offeredIn("<% $typed<caret> %>")
            assertFalse("$word offered: $offered", word in offered || offered.any { it.startsWith("inserted") && it.contains(word) })
        }
    }

    /** A site's own objects and `before.psp` are not modelled, so an unknown name is still not an error. */
    fun testAnUnknownNameIsStillSilent() {
        myFixture.enableInspections(PascalUnresolvedReferenceInspection())
        myFixture.configureByText("s.psp", "<% Carrello.Aggiungi(1); Request.NonEsiste; %><%= Sconosciuto %>")
        assertEquals(emptyList<String>(), myFixture.doHighlighting().filter { it.description?.contains("Cannot resolve") == true }.map { it.description })
    }

    fun testTheDeclarationsAreReadWithoutErrors() {
        val declarations = PspServerApi.getInstance(project).declarations
        val file = declarations.first().containingFile
        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { "${it.errorDescription} @${it.textOffset}" })
        assertEquals(
            listOf("TPspRequest", "TPspResponse", "TPspServer", "TPspSession", "TPspApplication", "TPspQuery", "TPspDB"),
            declarations.filterIsInstance<PascalTypeDecl>().map { it.name },
        )
        assertEquals(
            listOf("Request", "Response", "Server", "Session", "Application", "DB"),
            declarations.filterIsInstance<PascalVarDecl>().map { it.name },
        )
    }

    /**
     * The measurement itself, repeated when the server's source is at hand
     * (`PSP_SERVER_SOURCE=~/IdeaProjects/pascalscript`): every name `ScriptOnUses` registers is declared in
     * `PspServerApi.pas` under the same class, and nothing else is.
     */
    fun testTheDeclarationsAreTheOnesTheServerRegisters() {
        val root = System.getenv("PSP_SERVER_SOURCE") ?: return
        val source = Files.readString(Path.of(root, "src", "pspengine.pas"))
        val body = source.substringAfter("function ScriptOnUses(").substringBefore("function CreateImporter")
        assertTrue("ScriptOnUses not found in $root", body.length > 1000 && body.length < source.length)

        val registered = sortedSetOf<String>()
        var owner = ""
        val call = Regex("""(AddDelphiFunction|AddClassN|RegisterMethod|RegisterProperty|AddUsedVariableN)\((.*)\);""")
        val heading = Regex("""(?:procedure|function)\s+(?:' \+ PspWriteProc \+ '|(\w+))""")
        body.lines().forEach { line ->
            val match = call.find(line) ?: return@forEach
            val arguments = match.groupValues[2]
            val quoted = Regex("'([^']*)'").findAll(arguments).map { it.groupValues[1] }.toList()
            when (match.groupValues[1]) {
                "AddDelphiFunction" -> registered += "function " + (heading.find(arguments)!!.groupValues[1].ifEmpty { "Write" })
                "AddClassN" -> { owner = quoted.first(); registered += "class $owner" }
                "RegisterMethod" -> registered += "$owner." + heading.find(arguments)!!.groupValues[1]
                "RegisterProperty" -> registered += "$owner." + quoted.first()
                "AddUsedVariableN" -> registered += "var ${quoted[0]}: ${quoted[1]}"
            }
        }

        val declared = sortedSetOf<String>()
        PspServerApi.getInstance(project).declarations.forEach { declaration ->
            when (declaration) {
                is PascalRoutineDecl -> declared += "function ${declaration.name}"
                is PascalVarDecl -> declared += "var ${declaration.name}: ${declaration.typeRef?.text}"
                is PascalTypeDecl -> {
                    declared += "class ${declaration.name}"
                    PsiTreeUtil.findChildrenOfType(declaration, PascalRoutineDecl::class.java).forEach { declared += "${declaration.name}.${it.name}" }
                    PsiTreeUtil.findChildrenOfType(declaration, PascalPropertyDecl::class.java).forEach { declared += "${declaration.name}.${it.name}" }
                }
            }
        }
        assertEquals(registered.joinToString("\n"), declared.joinToString("\n"))
    }

    /**
     * The server's API and a page are judged by Pascal Script whatever the project builds with: in a Blaise
     * project the API is still read without errors, and `Request.` still offers its members. (The API file
     * declares classes and properties, which the Blaise checks of 1.51.0 would mark if it were read as Blaise
     * and they applied — `class`, `default`, untyped parameters.)
     */
    fun testInABlaiseProjectTheServerApiIsStillReadAndOffered() {
        val settings = com.activemind.intellij.pascal.toolchain.PascalToolchainSettings.getInstance(project)
        settings.state.compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.BLAISE.name
        com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project).configurationChanged()
        try {
            val declarations = com.activemind.intellij.pascal.psp.PspServerApi(project).declarations
            assertTrue(declarations.isNotEmpty())
            val errors = com.intellij.psi.util.PsiTreeUtil.findChildrenOfType(declarations.first().containingFile, com.intellij.psi.PsiErrorElement::class.java)
                .map { it.errorDescription + " at " + it.textOffset }
            assertEquals(emptyList<String>(), errors)
            assertOffers("<% Request.<caret> %>", "Form", "QueryString")
        } finally {
            settings.state.compilerKind = com.activemind.intellij.pascal.toolchain.PascalCompilerKind.FPC.name
            com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project).configurationChanged()
        }
    }
}
