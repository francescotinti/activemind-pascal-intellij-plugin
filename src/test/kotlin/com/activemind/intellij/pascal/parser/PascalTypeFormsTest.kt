package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Three type forms the RTL headers open with, found on 2026-11-01 when `Ctrl+B` on `TStream`, `Exception` or
 * `TStringList` found nothing: `sysutilh.inc` stopped at line 41 on `TFilename = type string;` and
 * `classesh.inc` at line 143 on `TExceptionClass = class of Exception;` and line 162 on
 * `IFPObserved = Interface [SGUIDObserved]`. After each, recovery resynchronises only on the next section
 * keyword, so the rest of the `type` section — `Exception`, `TStream`, `TStringList`, `TFileStream` — never
 * reached the PSI or the index. Every fixture compiles with fpc 3.2.3.
 */
class PascalTypeFormsTest : BasePlatformTestCase() {

    private fun parse(text: String): PsiFile = myFixture.configureByText("Forms.pas", text)

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }

    private fun typesOf(file: PsiFile): List<String?> =
        PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name }

    private fun assertParsesCleanly(text: String): PsiFile {
        val file = parse(text)
        assertEquals("unexpected parse errors", emptyList<String>(), errorsOf(file))
        return file
    }

    /** `TFileName = type string;` — a distinct type with the same representation (RTTI tells them apart). */
    fun testADistinctTypeDeclaration() {
        val file = assertParsesCleanly(
            """
            program Forms;
            type
              TFileName = type string;
              TMyInt = type Integer;
              TAfter = Integer;
            var
              F: TFileName;
            begin
              F := 'a';
            end.
            """.trimIndent()
        )
        assertEquals(listOf("TFileName", "TMyInt", "TAfter"), typesOf(file))
        val target = file.findReferenceAt(file.text.indexOf("TFileName;") + 1)?.resolve()
        assertTrue("F's type resolves to the distinct type", target is PascalTypeDecl)
    }

    /** `TExceptionClass = class of Exception;` — a metaclass. */
    fun testAClassReferenceType() {
        val file = assertParsesCleanly(
            """
            program Forms;
            type
              TBase = class
              end;
              TBaseClass = class of TBase;
              TAfter = Integer;
            var
              C: TBaseClass;
            begin
              C := TBase;
            end.
            """.trimIndent()
        )
        assertEquals(listOf("TBase", "TBaseClass", "TAfter"), typesOf(file))
    }

    /** An interface GUID: a string literal, or a constant naming one, as `classesh.inc` writes it. */
    fun testAnInterfaceGuidAsLiteralOrConstant() {
        val file = assertParsesCleanly(
            """
            program Forms;
            const
              SGUIDObserved = '{663C603C-3F3C-4CC5-823C-AC8079F979E5}';
            type
              IFPObserved = interface [SGUIDObserved]
                procedure Attach;
              end;
              IPlain = interface ['{11111111-2222-3333-4444-555555555555}']
                procedure Go;
              end;
              TAfter = Integer;
            begin
            end.
            """.trimIndent()
        )
        assertEquals(listOf("IFPObserved", "IPlain", "TAfter"), typesOf(file))
        assertEquals(listOf("Attach", "Go"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
    }
}
