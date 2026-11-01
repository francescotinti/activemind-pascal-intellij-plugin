package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * A broken field costs the field, not the record and not the declarations after it (CLAUDE.md §9.8).
 *
 * The shape comes from `TSearchRec` in `rtl/objpas/sysutils/filutilh.inc`:
 * `FindHandle : {$ifdef FINDHANDLE_IS_POINTER}Pointer{$else}THandle{$endif};` — both branches reach the parser
 * (directives are trivia), so the field reads `FindHandle : Pointer THandle ;`. The field is wrong and
 * stays wrong; what must not happen is what did: `recordType` had no tolerance for the stray `;` the
 * recovery leaves behind, the record failed at `end`, the type section after it was mangled and the
 * fragment's remaining headings — the whole file API of SysUtils — never reached the PSI. `classBody`
 * had learned this in 1.10.x; records had not.
 */
class PascalRecordRecoveryTest : BasePlatformTestCase() {

    fun testABrokenFieldDoesNotCostTheRecordOrWhatFollowsIt() {
        val file = myFixture.configureByText(
            "Rec.pas",
            """
            unit Rec;
            interface
            type
              TSearchRec = record
                Size: Int64;
                FindHandle: Pointer THandle;
                Mode: Integer;
              private
                function GetTimeStamp: TDateTime;
              public
                function IsDirectory: Boolean; inline;
                property TimeStamp: TDateTime read GetTimeStamp;
              end;
            function FileExists(const FileName: string): Boolean;
            implementation
            end.
            """.trimIndent(),
        )
        val errors = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
        assertEquals("one error, on the broken field: ${errors.map { it.errorDescription }}", 1, errors.size)
        assertTrue(errors.single().textOffset < file.text.indexOf("Mode:"))

        val fields = PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name }
        assertTrue("the fields after the broken one survive: $fields", "Mode" in fields)
        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name }
        assertEquals(listOf("GetTimeStamp", "IsDirectory", "FileExists"), routines)
    }
}
