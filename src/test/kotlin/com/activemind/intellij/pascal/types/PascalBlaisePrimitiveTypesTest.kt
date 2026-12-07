package com.activemind.intellij.pascal.types

import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.psi.PascalVarDecl
import com.activemind.intellij.pascal.refactoring.PascalIntroduceVariable
import com.activemind.intellij.pascal.refactoring.PascalIntroduceVariableHandler
import com.activemind.intellij.pascal.refactoring.PascalIntroduceVariablePlan
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.openapi.util.TextRange
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Expression typing knows the primitive types of the project's compiler (ADR-0005). The literal types are
 * Blaise 0.16.2's own, read from its "Type mismatch … got 'Int64'" messages: an integer literal is `Int64`,
 * a real one `Float64`, `'a'` a `string`. Writing `Integer` into a Blaise file would not compile.
 */
class PascalBlaisePrimitiveTypesTest : BasePlatformTestCase() {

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

    private fun typesOfVariables(): Map<String?, PascalType> {
        val file = myFixture.configureByText("Test.pas", "program P;\nvar\n  A: Int32;\n  B: Integer;\n  C: Float64;\n  D: string;\nbegin\nend.")
        return PsiTreeUtil.findChildrenOfType(file, PascalVarDecl::class.java).associate { it.name to PascalTypeInference.typeOfDeclaration(it) }
    }

    fun testUnderBlaiseItsOwnTypesArePrimitiveAndFreePascalsAreNot() {
        compiler(PascalCompilerKind.BLAISE)
        val types = typesOfVariables()

        assertEquals(PascalType.Primitive("Int32"), types["A"])
        assertEquals(PascalType.UnresolvedNamed("Integer"), types["B"])
        assertEquals(PascalType.Primitive("Float64"), types["C"])
        assertEquals(PascalType.Primitive("string"), types["D"])
    }

    fun testUnderFreePascalItIsTheOtherWayRound() {
        compiler(PascalCompilerKind.FPC)
        val types = typesOfVariables()

        assertEquals(PascalType.UnresolvedNamed("Int32"), types["A"])
        assertEquals(PascalType.Primitive("Integer"), types["B"])
        assertEquals(PascalType.UnresolvedNamed("Float64"), types["C"])
    }

    private fun introduce(literal: String): String {
        myFixture.configureByText("Test.pas", "program P;\nprocedure Work;\nbegin\n  WriteLn(<selection>$literal</selection>);\nend;\nbegin\nend.")
        val selection = myFixture.editor.selectionModel
        val plan = PascalIntroduceVariable.plan(myFixture.file, TextRange(selection.selectionStart, selection.selectionEnd))
        assertTrue("expected a workable plan, got $plan", plan is PascalIntroduceVariablePlan.Ready)
        PascalIntroduceVariableHandler().apply(project, myFixture.file, plan as PascalIntroduceVariablePlan.Ready)
        return myFixture.file.text
    }

    private fun assertDeclares(type: String, text: String) =
        assertTrue("a variable of type $type:\n$text", Regex("var\\s+\\w+: ${Regex.escape(type)};").containsMatchIn(text))

    fun testIntroduceVariableWritesTheTypeBlaiseGivesTheLiteral() {
        compiler(PascalCompilerKind.BLAISE)

        assertDeclares("Int64", introduce("42"))
        assertDeclares("Float64", introduce("1.5"))
        assertDeclares("string", introduce("'a'"))
    }

    fun testIntroduceVariableWritesFreePascalsTypesInAFreePascalProject() {
        compiler(PascalCompilerKind.FPC)

        assertDeclares("Integer", introduce("42"))
        assertDeclares("Double", introduce("1.5"))
        assertDeclares("Char", introduce("'a'"))
    }
}
