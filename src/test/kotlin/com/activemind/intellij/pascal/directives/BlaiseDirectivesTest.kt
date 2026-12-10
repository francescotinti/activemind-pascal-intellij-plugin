package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.resolve.PascalIncludes
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The conditional directives as Blaise reads them (owner's decision, 2026-12-10; ADR-0005 point 10).
 *
 * Measured on 0.16.2 with one program per form, an undeclared `Bad()` as the witness of "this text was
 * compiled" (`work/dialect/dir/`). Blaise knows six directives — `IFDEF`, `IFNDEF`, `ELSE`, `ENDIF`,
 * `DEFINE`, `UNDEF` — and every other one is **not a directive at all**: `{$IF}` opens nothing, so its
 * `{$ENDIF}` closes the enclosing `{$IFDEF}`, and an `{$ELSE}` left without an opener turns the text off up
 * to the next `{$ENDIF}`. The editor shows what the compiler compiles, and says so on the directive.
 */
class BlaiseDirectivesTest : BasePlatformTestCase() {

    private val blaise = BlaisePredefinedSymbols.forTarget("linux", "x86_64", strict = true)
    private val freePascal = PascalPredefinedSymbols.forTarget("linux", "x86_64", com.activemind.intellij.pascal.toolchain.PascalMode.OBJFPC, strict = true)

    private fun dead(text: String, configuration: PascalConditionalConfiguration): List<String> =
        PascalConditionalBranches.inactiveRangesIn(text, configuration).map { it.range.substring(text).trim() }

    private fun compiler(kind: PascalCompilerKind) {
        PascalToolchainSettings.getInstance(project).state.compilerKind = kind.name
        PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    override fun tearDown() {
        try {
            compiler(PascalCompilerKind.FPC)
        } finally {
            super.tearDown()
        }
    }

    fun testAnExpressionConditionalOpensNothing() {
        val text = "{${'$'}IF 1 > 2}A{${'$'}ENDIF}"
        assertEquals(emptyList<String>(), dead(text, blaise))
        assertEquals("Free Pascal evaluates it", listOf("A"), dead(text, freePascal))
        assertEquals(emptyList<String>(), dead("{${'$'}IFOPT H+}A{${'$'}ENDIF}", blaise))
        assertEquals(emptyList<String>(), dead("{${'$'}IFC 1 > 2}A{${'$'}ENDC}", blaise))
    }

    /** The `{$ENDIF}` written for the `{$IF}` closes the `{$IFDEF}`: `B` is compiled (measured). */
    fun testItsEndIfClosesTheEnclosingConditional() {
        val text = "{${'$'}IFDEF NOPE}{${'$'}IF 1 > 0}X{${'$'}ENDIF}B{${'$'}ENDIF}"
        assertEquals(listOf("{${'$'}IF 1 > 0}X"), dead(text, blaise))
        assertEquals("the whole of it for Free Pascal", listOf("{${'$'}IF 1 > 0}X{${'$'}ENDIF}B"), dead(text, freePascal))
    }

    /** `{$IF c}G{$ELSE}B{$ENDIF}`: the else is an orphan, and Blaise skips from an orphan to the end-if. */
    fun testAnElseWithoutAnOpenerTurnsTheTextOff() {
        assertEquals(listOf("B"), dead("{${'$'}IF 1 > 2}G{${'$'}ELSE}B{${'$'}ENDIF}", blaise))
        assertEquals(listOf("B"), dead("{${'$'}IF 1 > 0}G{${'$'}ELSE}B{${'$'}ENDIF}", blaise))
        assertEquals(listOf("B"), dead("{${'$'}ELSE}B{${'$'}ENDIF}", blaise))
        assertEquals(listOf("B"), dead("{${'$'}DEFINE YES}{${'$'}IFDEF YES}{${'$'}IF 1 > 2}G{${'$'}ENDIF}G2{${'$'}ELSE}B{${'$'}ENDIF}", blaise))
    }

    fun testElseIfAndIfEndAreNotDirectives() {
        assertEquals(listOf("G{${'$'}ELSEIF 1 > 0}B"), dead("{${'$'}IFDEF NOPE}G{${'$'}ELSEIF 1 > 0}B{${'$'}ENDIF}", blaise))
        assertEquals(emptyList<String>(), dead("{${'$'}DEFINE YES}{${'$'}IFDEF YES}G{${'$'}ELSEIF 1 > 0}B{${'$'}ENDIF}", blaise))
        assertEquals(listOf("G{${'$'}IFEND}B"), dead("{${'$'}IFDEF NOPE}G{${'$'}IFEND}B{${'$'}ENDIF}", blaise))
        assertEquals(listOf("G{${'$'}ELSEC}B"), dead("{${'$'}IFDEF NOPE}G{${'$'}ELSEC}B{${'$'}ENDIF}", blaise))
        assertEquals("UNDEFC undefines nothing", emptyList<String>(), dead("{${'$'}DEFINE X}{${'$'}UNDEFC X}{${'$'}IFNDEF X}B{${'$'}ENDIF}", blaise).filter { it != "B" })
        assertEquals(listOf("B"), dead("{${'$'}DEFINE X}{${'$'}UNDEFC X}{${'$'}IFNDEF X}B{${'$'}ENDIF}", blaise))
        assertEquals(listOf("B"), dead("{${'$'}DEFINEC X}{${'$'}IFDEF X}B{${'$'}ENDIF}", blaise))
    }

    /** `(*$IFDEF X*)` is a comment to Blaise, a directive to Free Pascal. */
    fun testTheParenthesisFormIsAComment() {
        val text = "(*${'$'}IFDEF NOPE*)A(*${'$'}ENDIF*)"
        assertEquals(emptyList<String>(), dead(text, blaise))
        assertEquals(listOf("A"), dead(text, freePascal))
    }

    /** What Blaise does read stays as it was. */
    fun testTheSixDirectivesBlaiseKnows() {
        assertEquals(listOf("A"), dead("{${'$'}IFDEF NOPE}A{${'$'}ELSE}B{${'$'}ENDIF}", blaise))
        assertEquals(listOf("B"), dead("{${'$'}IFDEF BLAISE}A{${'$'}ELSE}B{${'$'}ENDIF}", blaise))
        assertEquals(listOf("A"), dead("{${'$'}DEFINE X}{${'$'}UNDEF X}{${'$'}IFDEF X}A{${'$'}ENDIF}", blaise))
        assertEquals(listOf("A"), dead("{${'$'}IFNDEF BLAISE}A{${'$'}ENDIF}", blaise))
    }

    private val guarded = "program P;\nprocedure Good();\nbegin\nend;\nbegin\n{${'$'}IF 1 > 2}\n  Good();\n{${'$'}ENDIF}\nend."

    private fun warnings(): List<String> =
        myFixture.doHighlighting().filter { it.severity == HighlightSeverity.WARNING }.mapNotNull { it.description }

    fun testInABlaiseProjectTheBodyOfAnIfIsCodeAndTheDirectiveIsMarked() {
        compiler(PascalCompilerKind.BLAISE)
        val file = myFixture.configureByText("P.pas", guarded)
        val call = file.findElementAt(guarded.lastIndexOf("Good"))!!
        assertEquals("the call is in the tree, not in a dead branch", "Good", call.text)
        val found = warnings()
        assertEquals(found.toString(), 1, found.count { it.contains("{${'$'}IF}") && it.contains("Blaise") })
    }

    fun testInAFreePascalProjectTheSameTextIsADeadBranchAndNothingIsMarked() {
        val file = myFixture.configureByText("P.pas", guarded)
        assertNotSame("Good", file.findElementAt(guarded.lastIndexOf("Good"))!!.text)
        assertEquals(emptyList<String>(), warnings())
    }

    fun testEachIgnoredDirectiveIsMarkedAndTheOthersAreNot() {
        compiler(PascalCompilerKind.BLAISE)
        myFixture.configureByText(
            "P.pas",
            "program P;\n{${'$'}DEFINE X}\n{${'$'}IFDEF X}\n{${'$'}ELSEIF 1 > 0}\n{${'$'}ENDIF}\n{${'$'}IFOPT H+}\n{${'$'}IFEND}\n(*${'$'}IFDEF X*)\n{${'$'}I+}\n{${'$'}R-}\n{${'$'}UNDEF X}\nbegin\nend.",
        )
        val found = warnings()
        assertEquals(found.toString(), 4, found.size)
        assertTrue(found.toString(), found.any { it.contains("{${'$'}ELSEIF}") } && found.any { it.contains("{${'$'}IFOPT}") } && found.any { it.contains("{${'$'}IFEND}") } && found.any { it.contains("comment") })
    }

    /** `{$I file}` is not read by Blaise — not even looked for: nothing of the fragment reaches the unit. */
    fun testAnIncludeBringsNothingInAndIsMarked() {
        myFixture.addFileToProject("part.inc", "procedure FromPart();\n")
        val text = "unit U;\ninterface\n{${'$'}I part.inc}\nimplementation\nend."
        val unit = myFixture.configureByText("U.pas", text)
        assertEquals("Free Pascal reads it", listOf("part.inc"), PascalIncludes.interfaceIncludes(unit).map { it.name })
        assertEquals(emptyList<String>(), warnings())

        compiler(PascalCompilerKind.BLAISE)
        val again = myFixture.configureByText("U2.pas", text.replace("unit U;", "unit U2;"))
        assertEquals(emptyList<String>(), PascalIncludes.interfaceIncludes(again).map { it.name })
        val found = warnings()
        assertEquals(found.toString(), 1, found.count { it.contains("include") })
    }
}
