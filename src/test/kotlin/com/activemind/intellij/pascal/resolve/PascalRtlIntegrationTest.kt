package com.activemind.intellij.pascal.resolve

import com.intellij.psi.PsiPolyVariantReference
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import java.nio.file.Files
import java.nio.file.Path

/**
 * Include composition against the real `SysUtils` (CLAUDE.md §22.4).
 *
 * Every other test in this area uses a unit shaped like the RTL. This one uses the RTL: the actual
 * `sysutils.pp` shipped with Free Pascal, with its conditional branches, its twenty platform siblings
 * and its two levels of `{$i}`. Fixtures prove the mechanism; only the real file proves the mechanism
 * survives contact with what it was built for.
 *
 * The sources are copied into the fixture as project files rather than mounted as the synthetic library.
 * The library wiring is covered by `PascalLibraryRootsProviderTest`; what a light fixture cannot do is
 * make a synthetic library part of its scope, and testing composition does not need it to.
 *
 * Opt-in and silent when not opted into — the suite must not require the FPC source package (§22.4):
 *
 *     FPC_SOURCE_DIR=/usr/share/fpcsrc ./gradlew test --tests '*PascalRtlIntegrationTest*'
 */
class PascalRtlIntegrationTest : BasePlatformTestCase() {

    private var available = false

    override fun setUp() {
        super.setUp()

        val real = System.getenv("FPC_SOURCE_DIR")?.let { Path.of(it) } ?: return
        val unit = real.resolve("rtl/unix/sysutils.pp")
        val fragments = real.resolve("rtl/objpas/sysutils")
        if (!Files.isRegularFile(unit) || !Files.isDirectory(fragments)) return

        myFixture.addFileToProject("rtl/sysutils.pp", Files.readString(unit))
        Files.list(fragments).use { entries ->
            entries.filter { it.toString().endsWith(".inc") }.forEach { fragment ->
                myFixture.addFileToProject("rtl/${fragment.fileName}", readIgnoringEncoding(fragment))
            }
        }
        // Classes too, since 1.31.0: the same layout, `rtl/unix/classes.pp` over `rtl/objpas/classes/*.inc`.
        myFixture.addFileToProject("rtl/classes.pp", Files.readString(real.resolve("rtl/unix/classes.pp")))
        Files.list(real.resolve("rtl/objpas/classes")).use { entries ->
            entries.filter { it.toString().endsWith(".inc") }.forEach { fragment ->
                myFixture.addFileToProject("rtl/${fragment.fileName}", readIgnoringEncoding(fragment))
            }
        }
        // The System unit too, since 1.32.0: `rtl/linux/system.pp` over `rtl/unix`, `rtl/inc` and `rtl/objpas`.
        myFixture.addFileToProject("rtl/system.pp", readIgnoringEncoding(real.resolve("rtl/linux/system.pp")))
        myFixture.addFileToProject("rtl/objpas.pp", readIgnoringEncoding(real.resolve("rtl/objpas/objpas.pp")))
        for (dir in listOf("rtl/inc", "rtl/unix", "rtl/linux", "rtl/objpas")) {
            Files.list(real.resolve(dir)).use { entries ->
                entries.filter { it.toString().endsWith(".inc") }.forEach { fragment ->
                    if (myFixture.findFileInTempDir("rtl/${fragment.fileName}") == null) {
                        myFixture.addFileToProject("rtl/${fragment.fileName}", readIgnoringEncoding(fragment))
                    }
                }
            }
        }
        available = true
    }

    /** Some RTL fragments are not valid UTF-8; the bytes matter only as text to parse. */
    private fun readIgnoringEncoding(path: Path): String =
        String(Files.readAllBytes(path), Charsets.ISO_8859_1)

