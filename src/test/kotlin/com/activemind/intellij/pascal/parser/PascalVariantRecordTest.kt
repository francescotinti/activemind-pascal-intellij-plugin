package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Variant records: `case [Tag:] Type of label: (fields); …` as the last part of a record body, nestable, with
 * empty branches and an optional trailing `;`. `sysutilh.inc` line 45 (`LongRec`), `typinfo.pp`,
 * `varianth.inc` — and behind `LongRec`, the whole `Exception` hierarchy, which recovery used to swallow.
 * The fixture compiles with fpc 3.2.3.
 */
class PascalVariantRecordTest : BasePlatformTestCase() {

    private val fixture = """
        program Variants;
        type
          LongRec = packed record
            case Integer of
              0: (Lo, Hi: Word);
              1: (Bytes: array[0..3] of Byte);
          end;
          TShape = record
            Name: string;
            case Kind: Integer of
              0: (Radius: Double);
              1: (Width, Height: Double;
                  case Boolean of
                    True: (Depth: Double);
                    False: ());
              2, 3: ();
          end;
          TTagged = record
            case Boolean of
              False: (A: Integer);
              True: (B: Integer)
          end;
          TAfter = Integer;
        var
          R: LongRec;
          S: TShape;
        begin
          R.Lo := 1;
          S.Radius := 2.0;
          S.Depth := 1.0;
        end.
        """.trimIndent()

    private fun parse(text: String): PsiFile = myFixture.configureByText("Variants.pas", text)

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }

    fun testVariantPartsParseAndTheFieldsAreFields() {
        val file = parse(fixture)
        assertEquals("unexpected parse errors", emptyList<String>(), errorsOf(file))
        assertEquals(listOf("LongRec", "TShape", "TTagged", "TAfter"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        val fields = PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name }
        assertEquals(listOf("Lo", "Bytes", "Name", "Kind", "Radius", "Width", "Depth", "A", "B"), fields)
    }

    fun testAFieldInAVariantBranchResolvesAsAMember() {
        val file = parse(fixture)
        for (marker in listOf("R.Lo", "S.Radius", "S.Depth")) {
            val target = file.findReferenceAt(file.text.indexOf(marker) + marker.indexOf('.') + 2)?.resolve()
            assertTrue("$marker resolves to a field, got $target", target is PascalFieldDecl)
        }
    }
}
