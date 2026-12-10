package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The expressions and statements of the Blaise dialect (ADR-0005): anonymous routines, lambdas, and a
 * variable declared among the statements of a routine.
 *
 * Every form was put to `blaise --check` (0.16.2, 2026-12-07): `A -> expr`, `(A, B) -> expr`, `() -> expr`,
 * `(A: Int32) -> expr`, a lambda whose body is a block; an anonymous routine with or without parameters
 * and with a local section; `var N: T;` and `var N: T := value;` in a routine's body, in a nested block
 * and as the statement of an `if` — one name, always typed (Blaise refuses `var A, B: T` and `var N := 1`
 * there, and so does the rule). Read in a Blaise project and only there.
 */
class PascalBlaiseExpressionsTest : BasePlatformTestCase() {

    override fun setUp() {
        super.setUp()
        compiler(PascalCompilerKind.BLAISE)
    }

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

    private val program = """
        program anon;
        type
          TCmp = reference to function(A, B: Int64): Int32;
          TProc = reference to procedure;
          TFunc = reference to function(A: Int32): Int32;
          TGet = reference to function: Int32;
        var
          C: TCmp;
          P: TProc;
          F: TFunc;
          G: TGet;
        procedure Run;
        begin
          C := function(A, B: Int64): Int32
            begin
              if A < B then Result := -1 else Result := 1;
            end;
          P := procedure
            var Count: Int32;
            begin
              Count := 1;
              WriteLn(Count);
            end;
          F := X -> X + 1;
          C := (L, R) -> L - R;
          G := () -> 1;
          F := (Typed: Int32) -> Typed + 1;
          F := Blk -> begin Result := Blk; end;
          var Total: Int32 := F(2);
          var Later: Int32;
          Later := Total;
          if Later > 0 then
            var Inner: Int32 := Later;
          begin
            var Nested: Int32 := Total;
            Total := Nested;
          end;
          P();
        end;
        begin
          Run();
        end.
    """.trimIndent()

