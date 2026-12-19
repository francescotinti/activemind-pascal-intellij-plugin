package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.inspections.PascalUnresolvedReferenceInspection
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.resolve.PascalDeclaredNames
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
 * The names were measured on the server on 2026-12-19 (`pspd --dev`, one page per name, server commit
 * 13c99c6, the interpreter written in Blaise): everything asserted "offered" below compiled there, everything
 * asserted "not offered" answered "identificatore sconosciuto" / "tipo sconosciuto". Until 1.51.0 the names
 * were Pascal Script's.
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

    /** The interpreter refuses `uses`: accepting a name of another unit must not write one into the page. */
    fun testCompletionNeverWritesAUsesClauseIntoAPage() {
        myFixture.addFileToProject("Altra.pas", "unit Altra;\ninterface\nfunction LontanaDallaPagina: Integer;\nimplementation\nfunction LontanaDallaPagina: Integer;\nbegin\n  Result := 1;\nend;\nend.")
        val offered = offeredIn("<% Lontana<caret> %>")
        assertFalse("offered: $offered", offered.any { it.contains("LontanaDallaPagina") })
        assertFalse(myFixture.editor.document.text, myFixture.editor.document.text.contains("uses"))

        // The same name in a Pascal file IS offered: the stage is silent for pages only.
        val inAUnit = offeredIn("program P;\nbegin\n  Lontana<caret>\nend.", "P.pas")
        assertTrue("offered: $inAUnit", inAUnit.any { it.contains("LontanaDallaPagina") })
    }

    fun testTheBuiltinsOfAPageAreTheInterpretersNotFreePascals() {
        val writes = offeredIn("<% Writ<caret> %>")
        assertFalse("offered: $writes", "WriteLn" in writes)
        assertOffers("<% IntTo<caret> %>", "IntToStr")
        assertOffers("<% SetL<caret> %>", "SetLength")
        assertOffers("<%! var E: Ext<caret>; %>", "Extended")
        // Pascal Script's own, measured "identificatore sconosciuto" on the interpreter.
        val pads = offeredIn("<% Pad<caret> %>")
        assertFalse("offered: $pads", pads.any { it.contains("PadL") })
        val types = offeredIn("<%! var X: T<caret>; %>")
        assertFalse("offered: $types", "TObject" in types)
        assertTrue("offered: $types", "TDateTime" in types && "TDate" in types && "TInstant" in types)
        val variants = offeredIn("<%! var X: Vari<caret>; %>")
        assertFalse("offered: $variants", variants.any { it.contains("Variant") })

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

    fun testTheKeywordsOfAPageAreTheOnesTheInterpreterAccepts() {
        assertOffers("<% whi<caret> %>", "while")
        assertOffers("<% proc<caret> %>", "procedure")
        assertOffers("<%! type T = cla<caret> %>", "class")
        assertOffers("<% inher<caret> %>", "inherited")
        listOf("rai" to "raise", "us" to "uses", "wit" to "with", "got" to "goto", "resour" to "resourcestring").forEach { (typed, word) ->
            val offered = offeredIn("<% $typed<caret> %>")
            assertFalse("$word offered: $offered", word in offered || offered.any { it.startsWith("inserted") && it.contains(word) })
        }
    }

    /** The dates are Blaise's records: fields and methods, through a variable and through a call. */
    fun testADateIsCompletedAndResolved() {
        assertOffers("<%! var D: TDate; %><% D.<caret> %>", "Year", "Month", "Day", "ToString", "DayOfWeek")
        assertOffers("<% LocalNow(SystemOffset()).<caret> %>", "Date", "Time", "ToString")
        assertOffers("<% LocalNow(SystemOffset()).Date.<caret> %>", "Year", "IsLeapYear")
        assertOffers("<% DB.FieldInstant('c').<caret> %>", "ToUtcDateTime", "Nanoseconds")
        assertOffers("<% Make<caret> %>", "MakeDate", "MakeInstantUtc")

        myFixture.configureByText("d.psp", "<%! var D: TDate; %><%= D.To<caret>String() %>")
        val method = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue("resolved to: ${method?.text}", method is PascalRoutineDecl && method.text.startsWith("function ToString"))
        assertEquals("TDate", PsiTreeUtil.getParentOfType(method, PascalTypeDecl::class.java)?.name)
    }

    /** Measured: `Now` and `Date` are "identificatore sconosciuto" since the dates became Blaise's. */
    fun testTheDatesOfPascalScriptAreGone() {
        val offered = offeredIn("<%= No<caret> %>")
        assertFalse("offered: $offered", "Now" in offered || offered.any { it.startsWith("inserted") && it.contains("Now") })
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
            listOf(
                "TTimeZoneOffset", "TDate", "TTime", "TDateTime", "TDuration", "TInstant",
                "TPspRequest", "TPspResponse", "TPspServer", "TPspSession", "TPspApplication", "TPspQuery", "TPspDB",
            ),
            declarations.filterIsInstance<PascalTypeDecl>().map { it.name },
        )
        assertEquals(
            listOf("Request", "Response", "Server", "Session", "Application", "DB"),
            declarations.filterIsInstance<PascalVarDecl>().map { it.name },
        )
    }

    /**
     * The measurement itself, repeated when the server's source is at hand
     * (`PSP_SERVER_SOURCE=~/IdeaProjects/pascalscript`, branch `main`): every name in the server's own tables —
     * the member lists of `pspengine.pas`, the dates of `pspdate.pas`, `FindBuiltin` and the type names of
     * `pspscript.pas` — is declared in `PspServerApi.pas` or listed in [PspBuiltins], and nothing else is.
     * The server's names are lower case, so the comparison is too.
     */
    fun testTheDeclarationsAreTheOnesTheServerRegisters() {
        val root = System.getenv("PSP_SERVER_SOURCE") ?: return
        val sources = Path.of(root, "motore", "src", "main", "pascal")
        val engine = Files.readString(sources.resolve("pspengine.pas"))
        val dates = Files.readString(sources.resolve("pspdate.pas"))
        val script = Files.readString(sources.resolve("pspscript.pas"))

        /** The words of `Name = ' a b ' + ' c ';` */
        fun words(source: String, name: String): List<String> {
            val value = Regex("""\b$name\s*=([^;]*);""").find(source)?.groupValues?.get(1) ?: error("$name not found in $root")
            val quoted = Regex("'([^']*)'").findAll(value.replace(Regex("""\{[^}]*}"""), "")).joinToString(" ") { it.groupValues[1] }
            return quoted.split(' ').filter { it.isNotBlank() }.also { check(it.isNotEmpty()) { "$name is empty" } }
        }

        val registered = sortedSetOf<String>()
        val statement = words(engine, "StatementMembers")
        mapOf(
            "request" to words(engine, "RequestMembers"),
            "response" to words(engine, "ResponseMembers"),
            "server" to words(engine, "ServerMembers"),
            "session" to words(engine, "SessionMembers"),
            "application" to words(engine, "ApplicationMembers"),
            "db" to statement + words(engine, "DbOnlyMembers"),
            "tpspquery" to statement + "close",
        ).forEach { (owner, members) -> members.forEach { registered += "$owner.$it" } }
        Regex("""Result\.AddObject\('(\w+)'""").findAll(engine).forEach { registered += "object " + it.groupValues[1].lowercase() }
        Regex("""AddTypeName\('(\w+)'\)""").findAll(engine).forEach { registered += "type " + it.groupValues[1].lowercase() }
        (words(engine, "FreeFunctions") + words(dates, "FreeNames")).forEach { registered += "function $it" }
        registered += words(dates, "MethodNames")
        val recordOf = Regex("""AddRecordType\('(\w+)', (\w+)\)""").findAll(dates).associate { it.groupValues[2] to it.groupValues[1].lowercase() }
        assertEquals(6, recordOf.size)
        recordOf.values.forEach { registered += "type $it" }
        Regex("""AddField\((\w+), '(\w+)'""").findAll(dates).forEach { registered += recordOf.getValue(it.groupValues[1]) + "." + it.groupValues[2] }
        val builtins = script.substringAfter("function FindBuiltin(").substringBefore("{ ---")
        Regex("""(?m)^\s+'(\w+)':""").findAll(builtins).forEach { registered += "builtin " + it.groupValues[1] }
        val typeNames = script.substringAfter("FailHere('atteso un tipo, trovato '").substringAfter("case Name of").substringBefore("else")
        Regex("'(\\w+)'").findAll(typeNames).forEach { registered += "primitive " + it.groupValues[1] }
        assertTrue("the server's tables were not read: $registered", registered.size > 150)

        val declared = sortedSetOf<String>()
        val declarations = PspServerApi.getInstance(project).declarations
        fun membersOf(type: PascalTypeDecl): List<String> =
            (PsiTreeUtil.findChildrenOfType(type, PascalRoutineDecl::class.java).mapNotNull { it.name } +
                PsiTreeUtil.findChildrenOfType(type, PascalPropertyDecl::class.java).mapNotNull { it.name } +
                PsiTreeUtil.findChildrenOfType(type, PascalFieldDecl::class.java).flatMap { PascalDeclaredNames.of(it) })
                .map { it.lowercase() }
        val types = declarations.filterIsInstance<PascalTypeDecl>().associateBy { it.name.orEmpty() }
        declarations.forEach { declaration ->
            when (declaration) {
                is PascalRoutineDecl -> declared += (if (declaration.name == "Write") "builtin " else "function ") + declaration.name!!.lowercase()
                is PascalVarDecl -> {
                    val owner = declaration.name!!.lowercase()
                    declared += "object $owner"
                    // Request['name'] is the member '' on the server: Item is the editor's name for it.
                    membersOf(types.getValue(declaration.typeRef!!.text)).filter { "$owner.$it" != "request.item" }.forEach { declared += "$owner.$it" }
                }
                is PascalTypeDecl -> {
                    val name = declaration.name!!.lowercase()
                    // Of the classes only TPspQuery is a name of the server's; the others stand for the objects.
                    if (name == "tpspquery" || !name.startsWith("tpsp")) {
                        declared += "type $name"
                        membersOf(declaration).forEach { declared += "$name.$it" }
                    }
                }
            }
        }
        PspBuiltins.FUNCTION_NAMES.forEach { declared += "builtin " + it.lowercase() }
        PspBuiltins.TYPE_NAMES.forEach { declared += "primitive " + it.lowercase() }
        assertEquals(registered.joinToString("\n"), declared.joinToString("\n"))
    }

    /**
     * The server's API and a page are judged by the page interpreter whatever the project builds with: in a Blaise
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
