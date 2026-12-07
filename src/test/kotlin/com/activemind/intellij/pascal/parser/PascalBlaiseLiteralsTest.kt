package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalLiteral
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Blaise's literals in a program (ADR-0005): a multi-line string and digit separators. The fixture builds
 * and runs with Blaise 0.16.2; the lexical rules themselves are pinned in `PascalLexerTest`.
 *
 * They are read in a project whose compiler is Blaise and **only** there: the last test is the same text
 * in a Free Pascal project, where it is the syntax error fpc reports.
 */
class PascalBlaiseLiteralsTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        compiler(PascalCompilerKind.BLAISE)
    }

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

    private val q = "'''"

    private val program = """
        program ml;
        const
          Banner = $q
            hello; end.
            it's { not a comment
            $q;
          Million = 1_000_000;
          Mask = ${'$'}FF_FF;
        var
          After: Int64;
        begin
          After := Million + Mask;
          WriteLn(Banner, After, 1_0.5);
        end.
    """.trimIndent()

    fun testAMultiLineStringIsOneLiteralAndWhatFollowsItIsStillCode() {
        val file = myFixture.configureByText("ml.pas", program)

        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { it.errorDescription })
        val constants = PsiTreeUtil.findChildrenOfType(file, PascalConstDecl::class.java).toList()
        assertEquals(listOf("Banner", "Million", "Mask"), constants.map { it.name })
        val banner = PsiTreeUtil.findChildOfType(constants[0], PascalLiteral::class.java)!!.text
        assertTrue(banner, banner.startsWith(q) && banner.endsWith(q) && banner.contains("{ not a comment"))
        assertEquals("1_000_000", PsiTreeUtil.findChildOfType(constants[1], PascalLiteral::class.java)!!.text)
    }

    fun testANameAfterTheStringResolves() {
        myFixture.configureByText("ml.pas", program.replace("After := Million", "After := Mil<caret>lion"))

        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()

        assertTrue(target?.text, target is PascalConstDecl && target.text.startsWith("Million = 1_000_000"))
    }

    /**
     * Truncated: the string never closes. It is one token to the end of the file and nothing throws. What
     * the parser makes of a file that ends inside a declaration is the same as for `Banner = 'abc` — no
     * declarations at all, a limit older than this rule and not widened by it.
     */
    fun testAnUnclosedMultiLineStringRunsToTheEnd() {
        val file = myFixture.configureByText("ml.pas", program.substringBefore("    $q;"))

        val last = PsiTreeUtil.lastChild(file).let { if (it is PsiErrorElement) PsiTreeUtil.prevLeaf(it)!! else it }
        assertEquals(com.activemind.intellij.pascal.psi.PascalTypes.STRING_LITERAL, last.node.elementType)
        assertTrue(last.text, last.text.startsWith(q) && last.text.contains("not a comment"))
    }

    /** The other half of the contract: a Free Pascal project does not learn Blaise's literals. */
    fun testInAFreePascalProjectTheSameTextIsASyntaxError() {
        compiler(PascalCompilerKind.FPC)

        val file = myFixture.configureByText("ml.pas", program)

        assertTrue(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).isNotEmpty())
        val separated = myFixture.configureByText("sep.pas", "program sep;\nconst\n  Million = 1_000_000;\nbegin\nend.")
        assertTrue(PsiTreeUtil.findChildrenOfType(separated, PsiErrorElement::class.java).isNotEmpty())
    }
}