    fun testTheProgramParsesAndEveryDeclarationIsThere() {
        val file = myFixture.configureByText("anon.pas", program)

        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(listOf("Run"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
        val variables = PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name }
        assertEquals(listOf("C", "P", "F", "G", "Count", "Total", "Later", "Inner", "Nested"), variables)
        val parameters = PsiTreeUtil.findChildrenOfType(file, PascalParameter::class.java).map { it.text }
        assertTrue(parameters.toString(), parameters.containsAll(listOf("X", "L, R", "Typed: Int32", "Blk")))
    }

    private fun resolvedAt(marked: String, replacement: String): String? {
        check(program.contains(marked)) { marked }
        myFixture.configureByText("anon.pas", program.replace(marked, replacement))
        return myFixture.getReferenceAtCaretPositionWithAssertion().resolve()?.text
    }

    fun testAnAnonymousRoutinesParameterAndLocalResolve() {
        assertEquals("A, B: Int64", resolvedAt("if A < B then", "if A < <caret>B then"))
        assertEquals("Count: Int32;", resolvedAt("WriteLn(Count)", "WriteLn(Co<caret>unt)"))
    }

    fun testALambdasParameterResolves() {
        assertEquals("X", resolvedAt("X -> X + 1", "X -> <caret>X + 1"))
        assertEquals("L, R", resolvedAt("(L, R) -> L - R", "(L, R) -> L - <caret>R"))
        assertEquals("Typed: Int32", resolvedAt("-> Typed + 1", "-> Ty<caret>ped + 1"))
        assertEquals("Blk", resolvedAt("Result := Blk;", "Result := Bl<caret>k;"))
    }

    fun testAVariableDeclaredAmongStatementsResolves() {
        assertEquals("Total: Int32 := F(2)", resolvedAt("Later := Total;", "Later := To<caret>tal;"))
        assertEquals("Nested: Int32 := Total", resolvedAt("Total := Nested;", "Total := Nes<caret>ted;"))
    }

    /** A name declared in a nested block is not visible after it: the scope is the block's. */
    fun testAVariableOfANestedBlockIsNotVisibleOutside() {
        myFixture.configureByText("anon.pas", program.replace("  P();\nend;", "  P();\n  Total := Nes<caret>ted;\nend;"))

        assertNull(myFixture.getReferenceAtCaretPositionWithAssertion().resolve())
    }

    /** Truncated, each of the three: the routine around it and the statements before it survive. */
    fun testAnUnfinishedFormCostsOnlyItself() {
        for (cut in listOf("X -> X + 1;", "(L, R) -> L - R;", ": Int32 := F(2);", "end;\n  F := X ->")) {
            val file = myFixture.configureByText("anon.pas", program.replace(cut, cut.take(4)))
            assertEquals(cut, listOf("Run"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
            val variables = PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name }
            assertTrue("$cut: $variables", variables.containsAll(listOf("C", "P", "F", "G")))
        }
    }

    private val forms = listOf(
        "F := function(A: Int32): Int32 begin Result := A; end;",
        "P := procedure begin end;",
        "F := X -> X + 1;",
        "C := (L, R) -> L - R;",
        "G := () -> 1;",
        "var Total: Int32 := 2;",
        "var Later: Int32;",
    )

    private fun programWith(form: String) =
        "program one;\nvar F, P, C, G: Pointer;\nprocedure Run;\nbegin\n  $form\nend;\nbegin\nend."

    /** The other half of the contract (ADR-0005): in a Free Pascal project each form is a syntax error. */
    fun testInAFreePascalProjectEachOfTheseIsASyntaxError() {
        compiler(PascalCompilerKind.FPC)

        assertTrue(errorsOf(myFixture.configureByText("anon.pas", program)).isNotEmpty())
        for (form in forms) {
            val file = myFixture.configureByText("one.pas", programWith(form))
            assertTrue("accepted as Free Pascal: $form", errorsOf(file).isNotEmpty())
        }
    }

    /** The control: the same single forms parse in a Blaise project. */
    fun testInABlaiseProjectEachOfTheSameFormsParses() {
        for (form in forms) {
            val file = myFixture.configureByText("one.pas", programWith(form))
            assertEquals(form, emptyList<String>(), errorsOf(file))
        }
    }

    /** What Free Pascal means by the same characters is untouched in both dialects: a subtraction, a comparison. */
    fun testMinusAndGreaterAreStillOperators() {
        for (kind in PascalCompilerKind.entries) {
            compiler(kind)
            val file = myFixture.configureByText(
                "ops.pas",
                "program ops;\nvar A, B: Integer; T: Boolean;\nbegin\n  A := A - B;\n  T := A > B;\n  T := (A) > (B);\n  A := -B;\nend.",
            )
            assertEquals(kind.name, emptyList<String>(), errorsOf(file))
        }
    }

    /**
     * A lambda with a local section and with parameters of a generic type, an open array and a default, and
     * `TBox<>.Create()` — the type arguments left to the compiler. `blaise --check` 0.16.2 accepts the fixture.
     */
    private val richer = """
        program lam2;
        type
          TBox<T> = class
            FValue: T;
            constructor Create();
            function Count(): Int32;
          end;
          TMap = reference to function(A: Int32): Int32;
          TSum = reference to function(A: Int32; B: Int32 = 2): Int32;
          TSize = reference to function(A: TBox<Int32>): Int32;
          TLen = reference to function(A: array of Int32): Int32;

        constructor TBox<T>.Create();
        begin
        end;

        function TBox<T>.Count(): Int32;
        begin
          Result := 1;
        end;

        var
          Twice: TMap;
          Sum: TSum;
          Size: TSize;
          Len: TLen;
          Box: TBox<Int32>;
        begin
          Twice := (A: Int32) ->
            var T: Int32;
            const K = 2;
            begin
              T := A * K;
              Result := T;
            end;
          Sum := (A: Int32; B: Int32 = 2) -> A + B;
          Size := (A: TBox<Int32>) -> A.Count();
          Len := (A: array of Int32) -> Length(A);
          Box := TBox<>.Create();
          WriteLn(Twice(2), Sum(1, 2), Size(Box), Box.Count());
        end.
    """.trimIndent()

    fun testALocalSectionInALambdaAndInferredTypeArgumentsParse() {
        val file = myFixture.configureByText("lam2.pas", richer)

        assertEquals(emptyList<String>(), errorsOf(file))
        assertEquals(4, PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalLambdaExpr::class.java).size)
        assertEquals(
            listOf("Twice", "Sum", "Size", "Len", "Box", "T"),
            PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).map { it.name },
        )
    }

    fun testALocalOfALambdaAndAConstructorBehindInferredArgumentsResolve() {
        myFixture.configureByText("lam2.pas", richer.replace("Result := T;", "Result := <caret>T;"))
        val local = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue("local: " + local?.javaClass?.simpleName + " " + local?.text?.take(60), local is PascalVarDecl && local.text.startsWith("T: Int32"))

        myFixture.configureByText("lam3.pas", richer.replace("TBox<>.Create();", "TBox<>.Cre<caret>ate();"))
        val constructor = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue("constructor: " + constructor?.javaClass?.simpleName + " " + constructor?.text?.take(60), constructor is PascalRoutineDecl && constructor.text.startsWith("constructor Create()"))
    }

