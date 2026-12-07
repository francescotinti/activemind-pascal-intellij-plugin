package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * `file of T` — the typed file. The grammar read the bare `file` and stopped: `of` was an error and the
 * declaration after it was lost. Found on 2026-12-07 by the table of `PascalBlaiseOmissionsTest`, whose
 * Free Pascal half expected it to parse. The fixture compiles with fpc 3.2.3.
 */
class PascalFileOfTypeTest : BasePlatformTestCase() {

    private val program = """
        program FileOf;
        {${'$'}mode objfpc}
        type
          TRec = record A: Integer; end;
          TRecFile = file of TRec;
        var
          F: file of Integer;
          G: file;
          H: TRecFile;
        procedure P(var X: TRecFile; var Y: file);
        begin
        end;
        begin
        end.
    """.trimIndent()

    fun testATypedFileParsesAndItsElementTypeResolves() {
        val file = myFixture.configureByText("FileOf.pas", program.replace("file of TRec", "file of <caret>TRec"))

        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { it.errorDescription })
        assertEquals(listOf("TRec", "TRecFile"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        assertEquals(listOf("F", "G", "H"), PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name })
        assertEquals(listOf("P"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue("resolved to: ${target?.text}", target is PascalTypeDecl && target.text.startsWith("TRec = record"))
    }

    /** Truncated after `of`: the declarations that follow are still there. */
    fun testWithoutItsElementTypeTheNextDeclarationsSurvive() {
        val file = myFixture.configureByText("FileOf.pas", program.replace("F: file of Integer;", "F: file of ;"))

        assertTrue(PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).isNotEmpty())
        val names = PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name }
        assertTrue(names.toString(), names.containsAll(listOf("G", "H")))
        assertEquals(listOf("P"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
    }
}
