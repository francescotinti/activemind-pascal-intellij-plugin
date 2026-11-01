package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Hint directives — `deprecated ['message']`, `platform`, `experimental`, `unimplemented`, `library` — on
 * declarations other than routines (docs/GRAMMAR-COVERAGE.md).
 *
 * Found in `rtl/objpas/sysutils/filutilh.inc` (2026-11-01): `TSearchRec` carries `Time : Int64 deprecated
 * 'use TimeStamp instead';`, the grammar accepted the directive on routine headings only, and error recovery
 * swallowed the rest of the fragment — `FileOpen`, `FileExists`, `FileAge`, the whole file API of `SysUtils`.
 * Every fixture compiles with fpc 3.2.3 (warnings only).
 */
class PascalHintDirectiveTest : BasePlatformTestCase() {

    private fun parse(text: String): PsiFile = myFixture.configureByText("Hints.pas", text)

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }

    private fun assertParsesCleanly(text: String): PsiFile {
        val file = parse(text)
        assertEquals("unexpected parse errors", emptyList<String>(), errorsOf(file))
        return file
    }

    fun testARecordFieldMayCarryDeprecatedWithAMessage() {
        val file = assertParsesCleanly(
            """
            program Hints;
            type
              TSearchRec = record
                Time: Int64 deprecated 'use TimeStamp instead';
                Name: string;
              end;
            function FileExists(const Name: string): Boolean;
            begin
              Result := Name <> '';
            end;
            begin
            end.
            """.trimIndent()
        )
        val fields = PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.text }
        assertEquals(2, fields.size)
        assertTrue(fields.toString(), fields[0].startsWith("Time: Int64 deprecated"))
        // The declaration after the record is what the RTL lost: it must still be a routine, not debris.
        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java)
        assertEquals("FileExists survives the field's hint", 1, routines.size)
    }

    // A block body: JUnit 3 only runs `void` methods, and assertParsesCleanly returns the file.
    fun testEveryHintWordIsAcceptedOnFieldsConstantsVariablesAndTypes() {
        assertParsesCleanly(
        """
        program Hints;
        {${'$'}mode objfpc}
        type
          TSearchRec = record
            Data: Integer platform;
            Size: Int64 experimental;
          end;
          TOld = Integer deprecated;
          TGone = Integer unimplemented;
          TBox = class
            FValue: Integer deprecated;
          end deprecated 'use TNewBox';
        const
          faHidden = ${'$'}00000002 platform;
          faVolumeId = ${'$'}00000008 platform deprecated;
          faLib = 1 library;
        var
          Counter: Integer deprecated;
          Initial: Integer = 3 platform;
        begin
        end.
        """.trimIndent()
        )
    }

    /** `platform` is a contextual word: as a field NAME it is an ordinary identifier. */
    fun testAFieldNamedAfterAHintWordIsStillAField() {
        val file = assertParsesCleanly(
            """
            program Hints;
            type
              TRec = record
                Platform: Integer;
                Deprecated: Boolean;
              end;
            begin
            end.
            """.trimIndent()
        )
        val fields = PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name }
        assertEquals(listOf("Platform", "Deprecated"), fields)
    }

    /**
     * The name of a hinted declaration is the declared one. With the directive's word left as a loose
     * identifier inside the declaration, `nameIdentifierOf` — which takes the first direct IDENTIFIER as
     * the name — called the field `platform`, and `R.Time` stopped resolving while the file parsed cleanly.
     */
    fun testTheNameOfAHintedDeclarationIsTheDeclaredOne() {
        val file = assertParsesCleanly(
            """
            program Hints;
            type
              TRec = record
                Time: Int64 platform;
              end;
              TOld = Integer deprecated;
            const
              faHidden = 2 platform deprecated;
            var
              Counter: Integer deprecated 'gone';
            begin
            end.
            """.trimIndent()
        )
        val names = PsiTreeUtil.findChildrenOfType(file, PascalNamedElement::class.java)
            .filter { it is PascalFieldDecl || it is PascalTypeDecl || it is PascalConstDecl || it is PascalVarDecl }
            .map { it.name }
        assertEquals(listOf("TRec", "Time", "TOld", "faHidden", "Counter"), names)
    }

    fun testAFieldWithAHintStillResolves() {
        val file = parse(
            """
            program Hints;
            type
              TSearchRec = record
                Time: Int64 deprecated 'use TimeStamp instead';
              end;
            var
              R: TSearchRec;
            begin
              R.Time := 1;
            end.
            """.trimIndent()
        )
        val target = file.findReferenceAt(file.text.lastIndexOf("Time") + 1)?.resolve()
        assertNotNull("R.Time resolves to the field", target)
        assertTrue(target is PascalFieldDecl)
    }
}