    /** To fpc `TBox<>` is "Illegal expression" and the arrow does not exist. */
    fun testInAFreePascalProjectInferredTypeArgumentsAreASyntaxError() {
        compiler(PascalCompilerKind.FPC)
        val file = myFixture.configureByText("d.pas", "program d;\nvar B: TObject;\nbegin\n  B := TBox<>.Create();\nend.")

        assertTrue(errorsOf(file).isNotEmpty())
    }

    /** `A <> B` is still a comparison: nothing but a dot or a bracket after the operator makes it anything else. */
    fun testNotEqualIsStillAnOperator() {
        val file = myFixture.configureByText("ne.pas", "program ne;\nvar A, B: Int32;\nbegin\n  if A <> B then WriteLn(A);\n  if A <> (B) then WriteLn(B);\nend.")

        assertEquals(emptyList<String>(), errorsOf(file))
    }

    /** Truncated: the member after the inferred arguments not typed yet. */
    fun testUnfinishedInferredArgumentsCostOnlyTheirStatement() {
        val file = myFixture.configureByText("lam2.pas", richer.replace("Box := TBox<>.Create();", "Box := TBox<>.;"))

        assertTrue(errorsOf(file).isNotEmpty())
        assertEquals(4, PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalLambdaExpr::class.java).size)
    }

    /** The same receiver with its arguments written out — in a Free Pascal project (fpc 3.2.3 compiles the fixture). */
    fun testAMemberBehindWrittenTypeArgumentsResolvesInFreePascalToo() {
        compiler(PascalCompilerKind.FPC)
        myFixture.configureByText("g.pas", """
            program g;
            {${'$'}mode delphi}
            type
              TBox<T> = class
                FValue: T;
                class function Make: TBox<T>;
              end;
            class function TBox<T>.Make: TBox<T>;
            begin
              Result := TBox<T>.Create;
            end;
            var
              B: TBox<Integer>;
            begin
              B := TBox<Integer>.Make;
              B.Free;
            end.
        """.trimIndent().replace("B := TBox<Integer>.Make;", "B := TBox<Integer>.Ma<caret>ke;"))

        val target = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()

        assertTrue(target?.text, target is PascalRoutineDecl && target.text.startsWith("class function Make"))
    }

    /**
     * A lambda's parameter written without a type has the type the closure type gives it — which is what makes
     * `B.Count` resolve. `blaise --check` 0.16.2 accepts the fixture.
     */
    private val inferred = """
        program lt;
        type
          TBox = class
            Count: Int32;
          end;
          TUse = reference to function(B: TBox): Int32;
          TMix = reference to function(N: Int32; S: string): Int32;
        var
          U: TUse;
          M: TMix;

        procedure Run();
        begin
          U := B -> B.Count;
          M := (N, S) -> N + Length(S);
          var Local: TUse := Box -> Box.Count;
        end;

        begin
          Run();
        end.
    """.trimIndent()

    fun testAMemberOfAnUntypedLambdaParameterResolves() {
        myFixture.configureByText("lt.pas", inferred.replace("U := B -> B.Count;", "U := B -> B.Cou<caret>nt;"))
        val assigned = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue(assigned?.text, assigned is com.activemind.intellij.pascal.psi.PascalFieldDecl && assigned.text.startsWith("Count: Int32"))

        myFixture.configureByText("lt2.pas", inferred.replace("Box -> Box.Count;", "Box -> Box.Cou<caret>nt;"))
        val initialised = myFixture.getReferenceAtCaretPositionWithAssertion().resolve()
        assertTrue(initialised?.text, initialised is com.activemind.intellij.pascal.psi.PascalFieldDecl)
    }

    /** `(N, S)` is one element with two names: where the two positions disagree it has no single type, and none is guessed. */
    fun testNamesThatShareAnElementAndNotATypeStayUnknown() {
        val file = myFixture.configureByText("lt.pas", inferred)
        val parameters = PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalLambdaExpr::class.java)
            .flatMap { it.parameterList }

        val types = parameters.map { it.text to com.activemind.intellij.pascal.types.PascalTypeInference.typeOfDeclaration(it).presentableName }
        assertEquals("TBox", types.single { it.first == "B" }.second)
        assertEquals("TBox", types.single { it.first == "Box" }.second)
        assertEquals(com.activemind.intellij.pascal.types.PascalType.Unknown.presentableName, types.single { it.first == "N, S" }.second)
    }
}
