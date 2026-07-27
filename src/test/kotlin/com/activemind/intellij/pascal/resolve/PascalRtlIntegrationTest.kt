package com.activemind.intellij.pascal.resolve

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

    /** A second name, from a different fragment, so the first is not passing by coincidence. */
    fun testAFileRoutineIsOfferedToo() {
        if (!available) return

        myFixture.configureByText(
            "Main.pas",
            """
            program Main;
            uses
              SysUtils;
            begin
              if FileExist<caret> then
            end.
            """.trimIndent(),
        )
        myFixture.completeBasic()

        val items = myFixture.lookupElementStrings.orEmpty()
        assertTrue(
            "FileExists is declared in filutilh.inc; lookup=$items",
            items.any { it.equals("FileExists", ignoreCase = true) } ||
                myFixture.file.text.contains("FileExists"),
        )
    }
}
