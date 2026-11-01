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

    /**
     * `array of const` — the open array of variants every `Format`-like routine takes. `Exception.CreateFmt`
     * in `sysutilh.inc` line 113 and `TStrings.AddStrings` in `classesh.inc`: with `const` rejected as a type,
     * the heading failed, the class body with it, and `Exception` had no members to go to.
     */
    fun testAnOpenArrayOfConst() {
        val file = assertParsesCleanly(
            """
            program Forms;
            type
              EMy = class
                constructor CreateFmt(const Msg: string; const Args: array of const);
              end;
            procedure Log(Items: array of const);
            begin
            end;
            begin
            end.
            """.trimIndent()
        )
        assertEquals(listOf("CreateFmt", "Log"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
    }

    /**
     * `class property`, with the class-level company it keeps in `TOSVersion` (`sysutilh.inc`) and `TThread`
     * (`classesh.inc`): `class var`, `class constructor`, `private type` and `public const` on one line, `strict
     * private`. The property was the one the grammar lacked; a class body with one in it fell as a whole.
     * Compiles with fpc 3.2.3 (`{$modeswitch advancedrecords}` for the record).
     */
    fun testClassLevelMembers() {
        val file = assertParsesCleanly(
            """
            program Forms;
            {${'$'}mode objfpc}{${'$'}modeswitch advancedrecords}
            type
              TOSVersion = record
              private const
                AllArchitectures = [0..3];
              private
                class var FBuild: Integer;
                class function GetBuild: Integer; static;
                class constructor Create;
              public
                class property Build: Integer read FBuild;
                class property Build2: Integer read GetBuild;
              end;
              TThread = class
              private type
                PEntry = ^Integer;
              strict private
                FHandle: Integer;
              public type
                TTimes = record
                  Idle: QWord;
                end;
                class var FProcessorCount: LongWord;
              public
                class property ProcessorCount: LongWord read FProcessorCount;
              end;
              TAfter = Integer;
            begin
            end.
            """.trimIndent()
        )
        assertEquals(listOf("TOSVersion", "TThread", "PEntry", "TTimes", "TAfter"), typesOf(file))
        assertEquals(listOf("Build", "Build2", "ProcessorCount"), PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalPropertyDecl::class.java).map { it.name })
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
