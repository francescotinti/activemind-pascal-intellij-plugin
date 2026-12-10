package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalPropertyDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The declarations Free Pascal has and Blaise refuses (ADR-0005, point 7): in a Blaise project each is marked
 * where it stands, with one error and nothing lost around it; in a Free Pascal project the same text is the
 * valid declaration it always was.
 *
 * Every row was put to `blaise --check` (0.16.2, 2026-12-10), which refuses it, and — under `{$mode objfpc}`
 * where the form needs it — to fpc 3.2.3, which accepts it. The forms at the end are the neighbours Blaise does
 * accept, and they must stay silent.
 */
class PascalBlaiseRefusalsTest : BasePlatformTestCase() {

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
        PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { it.errorDescription }

    private class Refusal(val message: String, val text: String)

    private val refusals = listOf(
        Refusal("no 'class' members", "program r;\ntype\n  TFoo = class\n    class function Make(): Int32;\n  end;\nclass function TFoo.Make(): Int32;\nbegin\n  Result := 1;\nend;\nbegin\nend."),
        Refusal("no 'class' members", "program r;\ntype\n  TFoo = class\n    class procedure Run();\n  end;\nclass procedure TFoo.Run();\nbegin\nend;\nbegin\nend."),
        Refusal("no 'class' members", "program r;\ntype\n  TFoo = class\n    class constructor Create();\n  end;\nclass constructor TFoo.Create();\nbegin\nend;\nbegin\nend."),
        Refusal("'stdcall' is not supported", "program r;\nprocedure P(); stdcall;\nbegin\nend;\nbegin\nend."),
        Refusal("'safecall' is not supported", "program r;\nprocedure P(); safecall;\nbegin\nend;\nbegin\nend."),
        Refusal("'register' is not supported", "program r;\nprocedure P(); register;\nbegin\nend;\nbegin\nend."),
        Refusal("'pascal' is not supported", "program r;\nprocedure P(); pascal;\nbegin\nend;\nbegin\nend."),
        Refusal("'stdcall' is not supported", "program r;\ntype\n  TP = procedure(); stdcall;\nbegin\nend."),
        Refusal("'export' is not supported", "program r;\nprocedure P(); export;\nbegin\nend;\nbegin\nend."),
        Refusal("'dynamic' is not supported", "program r;\ntype\n  TFoo = class\n    procedure Run(); dynamic;\n  end;\nprocedure TFoo.Run();\nbegin\nend;\nbegin\nend."),
        Refusal("'message' is not supported", "program r;\ntype\n  TFoo = class\n    procedure Run(); message 1;\n  end;\nprocedure TFoo.Run();\nbegin\nend;\nbegin\nend."),
        Refusal("requires a type", "program r;\nprocedure P(var A);\nbegin\nend;\nbegin\nend."),
        Refusal("requires a type", "program r;\nprocedure P(const A);\nbegin\nend;\nbegin\nend."),
        Refusal("'packed array'", "program r;\ntype\n  TA = packed array[0..3] of Int32;\nbegin\nend."),
        Refusal("'packed' may only precede", "program r;\ntype\n  TE = (a, b);\n  TS = packed set of TE;\nbegin\nend."),
        Refusal("no 'class abstract'", "program r;\ntype\n  TFoo = class abstract\n    A: Int32;\n  end;\nbegin\nend."),
        Refusal("no 'class sealed'", "program r;\ntype\n  TFoo = class sealed\n    A: Int32;\n  end;\nbegin\nend."),
        Refusal("'read' and 'write' only", "program r;\ntype\n  TFoo = class\n    function Get(I: Int32): Int32;\n    property X: Int32 index 1 read Get;\n  end;\nfunction TFoo.Get(I: Int32): Int32;\nbegin\n  Result := I;\nend;\nbegin\nend."),
        Refusal("'read' and 'write' only", "program r;\ntype\n  TFoo = class\n    FX: Int32;\n    property X: Int32 read FX stored False;\n  end;\n\nbegin\nend."),
        Refusal("'read' and 'write' only", "program r;\ntype\n  TFoo = class\n    FX: Int32;\n    property X: Int32 read FX default 1;\n  end;\n\nbegin\nend."),
        Refusal("'read' and 'write' only", "program r;\ntype\n  IA = interface\n  end;\n  TFoo = class(TObject, IA)\n    FA: IA;\n    property A: IA read FA implements IA;\n  end;\nbegin\nend."),
    )

    private val accepted = listOf(
        "program r;\nprocedure P(); cdecl;\nbegin\nend;\nbegin\nend.",
        "program r;\ntype\n  TR = packed record\n    A: Int32;\n  end;\nbegin\nend.",
        "program r;\nprocedure P(A: Int32); overload;\nbegin\nend;\nprocedure P(A: string); overload;\nbegin\nend;\nbegin\nend.",
        "program r;\nprocedure P(); inline;\nbegin\nend;\nbegin\nend.",
        "program r;\ntype\n  TFoo = class\n    procedure Run;\n  end;\nprocedure TFoo.Run;\nbegin\nend;\nbegin\nend.",
        "program r;\ntype\n  TFoo = class\n    procedure Run(); reintroduce;\n  end;\nprocedure TFoo.Run();\nbegin\nend;\nbegin\nend.",
        "program r;\ntype\n  TP = procedure();\nbegin\nend.",
        "program r;\ntype\n  TFoo = class\n  strict private\n    A: Int32;\n  strict protected\n    B: Int32;\n  end;\n\nbegin\nend.",
        "program r;\ntype\n  TF = reference to function(A, B: Int32): Int32;\nvar\n  F: TF;\nbegin\n  F := (A, B) -> A + B;\nend.",
    )

    fun testInABlaiseProjectEachFormIsMarkedWithItsReason() {
        for ((index, refusal) in refusals.withIndex()) {
            val errors = errorsOf(myFixture.configureByText("r$index.pas", refusal.text))

            assertTrue("${refusal.text}\n-> $errors", errors.isNotEmpty() && errors.all { refusal.message in it })
        }
    }

    fun testInAFreePascalProjectNoneOfThemIsAnError() {
        compiler(PascalCompilerKind.FPC)

        for ((index, refusal) in refusals.withIndex()) {
            assertEquals(refusal.text, emptyList<String>(), errorsOf(myFixture.configureByText("r$index.pas", refusal.text)))
        }
    }

    fun testWhatBlaiseAcceptsStaysSilent() {
        for ((index, text) in accepted.withIndex()) {
            assertEquals(text, emptyList<String>(), errorsOf(myFixture.configureByText("a$index.pas", text)))
        }
    }

    /** The mark costs nothing else: the routine and the property are still declarations, with their names. */
    fun testARefusedMemberIsStillRead() {
        val file = myFixture.configureByText(
            "m.pas",
            "program m;\ntype\n  TFoo = class\n    FX: Int32;\n    class function Make(): Int32;\n" +
                "    property X: Int32 read FX stored False;\n    procedure After();\n  end;\nbegin\nend.",
        )

        assertEquals(listOf("Make", "After"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
        assertEquals(listOf("X"), PsiTreeUtil.findChildrenOfType(file, PascalPropertyDecl::class.java).map { it.name })
        assertEquals(2, errorsOf(file).size)
    }

    /** Truncated: a parameter still being typed is not judged for its missing type before the list is closed. */
    fun testAnUnfinishedParameterListKeepsTheRoutine() {
        val file = myFixture.configureByText("t.pas", "program t;\nprocedure P(var A\nbegin\nend.")

        assertTrue(errorsOf(file).isNotEmpty())
    }
}
