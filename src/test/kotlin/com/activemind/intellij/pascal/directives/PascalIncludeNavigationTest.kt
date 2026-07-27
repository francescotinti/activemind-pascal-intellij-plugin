package com.activemind.intellij.pascal.directives

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/** `{$I file.inc}` navigation (CLAUDE.md §20.5 phase 1). */
class PascalIncludeNavigationTest : BasePlatformTestCase() {

    fun testAnIncludeResolvesToItsFile() {
        val included = myFixture.addFileToProject("helpers.inc", "// fragment\n")
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            {${'$'}I help<caret>ers.inc}
            begin
            end.
            """.trimIndent()
        )
        val target = myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve()
        assertEquals("the directive must navigate to the fragment", included, target)
    }

    fun testTheLongSpellingResolvesToo() {
        val included = myFixture.addFileToProject("helpers.inc", "// fragment\n")
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            {${'$'}INCLUDE help<caret>ers.inc}
            begin
            end.
            """.trimIndent()
        )
        assertEquals(included, myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve())
    }

    fun testAMissingIncludeResolvesToNothing() {
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            {${'$'}I abs<caret>ent.inc}
            begin
            end.
            """.trimIndent()
        )
        assertNull(
            "an absent file must yield null rather than an arbitrary target",
            myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve(),
        )
    }

    /** `{$I+}` is the I/O-checking switch, not an include; it shares the letter. */
    fun testTheIoCheckingSwitchIsNotAnInclude() {
        myFixture.configureByText(
            "main.pas",
            """
            program Main;
            {${'$'}I<caret>+}
            begin
            end.
            """.trimIndent()
        )
        assertNull(
            "the I/O switch must not be mistaken for a file reference",
            myFixture.file.findReferenceAt(myFixture.caretOffset)?.resolve(),
        )
    }
}
