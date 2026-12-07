package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * What Blaise does not have (ADR-0005, point 7): Free Pascal's forms that Blaise 0.16.2 refuses, each put
 * to `blaise --check` on 2026-12-07. In a Blaise project the editor refuses them too; in a Free Pascal
 * project every one of them parses as it always did — the table is run both ways.
 *
 * Not here, and still read in a Blaise project (declared in ADR-0005): a global `operator`, a call written
 * without `()`, and the things Blaise refuses for their meaning and not their shape.
 */
class PascalBlaiseOmissionsTest : BasePlatformTestCase() {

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

    private fun errorsOf(file: PsiFile): List<String> =
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java)
            .map { "${it.errorDescription} at '${it.text.take(20)}'" }

    private fun inRoutine(statements: String) =
        "program p;\ntype TR = record X: Integer; end;\nvar A: TR; I: Integer;\nprocedure R;\nbegin\n  $statements\nend;\nbegin\nend."

    private fun declaring(declarations: String) = "program p;\n$declarations\nbegin\nend."

    /** name → a whole file in which that form is the only thing Blaise refuses. */
    private val forms: Map<String, String> = linkedMapOf(
        "with" to inRoutine("with A do X := 1;"),
        "goto and label" to "program p;\nprocedure R;\nlabel L1;\nbegin\n  goto L1;\n  L1: WriteLn(1);\nend;\nbegin\nend.",
        "resourcestring" to declaring("resourcestring S = 'x';"),
        "exports" to declaring("procedure R;\nbegin\nend;\nexports R;"),
        "library" to "library p;\nbegin\nend.",
        "constref" to declaring("procedure R(constref A: Integer);\nbegin\nend;"),
        "generic" to declaring("type generic TL<T> = class end;"),
        "specialize" to declaring("type TL<T> = class end;\nvar L: specialize TL<Integer>;"),
        "object type" to declaring("type TOb = object X: Integer; end;"),
        "absolute" to declaring("var A: Integer; B: Integer absolute A;"),
        "file of" to declaring("var F: file of Integer;"),
        "global operator" to declaring("type TV = record X: Integer; end;\noperator + (A, B: TV) R: TV;\nbegin\n  R.X := A.X + B.X;\nend;"),
        "variant record" to declaring("type TR = record case Integer of 0: (A: Integer); 1: (B: Int64); end;"),
        "compound assignment" to inRoutine("I += 1;"),
        "class var" to declaring("type TC = class class var N: Integer; end;"),
        "record helper" to declaring("type TH = record helper for Integer end;"),
        "class helper" to declaring("type TC = class end; TH = class helper for TC end;"),
        "short string" to declaring("var S: string[8];"),
        "bare inherited" to declaring("type TC = class procedure M; end;\nprocedure TC.M;\nbegin\n  inherited;\nend;"),
        "interface GUID" to declaring("type II = interface ['{00000000-0000-0000-0000-000000000001}'] procedure M; end;"),
        "program parameters" to "program p(input, output);\nbegin\nend.",
        "uses in" to "program p;\nuses SysUtils in 'sysutils.pas';\nbegin\nend.",
        "dispinterface" to declaring("type TD = dispinterface end;").replace("dispinterface end", "dispinterface\n end"),
        "escaped identifier" to declaring("var &begin: Integer;"),
    )

    /** `dispinterface` is the one form the Free Pascal grammar never read; it is in the table for Blaise only. */
    private val neverReadInFreePascal = setOf("dispinterface")

    fun testInAFreePascalProjectEachFormParsesAsItAlwaysDid() {
        compiler(PascalCompilerKind.FPC)

        for ((name, text) in forms.filterKeys { it !in neverReadInFreePascal }) {
            assertEquals(name, emptyList<String>(), errorsOf(myFixture.configureByText("p.pas", text)))
        }
    }

    fun testInABlaiseProjectEachFormIsASyntaxError() {
        compiler(PascalCompilerKind.BLAISE)

        for ((name, text) in forms) {
            assertTrue("read in a Blaise project: $name", errorsOf(myFixture.configureByText("p.pas", text)).isNotEmpty())
        }
    }

    /** The words Blaise does not reserve are names there — `Exports: TDictionary<…>` in its own linker. */
    fun testInABlaiseProjectTheUnreservedWordsAreNames() {
        compiler(PascalCompilerKind.BLAISE)

        val words = listOf("with", "goto", "label", "generic", "specialize", "resourcestring", "exports", "library", "constref", "package")
        val text = "program p;\nprocedure R;\nvar\n" + words.joinToString("") { "  $it: Int32;\n" } +
            "begin\n" + words.joinToString("") { "  $it := 1;\n" } + "end;\nbegin\nend."
        val file = myFixture.configureByText("p.pas", text)

        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(words, PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name })
    }

    // ---------------------------------------------------------------- a call needs its parentheses

    private fun callProgram(statement: String) =
        "program p;\ntype TC = class procedure M; virtual; end;\n  TD = class(TC) procedure M; override; procedure N; end;\n" +
            "procedure TC.M;\nbegin\nend;\nprocedure TD.N;\nbegin\nend;\nprocedure TD.M;\nvar O: TD; I: Integer;\nbegin\n" +
            "  $statement\nend;\nbegin\nend."

    /** Each statement was put to `blaise --check`: "Bare reference to '…' requires () for a call". */
    private val bareCalls = listOf("N;", "O.N;", "WriteLn;", "Halt;", "inherited M;", "if I = 1 then N else N();", "repeat N until I = 1;")

    /** …and each of these passes it. */
    private val properStatements = listOf(
        "N();", "O.N();", "WriteLn();", "inherited M();", "Exit;", "I := 1;",
        "while I < 3 do begin I := I + 1; if I = 2 then Break; if I = 1 then Continue; end;",
    )

    fun testInABlaiseProjectACallWithoutParenthesesIsAnError() {
        compiler(PascalCompilerKind.BLAISE)

        for (statement in bareCalls) {
            val errors = errorsOf(myFixture.configureByText("p.pas", callProgram(statement)))
            assertEquals(statement, listOf("Blaise requires () for a call"), errors.map { it.substringBefore(" at '") })
        }
        for (statement in properStatements) {
            assertEquals(statement, emptyList<String>(), errorsOf(myFixture.configureByText("p.pas", callProgram(statement))))
        }
    }

    fun testInAFreePascalProjectBothSpellingsAreCalls() {
        compiler(PascalCompilerKind.FPC)

        for (statement in bareCalls + properStatements) {
            assertEquals(statement, emptyList<String>(), errorsOf(myFixture.configureByText("p.pas", callProgram(statement))))
        }
    }

    /** A statement still being typed is not judged: no second error on top of the parser's own. */
    fun testInABlaiseProjectAnUnfinishedStatementIsNotBlamedForItsParentheses() {
        compiler(PascalCompilerKind.BLAISE)

        val errors = errorsOf(myFixture.configureByText("p.pas", callProgram("O.")))

        assertTrue(errors.toString(), errors.isNotEmpty() && errors.none { it.startsWith("Blaise requires") })
    }

    /** `class operator` is the form Blaise has (its fixture passes `blaise --check`): it must survive the guard. */
    fun testInABlaiseProjectAClassOperatorIsStillRead() {
        compiler(PascalCompilerKind.BLAISE)

        val file = myFixture.configureByText(
            "p.pas",
            "program p;\ntype TV = record X: Int32; class operator Add(A, B: TV): TV; end;\n" +
                "class operator TV.Add(A, B: TV): TV;\nbegin\n  Result.X := A.X + B.X;\nend;\nbegin\nend.",
        )

        assertEquals(emptyList<String>(), errorsOf(file))
    }

    /** And in Free Pascal the same words are reserved, as ever: the same text does not parse. */
    fun testInAFreePascalProjectTheSameWordsAreReserved() {
        compiler(PascalCompilerKind.FPC)

        for (word in listOf("with", "goto", "label", "resourcestring", "exports", "library")) {
            val file = myFixture.configureByText("p.pas", "program p;\nvar $word: Integer;\nbegin\nend.")
            assertTrue(word, errorsOf(file).isNotEmpty())
        }
    }
}
