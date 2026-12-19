package com.activemind.intellij.pascal.psp

import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The editor agrees with the compiler of a page, which is the server's page interpreter (ADR-0005; until
 * 1.51.0 it was Pascal Script). Both tables are the measurement of 2026-12-19: each page was served by the
 * real server (`pspd --dev`, server 13c99c6, built with Blaise); the first half answered 200, the second
 * "errore di compilazione" (or, for the empty expression, "errore di traduzione"). A declaration part and a
 * statement part per row, as the probe had; the rows are generated from the probe's own table.
 *
 * Measured as refused and absent from the second table, because the tree alone does not show them and the
 * editor stays silent: `T(O)` as a conversion, two routines of one name, `class(TObject)`, `&begin`, a
 * record constant, and `{\$IFDEF}` (a comment to the interpreter).
 */
class PspScriptSubsetTest : BasePlatformTestCase() {

    private fun page(declarations: String, statements: String): String =
        (if (declarations.isEmpty()) "" else "<%! $declarations %>") + "<% $statements %>OK"

    private fun errorsOf(name: String, text: String): List<String> {
        myFixture.configureByText("$name.psp", text)
        return myFixture.doHighlighting(HighlightSeverity.ERROR).map { it.description.orEmpty() }
    }

    private val accepted = listOf(
        "base" to ("var I: Integer;" to "I := 1;"),
        "record" to ("type T = record A: Integer; end; var R: T;" to "R.A := 1;"),
        "dynarray" to ("var A: array of Integer;" to "SetLength(A, 2); A[0] := 1;"),
        "try_except" to ("" to "try except end;"),
        "try_finally" to ("" to "try finally end;"),
        "case" to ("var I: Integer;" to "case I of 1: ; 2..3: ; else end;"),
        "case_noelse" to ("var I: Integer;" to "I := 1; case I of 1: I := 2; 2, 3: I := 4; end;"),
        "repeat" to ("var I: Integer;" to "repeat I := 1; until True;"),
        "while" to ("" to "while False do ;"),
        "downto" to ("var I: Integer;" to "for I := 3 downto 1 do ;"),
        "exit" to ("procedure P; begin Exit; end;" to ""),
        "result" to ("function F: Integer; begin Result := 1; end;" to ""),
        "fname_result" to ("function F: Integer; begin F := 1; end;" to ""),
        "forward" to ("procedure P; forward; procedure P; begin end;" to ""),
        "outparam" to ("procedure P(out A: Integer); begin A := 1; end;" to ""),
        "varparam" to ("procedure P(var A: Integer); begin A := 1; end;" to ""),
        "constparam" to ("procedure P(const A: string); begin end;" to ""),
        "openarray" to ("procedure P(A: array of Integer); begin end;" to ""),
        "const" to ("const C = 1;" to ""),
        "typedconst" to ("const C: Integer = 1;" to ""),
        "localvar" to ("procedure P; var I: Integer; begin I := 1; end;" to ""),
        "operators" to ("var I: Integer;" to "I := (1 shl 2) xor 3 and not 1 or 4 mod 3 div 1;"),
        "charcode" to ("var S: string;" to "S := #65 + 'a'#13#10;"),
        "hex" to ("var I: Integer;" to "I := \$FF;"),
        "real" to ("var D: Double;" to "D := 1.5e3;"),
        "comment_slash" to ("" to "// c\n"),
        "comment_paren" to ("" to "(* c *)"),
        "comment_brace" to ("" to "{ c }"),
        "arrarr" to ("var A: array of array of Integer;" to "SetLength(A, 2);"),
        "if_else" to ("" to "if True then begin end else if False then ;"),
        "break" to ("" to "while True do begin Break; Continue; end;"),
        "type_name" to ("type U = Integer; var X: U;" to "X := 1;"),
        "str_index" to ("var S: string; C: Char;" to "S := 'ab'; C := S[1];"),
        "multivar" to ("var A, B: Integer;" to "A := 1; B := 2;"),
        "nested_begin" to ("" to "begin begin end; end;"),
        "strconst" to ("const S = 'x'; R = 1.5; B = True;" to ""),
        "shortcirc" to ("var B: Boolean;" to "B := True and False or not True;"),
        "cmp" to ("var B: Boolean;" to "B := (1 < 2) and (1 <= 2) and (1 <> 2) and ('a' = 'a');"),
        "unaryminus" to ("var I: Integer;" to "I := -1 + +2;"),
        "slash" to ("var D: Double;" to "D := 1 / 2;"),
        "rec_in_rec" to ("type A = record X: Integer; end; B = record Y: A; end; var R: B;" to "R.Y.X := 1;"),
        "class" to ("type T = class A: Integer; end; var O: T;" to "O := T.Create; O.A := 1;"),
        "class_method" to ("type T = class A: Integer; procedure P; function F: Integer; end; procedure T.P; begin A := 1; Self.A := 2; end; function T.F: Integer; begin Result := A; end; var O: T;" to "O := T.Create; O.P; O.A := O.F;"),
        "class_ctor" to ("type T = class A: Integer; constructor Create(X: Integer); end; constructor T.Create(X: Integer); begin A := X; end; var O: T;" to "O := T.Create(1);"),
        "class_inherit" to ("type B = class procedure P; virtual; procedure Q; virtual; abstract; end; T = class(B) procedure P; override; procedure Q; override; end; procedure B.P; begin end; procedure T.P; begin inherited; inherited P; end; procedure T.Q; begin end; var O: B;" to "O := T.Create; O.P; if O is T then O.Q;"),
        "class_vis" to ("type T = class private A: Integer; protected B: Integer; public C: Integer; end; var O: T;" to "O := T.Create; O.C := 1;"),
        "class_strict" to ("type T = class strict private A: Integer; end;" to ""),
        "class_published" to ("type T = class published A: Integer; end;" to ""),
        "class_prop" to ("type T = class private FA: Integer; procedure SetA(V: Integer); public property A: Integer read FA write SetA; end; procedure T.SetA(V: Integer); begin FA := V; end; var O: T;" to "O := T.Create; O.A := 1;"),
        "class_fwd" to ("type B = class; A = class X: B; end; B = class Y: A; end;" to ""),
        "class_nil" to ("type T = class end; var O: T;" to "O := nil; if O = nil then ; if O <> nil then ;"),
        "class_free" to ("type T = class end; var O: T;" to "O := T.Create; O.Free;"),
        "class_inh_fn" to ("type B = class function F: Integer; virtual; end; T = class(B) function F: Integer; override; end; function B.F: Integer; begin Result := 1; end; function T.F: Integer; begin Result := inherited F + 1; end;" to ""),
        "class_ctor_inh" to ("type B = class constructor Create; end; T = class(B) constructor Create; end; constructor B.Create; begin end; constructor T.Create; begin inherited Create; end;" to ""),
        "class_prop_ro" to ("type T = class FA: Integer; property A: Integer read FA; end;" to ""),
        "class_virtual_only" to ("type T = class procedure P; virtual; end; procedure T.P; begin end;" to ""),
        "date1" to ("var D: TDate; M: TDateTime;" to "M := LocalNow(SystemOffset()); D := M.Date; D.Day := 1; Write(D.ToString()); Write(D.ToString); Write(IntToStr(D.Year));"),
        "date_fmt" to ("var D: TDate;" to "D := MakeDate(2026, 12, 19); Write(FormatDateTime('dd/mm/yyyy', D));"),
        "strictprot" to ("type T = class strict protected A: Integer; end;" to ""),
    )