    /**
     * `IntToStr` is declared in `sysstrh.inc`, which `sysutilh.inc` includes, which `sysutils.pp`
     * includes. Two hops, both of them across directories in the real tree.
     */
    fun testIntToStrIsOfferedFromTheRealSysUtils() {
        if (!available) return

        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              SysUtils;
            begin
              WriteLn(IntToSt<caret>);
            end.
            """.trimIndent(),
        )
        myFixture.completeBasic()

        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue(
            "IntToStr must reach completion through two levels of include; lookup=$items",
            items.any { it.equals("IntToStr", ignoreCase = true) } ||
                myFixture.file.text.contains("IntToStr"),
        )
    }

    /**
     * Go to Declaration, not completion: the indexed lookup behind a reference must reach a fragment two
     * includes below the unit. This is the user's `Ctrl+B` on `IntToStr` (2026-11-01).
     */
    fun testIntToStrResolvesFromTheRealSysUtils() {
        if (!available) return

        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              SysUtils;
            begin
              WriteLn(IntToStr(1));
            end.
            """.trimIndent(),
        )
        val file = myFixture.file
        val reference = file.findReferenceAt(file.text.indexOf("IntToStr(1)") + 1) as com.intellij.psi.PsiPolyVariantReference
        // Three overloads (Longint, Int64, QWord) all take one argument: a poly-variant reference keeps them
        // all and the IDE offers a chooser. What must not happen is zero targets.
        val targets = reference.multiResolve(false).mapNotNull { it.element }
        assertTrue("IntToStr must resolve into sysstrh.inc through two levels of include", targets.isNotEmpty())
        assertEquals(setOf("sysstrh.inc"), targets.map { it.containingFile.name }.toSet())
    }

    /**
     * A second name, from a different fragment, so the first is not passing by coincidence — and this time
     * resolution too. `ExtractFileExt` is in `finah.inc`, which `sysutilh.inc` includes twice (once per
     * `PathStr` macro value); the two inclusions are one file and one declaration.
     *
     * Not `FileExists`, which this test used to ask for: until 1.29.0 `filutilh.inc` did not parse past
     * `TSearchRec` — a record field carrying `deprecated 'use TimeStamp instead'` — and the old assertion
     * held only because the *body* in `filutil.inc` was in the closure. A passing test hid a parser gap;
     * `FileExists` has its own test below, which fails as soon as that fragment stops parsing again.
     */
    fun testAFileNameRoutineIsOfferedAndResolvesToo() {
        if (!available) return

        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              SysUtils;
            begin
              WriteLn(ExtractFileEx<caret>);
            end.
            """.trimIndent(),
        )
        myFixture.completeBasic()
        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue(
            "ExtractFileExt is declared in finah.inc; lookup=$items",
            items.any { it.equals("ExtractFileExt", ignoreCase = true) } || myFixture.file.text.contains("ExtractFileExt"),
        )

        myFixture.configureByText("Main2.pas", "program Main2;\nuses\n  SysUtils;\nbegin\n  WriteLn(ExtractFileExt('a.pas'));\nend.")
        val file = myFixture.file
        val target = file.findReferenceAt(file.text.indexOf("ExtractFileExt(") + 1)!!.resolve()
        assertNotNull("ExtractFileExt must resolve into finah.inc", target)
        assertEquals("finah.inc", target!!.containingFile.name)
    }

    /**
     * The file API of `SysUtils` — `FileExists`, `FileOpen`, `FileAge`, … — is declared in `filutilh.inc`, whose
     * `TSearchRec` carries `Time : Int64 deprecated 'use TimeStamp instead';`. Before 1.29.0 the grammar took
     * hint directives on routines only, recovery swallowed the rest of the fragment, and none of those names
     * had a heading to resolve to (user report, 2026-11-01). `FileExists` is overloaded on the string type
     * (`UnicodeString` and `RawByteString`, same arity), so the reference is poly-variant: every target must
     * be a heading in that fragment.
     */
    fun testFileExistsResolvesIntoFilutilh() {
        if (!available) return

        myFixture.configureByText("Main3.pas", "program Main3;\nuses\n  SysUtils;\nbegin\n  if FileExists('a.pas') then WriteLn('yes');\nend.")
        val file = myFixture.file
        val reference = file.findReferenceAt(file.text.indexOf("FileExists(") + 1) as PsiPolyVariantReference
        val targets = reference.multiResolve(false).mapNotNull { it.element }
        assertTrue("FileExists must resolve into filutilh.inc; got ${targets.map { it.containingFile.name }}", targets.isNotEmpty())
        assertEquals(setOf("filutilh.inc"), targets.map { it.containingFile.name }.toSet())
    }

    /**
     * The class hierarchies of `SysUtils` and `Classes` (user report, 2026-11-01: "classes and methods of the
     * standard library do not resolve"). Until 1.31.0 neither header parsed to its end: `sysutilh.inc` stopped
     * at `Array[0..{§ifdef CPU16}32766{§else}32767{§endif}]` and `classesh.inc` at
     * `QueryInterface({§IFDEF FPC_HAS_CONSTREF}constref{§ELSE}const{§ENDIF} IID …)` — conditionals inside a
     * construct, both branches at the parser — and `Exception`, `TStringList`, `TFileStream` were never
     * indexed. With dead branches as trivia for the parser (ADR-0002) they are.
     */
    fun testTheStandardClassesResolve() {
        if (!available) return

        val text = "program Main4;\nuses\n  SysUtils, Classes;\nvar\n  E: Exception;\n  L: TStringList;\n  F: TFileStream;\nbegin\n  L := TStringList.Create;\n  L.Add('x');\nend."
        myFixture.configureByText("Main4.pas", text)
        val file = myFixture.file
        fun fileOf(marker: String): String {
            val offset = text.indexOf(marker) + 1
            val reference = file.findReferenceAt(offset) ?: return "no reference at '$marker'"
            val targets = (reference as? PsiPolyVariantReference)?.multiResolve(false)?.mapNotNull { it.element } ?: listOfNotNull(reference.resolve())
            return targets.map { it.containingFile.name }.toSet().joinToString("+").ifEmpty { "unresolved" }
        }
        val results = listOf("Exception;", "TStringList;", "TFileStream;", "Add('x')").associateWith { fileOf(it) }
        val diagnosis = if (results.values.any { !it.endsWith(".inc") }) {
            val scope = com.intellij.psi.search.GlobalSearchScope.allScope(project)
            val classes = PascalUnitResolver.findUnit(project, "Classes", scope)
            val indexed = com.intellij.psi.stubs.StubIndex.getElements(
                com.activemind.intellij.pascal.index.PascalTypeIndex.KEY, "tstringlist", project, scope,
                com.activemind.intellij.pascal.psi.PascalTypeDecl::class.java,
            ).map { it.containingFile.name }
            " — unit Classes=${classes?.name}, its interface includes=${classes?.let { PascalIncludes.interfaceIncludes(it).map { f -> f.name } }}, index[tstringlist]=$indexed"
        } else ""
        assertEquals(
            "$results$diagnosis",
            mapOf("Exception;" to "sysutilh.inc", "TStringList;" to "classesh.inc", "TFileStream;" to "classesh.inc", "Add('x')" to "classesh.inc"),
            results,
        )
    }

    /**
     * The implicit `System` unit (1.32.0): `TObject` lives in `rtl/inc/objpash.inc`, two includes below
     * `rtl/linux/system.pp` (`sysunixh.inc` → `systemh.inc` → `objpash.inc`), and nobody writes `uses System`.
     * `O.Free`, `.ClassName` and the `Create` every class inherits must resolve there without a `uses` clause.
     */
    fun testTObjectComesFromTheImplicitSystemUnit() {
        if (!available) return

        val text = "program Main5;\ntype\n  TMine = class\n  end;\nvar\n  O: TObject;\n  M: TMine;\nbegin\n  O.Free;\n  M := TMine.Create;\n  WriteLn(M.ClassName);\nend."
        myFixture.configureByText("Main5.pas", text)
        val file = myFixture.file
        fun fileOf(marker: String, skip: Int): String {
            val reference = file.findReferenceAt(text.indexOf(marker) + skip) ?: return "no reference at '$marker'"
            val targets = (reference as? PsiPolyVariantReference)?.multiResolve(false)?.mapNotNull { it.element } ?: listOfNotNull(reference.resolve())
            return targets.map { it.containingFile.name }.toSet().joinToString("+").ifEmpty { "unresolved" }
        }
        val results = mapOf("O.Free" to fileOf("O.Free", 3), "TMine.Create" to fileOf("TMine.Create", 7), "M.ClassName" to fileOf("M.ClassName", 3), "TObject" to fileOf("TObject;", 1))
        assertEquals(results.toString(), mapOf("O.Free" to "objpash.inc", "TMine.Create" to "objpash.inc", "M.ClassName" to "objpash.inc", "TObject" to "objpash.inc"), results)
    }

    /**
     * The member popup on a real `TStream` (1.34.0, the user's `UEntitaArchivio.pas` line 39: `Stream.`): methods
     * with their parameters, properties with their type, inherited `TObject` members — each lookup carrying the
     * declaration the documentation card will show.
     */
    fun testTheMemberPopupOnARealStream() {
        if (!available) return

        myFixture.configureByText(
            "UEntita.pas",
            "unit UEntita;\ninterface\nuses SysUtils, Classes;\ntype\n  TEntita = class\n    procedure SaveToStream(Stream: TStream);\n  end;\nimplementation\nprocedure TEntita.SaveToStream(Stream: TStream);\nbegin\n  Stream.<caret>\nend;\nend.",
        )
        val items = myFixture.completeBasic().orEmpty().associateBy { it.lookupString }
        val writeDWord = items["WriteDWord"] ?: error("WriteDWord not offered: ${items.keys.sorted()}")
        val presentation = com.intellij.codeInsight.lookup.LookupElementPresentation().also(writeDWord::renderElement)
        assertTrue("parameters shown, got '${presentation.tailText}'", presentation.tailText.orEmpty().startsWith("("))
        assertEquals("classesh.inc", writeDWord.psiElement?.containingFile?.name)
        val position = items["Position"] ?: error("Position not offered")
        assertEquals("Int64", com.intellij.codeInsight.lookup.LookupElementPresentation().also(position::renderElement).typeText)
        val free = items["Free"] ?: error("Free not offered")
        assertEquals("objpash.inc", free.psiElement?.containingFile?.name)

        // Choosing the method: `()` with the caret inside, and Parameter Info has the real signature there (1.35.0).
        myFixture.lookup.currentItem = writeDWord
        myFixture.finishLookup(com.intellij.codeInsight.lookup.Lookup.NORMAL_SELECT_CHAR)
        assertTrue(myFixture.editor.document.text, myFixture.editor.document.text.contains("Stream.WriteDWord()"))
        val context = com.intellij.testFramework.utils.parameterInfo.MockCreateParameterInfoContext(myFixture.editor, myFixture.file)
        assertNotNull(com.activemind.intellij.pascal.completion.PascalParameterInfoHandler().findElementForParameterInfo(context))
        val signatures = context.itemsToShow.orEmpty().mapNotNull { (it as? com.activemind.intellij.pascal.psi.PascalRoutineDecl)?.routineHeading?.text?.replace(Regex("\\s+"), " ") }
        assertTrue("WriteDWord's heading from classesh.inc, got $signatures", signatures.any { it.contains("WriteDWord") && it.contains("Cardinal") })
    }
}
