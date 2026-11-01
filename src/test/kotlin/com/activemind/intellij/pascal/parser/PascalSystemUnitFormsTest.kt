package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The forms the `System` unit's interface is written with (`rtl/linux/system.pp`, `rtl/inc/systemh.inc`),
 * read for the implicit `System` import of 1.32.0: a global `property` at unit level, a codepage string type
 * (`UTF8String = type AnsiString(CP_UTF8);`), the short string with a length (`string[8]`, long-tail face 2),
 * and the bracketed routine directives `[public, alias: '…']`, `[internproc: …]`. Compiles with fpc 3.2.3.
 */
class PascalSystemUnitFormsTest : BasePlatformTestCase() {

    fun testTheSystemUnitForms() {
        val file = myFixture.configureByText(
            "sysforms.pas",
            """
            unit sysforms;
            {${'$'}mode objfpc}{${'$'}H+}
            interface
            type
              TU = type AnsiString(65001);
              TR = type AnsiString(0);
              TShort = string[8];
            var
              S: string[20];
            function GetX: PChar;
            property CmdLine: PChar read GetX;
            procedure Entry;
            implementation
            function GetX: PChar; begin Result := nil; end;
            procedure Entry; [public, alias: 'FPC_MyEntry'];
            begin
            end;
            end.
            """.trimIndent(),
        )
        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { "${it.errorDescription} at '${it.text.take(20)}'" })
        assertEquals(listOf("TU", "TR", "TShort"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        assertEquals(listOf("S"), PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name })
        assertEquals(listOf("CmdLine"), PsiTreeUtil.findChildrenOfType(file, PascalPropertyDecl::class.java).map { it.name })
        assertEquals(listOf("GetX", "Entry", "GetX", "Entry"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
    }
}
