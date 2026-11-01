package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * What the reader sees: the greyed branches and the message that says why (CLAUDE.md §20.4).
 *
 * Driven through `doHighlighting`, under the project's full configuration — the compiler's predefined
 * symbols for the pinned target, the user's defines, strict for a unit and lenient for a fragment.
 * `§` stands for `$` in the fixtures.
 */
class PascalInactiveBranchAnnotatorTest : BasePlatformTestCase() {

    private fun pas(text: String) = text.trimIndent().replace('§', '$')

    override fun setUp() {
        super.setUp()
        val state = PascalToolchainSettings.getInstance(project).state
        state.targetOs = "linux"
        state.targetCpu = "x86_64"
        state.defines = mutableListOf("DEBUG")
        PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    override fun tearDown() {
        try {
            val state = PascalToolchainSettings.getInstance(project).state
            state.targetOs = ""
            state.targetCpu = ""
            state.defines = mutableListOf()
            PascalDefinesSettings.getInstance(project).configurationChanged()
        } finally {
            super.tearDown()
        }
    }

    /** Message → greyed text, for every inactive-branch annotation of the file. */
    private fun greyedIn(fileName: String, text: String): Map<String, String> {
        val file = myFixture.configureByText(fileName, pas(text))
        return myFixture.doHighlighting()
            .filter { it.severity == HighlightSeverity.INFORMATION && it.description?.startsWith("Inactive branch") == true }
            .associate { it.description to file.text.substring(it.startOffset, it.endOffset).trim() }
    }

    fun testTheTargetsSymbolsDecideWhatIsGreyed() {
        val greyed = greyedIn(
            "u.pas",
            """
            unit U;
            interface
            {§IFDEF WINDOWS}
            const OnWindows = 1;
            {§ENDIF}
            {§IFDEF LINUX}
            const OnLinux = 1;
            {§ENDIF}
            {§IFDEF FPC_HAS_FEATURE_ANSISTRINGS}
            const WithStrings = 1;
            {§ENDIF}
            implementation
            end.
            """,
        )
        assertEquals(mapOf("Inactive branch: 'WINDOWS' is not defined in this configuration" to "const OnWindows = 1;"), greyed)
    }

    fun testTheMessageSaysWhyTheBranchIsDead() {
        val greyed = greyedIn(
            "u.pas",
            """
            unit U;
            interface
            {§IFNDEF DEBUG}
            const Release = 1;
            {§ENDIF}
            {§IFDEF DEBUG}
            const Dbg = 1;
            {§ELSE}
            const NoDbg = 1;
            {§ENDIF}
            {§IF defined(DEBUG) and defined(WINDOWS)}
            const Both = 1;
            {§ENDIF}
            implementation
            end.
            """,
        )
        assertEquals(
            mapOf(
                "Inactive branch: 'DEBUG' is defined in this configuration" to "const Release = 1;",
                "Inactive branch: an earlier branch of this conditional is the active one" to "const NoDbg = 1;",
                "Inactive branch: 'defined(DEBUG) and defined(WINDOWS)' is false in this configuration" to "const Both = 1;",
            ),
            greyed,
        )
    }

    fun testAnUnknownSymbolIsGreyedInAUnitButNotInAFragment() {
        val text = """
            {§IFDEF MYSTERY}
            const Mysterious = 1;
            {§ENDIF}
        """
        assertEquals(mapOf("Inactive branch: 'MYSTERY' is not defined in this configuration" to "const Mysterious = 1;"),
            greyedIn("u.pas", "unit U;\ninterface\n$text\nimplementation\nend."))
        assertTrue(greyedIn("frag.inc", text).isEmpty())
        assertEquals("a family member is decidable in a fragment too", 1,
            greyedIn("frag2.inc", "{§IFDEF WINDOWS}\nconst W = 1;\n{§ENDIF}").size)
    }
}
