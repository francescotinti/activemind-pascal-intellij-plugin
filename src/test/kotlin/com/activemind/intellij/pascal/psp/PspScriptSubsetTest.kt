package com.activemind.intellij.pascal.psp

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The editor agrees with the compiler of a page, which is Pascal Script (ADR-0005). Both tables are the
 * measurement of 2026-12-07: each page was served by the real server (`pspd --dev`, Pascal Script 20c4c18);
 * the first half compiled and printed, the second answered "errore di compilazione" (or, for the empty
 * expression, "errore di traduzione"). A declaration part and a statement part per row, as the probe had.
 */
class PspScriptSubsetTest : BasePlatformTestCase() {

    private fun page(declarations: String, statements: String): String =
        (if (declarations.isEmpty()) "" else "<%! $declarations %>") + "<% $statements %>OK"

    private fun errorsOf(name: String, text: String): List<String> {
        myFixture.configureByText("$name.psp", text)
        return myFixture.doHighlighting(HighlightSeverity.ERROR).map { it.description.orEmpty() }
    }

    private val accepted = listOf(
        "record" to ("type T = record A: Integer; end; var R: T;" to "R.A := 1;"),
        "enum" to ("type E = (a, b); var X: E;" to "X := a;"),
        "set" to ("type E = (a, b); S = set of E; var X: S;" to "X := [a];"),
        "in" to ("var C: Char;" to "if C in ['a','b'] then ;"),
        "array" to ("var A: array[0..3] of Integer;" to "A[0] := 1;"),
        "dynarray" to ("var A: array of Integer;" to "SetLength(A, 2);"),
        "with" to ("type T = record A: Integer; end; var R: T;" to "with R do A := 1;"),
        "goto" to ("label L; var I: Integer;" to "goto L; L: I := 1;"),
        "try_except" to ("" to "try except end;"),
        "try_finally" to ("" to "try finally end;"),
        "case" to ("var I: Integer;" to "case I of 1: ; 2..3: ; else end;"),
        "repeat" to ("var I: Integer;" to "repeat I := 1; until True;"),
        "downto" to ("var I: Integer;" to "for I := 3 downto 1 do ;"),
        "result" to ("function F: Integer; begin Result := 1; end;" to ""),
        "forward" to ("procedure P; forward; procedure P; begin end;" to ""),
        "params" to ("procedure P(out A: Integer; var B: Integer; const C: string; D: array of Integer); begin A := 1; end;" to ""),
        "const" to ("const C = 1;" to ""),
        "proctype" to ("type TP = procedure(A: Integer);" to ""),
        "operators" to ("var I: Integer;" to "I := (1 shl 2) xor 3 and not 1 or 4 mod 3 div 1;"),
        "literals" to ("var S: string; I: Integer; D: Double;" to "S := #65 + 'a'#13#10; I := \$FF; D := 1.5e3;"),
        "at_proc" to ("procedure P; begin end; var X: procedure;" to "X := @P;"),
        "break" to ("" to "while True do begin Break; Continue; end;"),
    )

    private val refused = listOf(
        "class" to ("type T = class A: Integer; end;" to ""),
        "interface" to ("type I = interface procedure P; end;" to ""),
        "object" to ("type T = object A: Integer; end;" to ""),
        "class_of" to ("type T = class of TObject;" to ""),
        "subrange" to ("type T = 1..5; var X: T;" to "X := 2;"),
        "pointer" to ("type P = ^Integer; var X: P;" to "X := nil;"),
        "on_e" to ("" to "try except on E: Exception do ; end;"),
        "raise" to ("" to "raise Exception.Create('x');"),
        "forin" to ("var A: array of Integer; X: Integer;" to "for X in A do ;"),
        "pluseq" to ("var I: Integer;" to "I += 1;"),
        "nested" to ("procedure P; procedure Q; begin end; begin Q; end;" to ""),
        "defparam" to ("procedure P(A: Integer = 1); begin end;" to ""),
        "overload" to ("procedure P(A: Integer); overload; begin end;" to ""),
        "inline" to ("procedure P; inline; begin end;" to ""),
        "cdecl" to ("procedure P; cdecl; begin end;" to ""),
        "typedconst" to ("const C: Integer = 1;" to ""),
        "generic" to ("type T = specialize TList<Integer>;" to ""),
        "methodptr" to ("type TP = procedure of object;" to ""),
        "string_n" to ("var S: string[10];" to ""),
        "variantrec" to ("type T = record case Boolean of True: (A: Integer); False: (B: Byte); end;" to ""),
        "absolute" to ("var I: Integer; B: Byte absolute I;" to ""),
        "resourcestring" to ("resourcestring S = 'x';" to ""),
        "threadvar" to ("threadvar I: Integer;" to ""),
        "uses" to ("uses SysUtils;" to ""),
        "inherited" to ("" to "inherited;"),
        "packed" to ("type T = packed record A: Byte; end;" to ""),
        "file" to ("var F: file of Integer;" to ""),
        "multidim" to ("var A: array[0..1, 0..1] of Integer;" to ""),
        "record_method" to ("type T = record procedure P; end;" to ""),
        "type_alias" to ("type U = type Integer;" to ""),
    )

    fun testWhatPascalScriptCompiledIsCleanHere() {
        val wrong = accepted.mapNotNull { (name, parts) ->
            errorsOf(name, page(parts.first, parts.second)).takeIf { it.isNotEmpty() }?.let { "$name: $it" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    fun testWhatPascalScriptRefusedIsAnErrorHere() {
        val silent = refused.filter { (name, parts) -> errorsOf(name, page(parts.first, parts.second)).isEmpty() }.map { it.first }
        assertEquals(emptyList<String>(), silent)
    }

    fun testTheErrorNamesTheForm() {
        assertEquals(
            listOf("Pascal Script does not accept class, interface and object types"),
            errorsOf("c", "<%! type T = class end; %>"),
        )
    }

    fun testAnEmptyExpressionBlockIsRefusedAsTheTranslatorRefusesIt() {
        assertEquals(listOf("Pascal Script does not accept an empty <%= %>"), errorsOf("e", "<p><%= %></p>"))
        assertEquals(emptyList<String>(), errorsOf("f", "<p><%= 1 %></p>"))
    }

    /** The same forms in a unit are Free Pascal's business: nothing of this reaches a `.pas` file. */
    fun testAUnitIsNotJudgedByPascalScript() {
        myFixture.configureByText("U.pas", "unit U;\ninterface\ntype T = class A: Integer; end; P = ^Integer;\nimplementation\nend.")
        assertEquals(emptyList<String>(), myFixture.doHighlighting(HighlightSeverity.ERROR).map { it.description })
    }
}
