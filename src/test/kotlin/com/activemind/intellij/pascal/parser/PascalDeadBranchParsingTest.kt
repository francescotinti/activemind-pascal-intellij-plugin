package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.lexer.PascalInactiveCode
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.psi.PsiComment
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * A provably dead conditional branch is trivia for the parser (ADR-0002, decided with the user on 2026-11-01):
 * one `INACTIVE_CODE` leaf, grouped with the comments, between the directive that opens it and the one that
 * closes it. The live branch parses alone — which is the only way `[0..{§ifdef CPU16}32766{§else}32767{§endif}]`
 * or `({§IFDEF FPC_HAS_CONSTREF}constref{§ELSE}const{§ENDIF} IID: TGUID)` can parse at all. A branch the
 * configuration cannot judge (lenient reading, unknown symbol) is still parsed on both sides. `§` is `$`.
 */
class PascalDeadBranchParsingTest : BasePlatformTestCase() {

    private fun pas(text: String) = text.trimIndent().replace('§', '$')

    private fun state() = PascalToolchainSettings.getInstance(project).state

    private fun reconfigure(block: () -> Unit) {
        block()
        PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    override fun setUp() {
        super.setUp()
        reconfigure { state().defines = mutableListOf(); state().extraArguments = ""; state().targetOs = "linux"; state().targetCpu = "x86_64" }
    }

    override fun tearDown() {
        try {
            reconfigure { state().defines = mutableListOf(); state().extraArguments = ""; state().targetOs = ""; state().targetCpu = "" }
        } finally {
            super.tearDown()
        }
    }

    private fun errorsOf(file: PsiFile) = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { it.errorDescription }

    private fun inactiveLeaves(file: PsiFile) =
        PsiTreeUtil.findChildrenOfType(file, PsiComment::class.java).filter { it.node.elementType == PascalInactiveCode.TOKEN }

    fun testADeadBranchIsOneCommentLeafAndTheLiveBranchParses() {
        val file = myFixture.configureByText(
            "p.pas",
            pas("""
            program P;
            type
              {§IFDEF WINDOWS}
              TWin = class end;
              {§ELSE}
              TNix = class end;
              {§ENDIF}
            begin
            end.
            """),
        )
        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(listOf("TNix"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        val leaves = inactiveLeaves(file)
        assertEquals("one leaf for the dead branch", 1, leaves.size)
        assertEquals("\n  TWin = class end;\n  ", leaves.single().text)
    }

    fun testAConditionalInsideAConstructParsesWhenOneBranchIsDead() {
        val file = myFixture.configureByText(
            "p.pas",
            pas("""
            program P;
            type
              TSearchRec = record
                FindHandle: {§ifdef WINDOWS}Pointer{§else}THandle{§endif};
                Buffer: array[0..{§ifdef CPU16}32766{§else}32767{§endif}] of Byte;
              end;
            function QueryInterface({§IFDEF FPC_HAS_CONSTREF}constref{§ELSE}const{§ENDIF} IID: TGUID; out Obj): HResult;
            begin
              Result := 0;
            end;
            begin
            end.
            """),
        )
        assertEquals(emptyList<String>(), errorsOf(file))
        val field = PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).first()
        assertEquals("THandle", field.typeRef?.text)
        assertEquals(3, inactiveLeaves(file).size)
    }

    fun testAnUnknownSymbolInAFragmentKeepsBothBranches() {
        val file = myFixture.configureByText(
            "frag.inc",
            pas("""
            type
            {§IFDEF SOMETHING_INTERNAL}
            TOne = class end;
            {§ELSE}
            TTwo = class end;
            {§ENDIF}
            """),
        )
        assertEquals(listOf("TOne", "TTwo"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        assertTrue(inactiveLeaves(file).isEmpty())
    }

    fun testTheTreeFollowsAConfigurationChange() {
        val file = myFixture.addFileToProject("u.pas", pas("unit U;\ninterface\ntype\n{§IFDEF MYFLAG}\nTOn = class end;\n{§ELSE}\nTOff = class end;\n{§ENDIF}\nimplementation\nend."))
        assertEquals(listOf("TOff"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        reconfigure { state().defines = mutableListOf("MYFLAG") }
        val reparsed = PsiManager.getInstance(project).findFile(file.virtualFile)!!
        assertEquals(listOf("TOn"), PsiTreeUtil.findChildrenOfType(reparsed, PascalTypeDecl::class.java).map { it.name })
    }
}
