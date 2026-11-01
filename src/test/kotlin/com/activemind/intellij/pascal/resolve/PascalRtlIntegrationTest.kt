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
}