    private val refused = listOf(
        "enum" to ("type E = (a, b); var X: E;" to "X := a;"),
        "set" to ("type E = (a, b); S = set of E; var X: S;" to "X := [a];"),
        "in" to ("var C: Char;" to "if C in ['a','b'] then ;"),
        "subrange" to ("type T = 1..5; var X: T;" to "X := 2;"),
        "array" to ("var A: array[0..3] of Integer;" to "A[0] := 1;"),
        "pointer" to ("type P = ^Integer; var X: P;" to "X := nil;"),
        "with" to ("type T = record A: Integer; end; var R: T;" to "with R do A := 1;"),
        "goto" to ("label L; var I: Integer;" to "goto L; L: I := 1;"),
        "on_e" to ("" to "try except on E: Exception do ; end;"),
        "raise" to ("" to "raise Exception.Create('x');"),
        "forin" to ("var A: array of Integer; X: Integer;" to "for X in A do ;"),
        "pluseq" to ("var I: Integer;" to "I += 1;"),
        "exitval" to ("function F: Integer; begin Exit(1); end;" to ""),
        "nested" to ("procedure P; procedure Q; begin end; begin Q; end;" to ""),
        "defparam" to ("procedure P(A: Integer = 1); begin end;" to ""),
        "overload" to ("procedure P(A: Integer); overload; begin end;" to ""),
        "localconst" to ("procedure P; const C = 1; begin end;" to ""),
        "generic" to ("type T = specialize TList<Integer>;" to ""),
        "proctype" to ("type TP = procedure(A: Integer);" to ""),
        "methodptr" to ("type TP = procedure of object;" to ""),
        "string_n" to ("var S: string[10];" to ""),
        "variantrec" to ("type T = record case Boolean of True: (A: Integer); False: (B: Byte); end;" to ""),
        "absolute" to ("var I: Integer; B: Byte absolute I;" to ""),
        "resourcestring" to ("resourcestring S = 'x';" to ""),
        "threadvar" to ("threadvar I: Integer;" to ""),
        "uses" to ("uses SysUtils;" to ""),
        "inherited_bare" to ("" to "inherited;"),
        "asm" to ("procedure P; asm end;" to ""),
        "inline" to ("procedure P; inline; begin end;" to ""),
        "cdecl" to ("procedure P; cdecl; begin end;" to ""),
        "var_in_code" to ("" to "var I: Integer;"),
        "packed" to ("type T = packed record A: Byte; end;" to ""),
        "class_of" to ("type T = class of TObject;" to ""),
        "file" to ("var F: file of Integer;" to ""),
        "operator" to ("operator + (A, B: string) R: string; begin end;" to ""),
        "multidim" to ("var A: array[0..1, 0..1] of Integer;" to ""),
        "record_method" to ("type T = record procedure P; end;" to ""),
        "type_alias" to ("type U = type Integer;" to ""),
        "at_proc" to ("procedure P; begin end; var X: procedure;" to "X := @P;"),
        "interface" to ("type I = interface procedure P; end;" to ""),
        "object" to ("type T = object A: Integer; end;" to ""),
        "initvar" to ("var I: Integer = 1;" to ""),
        "class_classmethod" to ("type T = class class procedure P; end; class procedure T.P; begin end;" to ""),
        "class_dtor" to ("type T = class destructor Destroy; end; destructor T.Destroy; begin end;" to ""),
        "class_as" to ("type B = class end; T = class(B) end; var O: B; X: T;" to "O := T.Create; X := O as T;"),
        "class_indexprop" to ("type T = class function G(I: Integer): Integer; property P[I: Integer]: Integer read G; end; function T.G(I: Integer): Integer; begin Result := I; end;" to ""),
        "class_defprop" to ("type T = class function G(I: Integer): Integer; property P[I: Integer]: Integer read G; default; end; function T.G(I: Integer): Integer; begin Result := I; end;" to ""),
        "class_overload" to ("type T = class procedure P(A: Integer); overload; procedure P(A: string); overload; end; procedure T.P(A: Integer); begin end; procedure T.P(A: string); begin end;" to ""),
        "class_reintroduce" to ("type B = class procedure P; end; T = class(B) procedure P; reintroduce; end; procedure B.P; begin end; procedure T.P; begin end;" to ""),
        "class_classvar" to ("type T = class class var N: Integer; end;" to ""),
        "class_const" to ("type T = class const N = 1; end;" to ""),
        "class_static" to ("type T = class procedure P; static; end;" to ""),
        "class_abstract_class" to ("type T = class abstract end;" to ""),
        "class_sealed" to ("type T = class sealed end;" to ""),
        "class_helper" to ("type T = class end; H = class helper for T end;" to ""),
        "class_dynamic" to ("type T = class procedure P; dynamic; end; procedure T.P; begin end;" to ""),
        "d_proc" to ("" to "procedure P; begin end;"),
        "d_const" to ("" to "const C = 1;"),
        "d_type" to ("" to "type T = Integer;"),
        "d_func" to ("" to "function F: Integer; begin Result := 1; end;"),
        "setctor" to ("var A: array of Integer;" to "A := [1, 2];"),
    )

