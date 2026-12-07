package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * A routine whose body is `asm … end` instead of `begin … end`, in a unit.
 *
 * Found on 2026-12-07 measuring Blaise's own RTL (twenty files of `runtime.*.pas` failed on nothing else),
 * but it is Free Pascal's syntax and was missing for Free Pascal too: the fixture compiles with fpc 3.2.3.
 * The RTL never showed it because fpc keeps its assembler routines in include fragments, where a stray
 * `asm … end` is read as a statement.
 */
class PascalAssemblerRoutineTest : BasePlatformTestCase() {

    private val unit = """
        unit AsmR;
        {${'$'}mode objfpc}
        interface
        function Two: LongInt;
        implementation
        function Two: LongInt; assembler; nostackframe;
        asm
            movl ${'$'}2, %eax
            ret
        end;
        procedure After;
        begin
        end;
        end.
    """.trimIndent()

    fun testAnAssemblerBodyIsTheRoutinesBody() {
        val file = myFixture.configureByText("AsmR.pas", unit)

        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { it.errorDescription })
        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).toList()
        assertEquals(listOf("Two", "Two", "After"), routines.map { it.name })
        assertTrue("the asm block belongs to Two", routines[1].text.trimEnd().endsWith("end;"))
        assertTrue(routines[1].text, routines[1].text.contains("movl"))
    }

    /** `rtl/i386/fastmove.inc`: a local section between the heading and the block (fpc 3.2.3 compiles it). */
    fun testALocalConstantBeforeTheAssemblerBody() {
        val file = myFixture.configureByText(
            "AsmC.pas",
            """
            unit AsmC;
            {${'$'}mode objfpc}
            interface
            implementation
            function Big: LongInt; assembler; nostackframe;
            const
              LARGESIZE = 1024;
            asm
                movl ${'$'}LARGESIZE, %eax
                ret
            end;
            procedure After;
            begin
            end;
            end.
            """.trimIndent(),
        )

        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { it.errorDescription })
        assertEquals(listOf("Big", "After"), PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name })
        assertEquals(listOf("LARGESIZE"), PsiTreeUtil.findChildrenOfType(file, com.activemind.intellij.pascal.psi.PascalConstDecl::class.java).map { it.name })
    }

    /** Truncated: the block is still open at the end of the file, and the routine before it survives. */
    fun testAnUnfinishedAssemblerBodyCostsOnlyItself() {
        val file = myFixture.configureByText("AsmR.pas", unit.substringBefore("    ret"))

        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).toList()
        assertEquals(listOf("Two", "Two"), routines.map { it.name })
    }
}
