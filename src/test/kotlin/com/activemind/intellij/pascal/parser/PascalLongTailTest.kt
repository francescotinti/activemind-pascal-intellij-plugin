package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalAssignmentOrCall
import com.activemind.intellij.pascal.psi.PascalConstDecl
import com.activemind.intellij.pascal.psi.PascalInitializationSection
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The parser's long tail, as the corpus exposed it after 1.29.0–1.32.0 (ROADMAP, "faces"): string literals
 * joined by juxtaposition (`'a'#13#10'b'`, `#13#10` — `strtxt.inc`, `keyboard.pp`), the `absolute` clause
 * (`generics.hashes.pas`, `datih.inc`), C-style assignment operators `+=` `-=` `*=` `/=` (on by default in
 * `objfpc`), a calling convention after a procedural type (`TProc = procedure(…); cdecl;`, `gdbint.pp`), and a
 * unit whose `implementation` holds a `uses` clause and nothing else before `initialization` (`classes.pp`).
 * The fixture compiles with fpc 3.2.3 (one warning, `Key` uninitialised).
 */
class PascalLongTailTest : BasePlatformTestCase() {

    private val unit = """
        unit tail;
        {${'$'}mode objfpc}{${'$'}H+}
        interface
        type
          TCallback = procedure(Buf: PChar); cdecl;
          TGetter = function: Integer; stdcall;
          TPlain = procedure;
        const
          CRLF = #13#10;
          Greeting = 'Hello'#13#10'World';
          Mixed = #27'['#48'm';
        procedure Work;
        implementation
        uses
          SysUtils;
        procedure Work;
        var
          Key: array[0..3] of Byte;
          Word0: LongWord absolute Key;
          A, B: Integer;
        begin
          A := 1;
          A += 2;
          A -= 1;
          A *= 3;
          B := 10;
          B := B div 2;
          WriteLn(Greeting, A, Word0, Length(CRLF), Mixed);
        end;
        initialization
          Work;
        finalization
        end.
        """.trimIndent()

    private fun errorsOf(file: PsiFile) = PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { "${it.errorDescription} at '${it.text.take(20)}'" }

    fun testTheWholeUnitParsesCleanly() {
        val file = myFixture.configureByText("tail.pas", unit)
        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(listOf("TCallback", "TGetter", "TPlain"), PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).map { it.name })
        assertEquals(listOf("CRLF", "Greeting", "Mixed"), PsiTreeUtil.findChildrenOfType(file, PascalConstDecl::class.java).map { it.name })
        assertTrue(PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name }.containsAll(listOf("Key", "Word0", "A")))
        assertNotNull("the initialization section is a section, not debris", PsiTreeUtil.findChildOfType(file, PascalInitializationSection::class.java))
        val assignments = PsiTreeUtil.findChildrenOfType(file, PascalAssignmentOrCall::class.java).map { it.text }
        assertTrue(assignments.toString(), assignments.containsAll(listOf("A += 2", "A -= 1", "A *= 3")))
    }

    fun testAnImplementationWithOnlyAUsesClauseBeforeInitialization() {
        val file = myFixture.configureByText("u.pas", "unit U;\ninterface\nimplementation\nuses\n  A;\ninitialization\n  X;\nend.")
        assertEquals(emptyList<String>(), errorsOf(file))
    }

    fun testJuxtaposedLiteralsAreOneExpression() {
        val file = myFixture.configureByText("p.pas", "program P;\nconst S = 'a'#13#10'b';\nbegin\n  WriteLn(#27'[0m', S);\nend.")
        assertEquals(emptyList<String>(), errorsOf(file))
    }

    fun testACompoundAssignmentIsAnAssignment() {
        val file = myFixture.configureByText("p.pas", "program P;\nvar A: Integer; R: Double;\nbegin\n  A := 0;\n  A += 1;\n  R := 1;\n  R /= 2;\nend.")
        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(4, PsiTreeUtil.findChildrenOfType(file, PascalAssignmentOrCall::class.java).count { it.text.contains("=") })
    }

    /** A procedural *variable* takes the convention after its `;` too (`cupsdyn.pp`, 424 errors without it). */
    fun testAProceduralVariableWithACallingConvention() {
        val file = myFixture.configureByText("v.pas", "program V;\nvar\n  Hook: procedure(X: Integer); cdecl;\n  Getter: function: Integer; stdcall;\n  Plain: procedure;\nbegin\nend.")
        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(listOf("Hook", "Getter", "Plain"), PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name })
    }

    /** An enumeration may assign values with `:=` as well as `=` (`cupsdyn.pp`: `CUPS_MSG_HTTP_BASE := 200`). */
    fun testAnEnumerationMayAssignValuesWithColonEquals() {
        val file = myFixture.configureByText("e.pas", "program E;\ntype\n  TMsg = (mOk, mBase := 200, mEnd := 505, mMax);\n  TOther = (oA = 1, oB);\nbegin\nend.")
        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(listOf("mOk", "mBase", "mEnd", "mMax", "oA", "oB"), PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalEnumMember::class.java).map { it.name })
    }
}
