package com.activemind.intellij.pascal.parser

import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * `E = class(TObject);` — a class with an ancestor and no body — followed by routine headings.
 *
 * Found on 2026-12-07 in Blaise's `blaise.entitlements.pas`, and Free Pascal's syntax as much as Blaise's
 * (the fixture compiles with fpc 3.2.3; it is how exception classes are declared). The optional class body
 * accepts a stray `;` between members, so it began at the declaration's own `;`, took the interface's
 * functions for methods, the implementation's functions with them, and closed on the unit's final `end`:
 * two error elements, and every routine of the unit a member of `E`.
 */
class PascalBodilessClassTest : BasePlatformTestCase() {

    private val unit = """
        unit ClsFwd;
        {${'$'}mode objfpc}
        interface
        type
          TA = class;
          TA = class
            Next: TA;
          end;
          E = class(TObject);
        function F: string;
        function G: string;
        implementation
        function F: string;
        begin
          Result := '';
        end;
        function G: string;
        begin
          Result := F;
        end;
        end.
    """.trimIndent()

    fun testTheRoutinesAfterItBelongToTheUnit() {
        val file = myFixture.configureByText("ClsFwd.pas", unit)

        assertEquals(emptyList<String>(), PsiTreeUtil.findChildrenOfType(file, PsiErrorElement::class.java).map { it.errorDescription })
        val types = PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java).toList()
        assertEquals(listOf("TA", "TA", "E"), types.map { it.name })
        assertEquals("E = class(TObject);", types[2].text)
        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).toList()
        assertEquals(listOf("F", "G", "F", "G"), routines.map { it.name })
        assertTrue("no routine is a member of E", routines.none { PsiTreeUtil.isAncestor(types[2], it, true) })
        assertEquals(listOf("Next"), PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java).map { it.name })
    }

    fun testACallToARoutineDeclaredAfterItResolves() {
        myFixture.configureByText("ClsFwd.pas", unit.replace("Result := F;", "Result := <caret>F;"))

        // The heading in the interface and the definition in the implementation: both are `F`, so the
        // reference is poly-variant and `resolve()` alone would say null.
        val reference = myFixture.getReferenceAtCaretPositionWithAssertion() as com.intellij.psi.PsiPolyVariantReference
        val targets = reference.multiResolve(false).mapNotNull { it.element }

        assertEquals(2, targets.size)
        assertTrue(targets.map { it.text }.toString(), targets.all { it is PascalRoutineDecl && it.text.startsWith("function F: string;") })
    }

    /** Truncated: the semicolon is not typed yet. The class still ends where its line does. */
    fun testWithoutItsSemicolonItStillCostsOnlyItself() {
        val file = myFixture.configureByText("ClsFwd.pas", unit.replace("E = class(TObject);", "E = class(TObject)"))

        val routines = PsiTreeUtil.findChildrenOfType(file, PascalRoutineDecl::class.java).map { it.name }
        assertTrue(routines.toString(), routines.containsAll(listOf("F", "G")))
    }
}
