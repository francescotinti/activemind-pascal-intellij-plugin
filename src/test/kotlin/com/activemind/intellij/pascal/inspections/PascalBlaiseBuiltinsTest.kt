package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.resolve.BlaiseBuiltins
import com.activemind.intellij.pascal.resolve.PascalBuiltins
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The names a compiler provides by itself are that compiler's (ADR-0005): `Int32` and `IntToStr` without a
 * `uses` under Blaise, `Integer` under Free Pascal — and each is unknown to the other, as the compilers say
 * (`blaise --check` 0.16.2: "Unknown type 'Integer'"; fpc 3.2.3: "Identifier not found IntToStr").
 */
class PascalBlaiseBuiltinsTest : BasePlatformTestCase() {

    override fun tearDown() {
        try {
            compiler(PascalCompilerKind.FPC)
        } finally {
            super.tearDown()
        }
    }

    private fun compiler(kind: PascalCompilerKind) {
        PascalToolchainSettings.getInstance(project).state.compilerKind = kind.name
        PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    private fun check(text: String) {
        myFixture.enableInspections(PascalUnresolvedReferenceInspection())
        myFixture.configureByText("Test.pas", text)
        myFixture.checkHighlighting()
    }

    fun testInABlaiseProjectBlaisesOwnNamesAreNotReported() {
        compiler(PascalCompilerKind.BLAISE)
        check(
            """
            program P;
            var
              Count: Int32;
              Ratio: Float64;
              Small: UInt8;
              Text: string;
            begin
              Count := Length(Text);
              Text := IntToStr(Count) + LineEnding;
              Ratio := Sqrt(Ratio);
              Small := 1;
              WriteLn(Text);
            end.
            """.trimIndent()
        )
    }

    fun testInABlaiseProjectFreePascalsNamesAreUnknown() {
        compiler(PascalCompilerKind.BLAISE)
        check(
            """
            program P;
            var
              Count: <error descr="Cannot resolve 'Integer'">Integer</error>;
              Ratio: <error descr="Cannot resolve 'Double'">Double</error>;
            begin
              Count := <error descr="Cannot resolve 'MaxLongInt'">MaxLongInt</error>;
            end.
            """.trimIndent()
        )
    }

    fun testInAFreePascalProjectBlaisesNamesAreUnknown() {
        compiler(PascalCompilerKind.FPC)
        check(
            """
            program P;
            var
              Count: <error descr="Cannot resolve 'Int32'">Int32</error>;
              Text: string;
            begin
              Text := <error descr="Cannot resolve 'IntToStr'">IntToStr</error>(1);
            end.
            """.trimIndent()
        )
    }

    fun testCompletionOffersTheNamesOfTheProjectsCompiler() {
        val text = "program P;\nvar\n  Count: Int<caret>\nbegin\nend."

        compiler(PascalCompilerKind.BLAISE)
        myFixture.configureByText("Test.pas", text)
        val underBlaise = myFixture.completeBasic().orEmpty().map { it.lookupString }
        assertTrue(underBlaise.toString(), underBlaise.containsAll(listOf("Int32", "Int64", "IntToStr")))
        assertFalse(underBlaise.toString(), "Integer" in underBlaise)

        compiler(PascalCompilerKind.FPC)
        myFixture.configureByText("Test.pas", text)
        val underFreePascal = myFixture.completeBasic().orEmpty().map { it.lookupString }
        assertTrue(underFreePascal.toString(), "Integer" in underFreePascal)
        assertFalse(underFreePascal.toString(), "Int32" in underFreePascal)
    }

    /** The two lists are different lists: neither is the other plus something. */
    fun testTheTwoTablesDisagreeWhereTheCompilersDo() {
        listOf("Int", "Int32", "UInt64", "Float64", "IntToStr", "Format", "LineEnding")
            .forEach { assertTrue(it, BlaiseBuiltins.isBuiltin(it)); assertFalse(it, PascalBuiltins.isBuiltin(it) && it != "Int") }
        listOf("Integer", "Cardinal", "Char", "Double", "ReadLn", "Sqr", "Odd", "Assert", "MaxLongInt", "Pi")
            .forEach { assertFalse(it, BlaiseBuiltins.isBuiltin(it)); assertTrue(it, PascalBuiltins.isBuiltin(it)) }
        assertTrue(BlaiseBuiltins.isBuiltin("WRITELN"))
        assertEquals("WriteLn", BlaiseBuiltins.presentable("writeln"))
    }

    /**
     * `Supports(Obj, IFoo)` needs no `uses` in Blaise (measured on 0.16.2); `New` and `Dispose` do not exist there
     * ("Undeclared procedure 'New'"), though Free Pascal has them.
     */
    fun testSupportsIsBlaisesOwnAndNewIsNot() {
        compiler(PascalCompilerKind.BLAISE)
        check(
            """
            program P;
            type
              IA = interface
              end;
            var
              O: TObject;
              P: Pointer;
            begin
              if Supports(O, IA) then WriteLn(1);
              <error descr="Cannot resolve 'New'">New</error>(P);
              <error descr="Cannot resolve 'Dispose'">Dispose</error>(P);
            end.
            """.trimIndent()
        )
    }
}