    fun testWhatTheServerCompiledIsCleanHere() {
        val wrong = accepted.mapNotNull { (name, parts) ->
            errorsOf(name, page(parts.first, parts.second)).takeIf { it.isNotEmpty() }?.let { "$name: $it" }
        }
        assertEquals(emptyList<String>(), wrong)
    }

    fun testWhatTheServerRefusedIsAnErrorHere() {
        val silent = refused.filter { (name, parts) -> errorsOf(name, page(parts.first, parts.second)).isEmpty() }.map { it.first }
        assertEquals(emptyList<String>(), silent)
    }

    fun testTheErrorNamesTheForm() {
        assertEquals(
            listOf("A Pascal Server Page does not accept 'with'"),
            errorsOf("w", "<%! type T = record A: Integer; end; var R: T; %><% with R do A := 1; %>"),
        )
        assertEquals(
            listOf("A Pascal Server Page does not accept arrays of a fixed length (use 'array of' and SetLength)"),
            errorsOf("a", "<%! var A: array[0..3] of Integer; %>"),
        )
    }

    /** What Pascal Script refused and the interpreter compiles: a class, with the members the manual lists. */
    fun testAClassIsNoLongerAnError() {
        assertEquals(
            emptyList<String>(),
            errorsOf(
                "c",
                "<%! type TBase = class procedure Scrivi; virtual; abstract; end; " +
                    "TCampo = class(TBase) private FNome: string; public constructor Create(const Nome: string); " +
                    "procedure Scrivi; override; property Nome: string read FNome; end; " +
                    "constructor TCampo.Create(const Nome: string); begin FNome := Nome; end; " +
                    "procedure TCampo.Scrivi; begin Write(FNome); end; %>" +
                    "<% TCampo.Create('x').Scrivi; %>",
            ),
        )
    }

    fun testAnEmptyExpressionBlockIsRefusedAsTheTranslatorRefusesIt() {
        assertEquals(listOf("A Pascal Server Page does not accept an empty <%= %>"), errorsOf("e", "<p><%= %></p>"))
        assertEquals(emptyList<String>(), errorsOf("f", "<p><%= 1 %></p>"))
    }

    /** The same forms in a unit are Free Pascal's business: nothing of this reaches a `.pas` file. */
    fun testAUnitIsNotJudgedByThePageInterpreter() {
        myFixture.configureByText("U.pas", "unit U;\ninterface\ntype E = (a, b); S = set of E; P = ^Integer;\nvar A: array[0..3] of Integer;\nimplementation\nend.")
        assertEquals(emptyList<String>(), myFixture.doHighlighting(HighlightSeverity.ERROR).map { it.description })
    }
}
