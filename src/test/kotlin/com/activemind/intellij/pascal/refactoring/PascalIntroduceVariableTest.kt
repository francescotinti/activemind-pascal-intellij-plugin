package com.activemind.intellij.pascal.refactoring

import com.intellij.openapi.util.TextRange
import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Introduce Variable (CLAUDE.md §14.4).
 *
 * The *refusals* are tested as carefully as the successes. Pascal needs an explicit type on a declaration,
 * so a refactoring that cannot infer one has to decline — writing a guessed type produces code that does
 * not compile, in a place the user did not choose.
 */
class PascalIntroduceVariableTest : BasePlatformTestCase() {

    private fun planFor(text: String): PascalIntroduceVariablePlan {
        myFixture.configureByText("Test.pas", text)
        val selection = myFixture.editor.selectionModel
        val range = if (selection.hasSelection()) {
            TextRange(selection.selectionStart, selection.selectionEnd)
        } else {
            TextRange(myFixture.caretOffset, myFixture.caretOffset)
        }
        return PascalIntroduceVariable.plan(myFixture.file, range)
    }

    private fun applyTo(text: String): String {
        val plan = planFor(text)
        assertTrue("expected a workable plan, got $plan", plan is PascalIntroduceVariablePlan.Ready)
        PascalIntroduceVariableHandler().apply(
            project,
            myFixture.file,
            plan as PascalIntroduceVariablePlan.Ready,
        )
        return myFixture.file.text
    }

    fun testIntroducesAVariableForAStringLiteral() {
        val result = applyTo(
            """
            program P;
            procedure Work;
            begin
              WriteLn(<selection>'hello'</selection>);
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("a declaration was added:\n$result", Regex("var\\s+\\w+: string;").containsMatchIn(result))
        assertFalse("the literal was replaced:\n$result", result.contains("WriteLn('hello')"))
    }

    fun testTheDeclarationJoinsAnExistingVarSection() {
        val result = applyTo(
            """
            program P;
            procedure Work;
            var
              Existing: Integer;
            begin
              WriteLn(<selection>42</selection>);
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("the existing local survives:\n$result", result.contains("Existing: Integer;"))
        assertEquals("no second var section was opened:\n$result", 1, Regex("\\bvar\\b").findAll(result).count())
    }

    /** The generated name must not shadow something already in scope. */
    fun testTheGeneratedNameAvoidsACollision() {
        val result = applyTo(
            """
            program P;
            procedure Work;
            var
              Integer1: Integer;
            begin
              WriteLn(<selection>42</selection>);
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("the existing name is untouched:\n$result", result.contains("Integer1: Integer;"))
    }

    /** Pascal needs a type; without one the refactoring must decline rather than invent it. */
    fun testDeclinesWhenTheTypeCannotBeInferred() {
        val plan = planFor(
            """
            program P;
            procedure Work;
            begin
              WriteLn(<selection>Unknown + Mystery</selection>);
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("expected a refusal, got $plan", plan is PascalIntroduceVariablePlan.Refused)
        assertTrue(
            "the reason must explain itself: $plan",
            (plan as PascalIntroduceVariablePlan.Refused).reason.contains("type"),
        )
    }

    /** Outside a routine there is nowhere to declare a local. */
    fun testDeclinesOutsideARoutine() {
        val plan = planFor(
            """
            program P;
            begin
              WriteLn(<selection>'top level'</selection>);
            end.
            """.trimIndent()
        )
        assertTrue("expected a refusal, got $plan", plan is PascalIntroduceVariablePlan.Refused)
    }

    fun testDeclinesOnAPartialSelection() {
        val plan = planFor(
            """
            program P;
            procedure Work;
            begin
              WriteLn('hel<selection>lo wo</selection>rld');
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("half a literal is not an expression, got $plan", plan is PascalIntroduceVariablePlan.Refused)
    }

    fun testIntroducesAVariableForATypedName() {
        val result = applyTo(
            """
            program P;
            type
              TPerson = class
              public
                Name: string;
              end;
            procedure Work;
            var
              Someone: TPerson;
            begin
              WriteLn(<selection>Someone.Name</selection>);
            end;
            begin
            end.
            """.trimIndent()
        )
        assertTrue("the member's type was used:\n$result", Regex("\\w+: string;").containsMatchIn(result))
    }

    /**
     * Refusal wording comes from the resource bundle, not from string literals in the logic.
     *
     * Guards against the reasons drifting back into the code: they are user-facing text reaching the
     * refactoring's error hint, so §24.5 puts them in `PascalBundle` like every other message. The test
     * compares against the bundle rather than against a copy of the wording, so rephrasing a message
     * does not break it — only bypassing the bundle does.
     */
    fun testRefusalReasonsComeFromTheResourceBundle() {
        val plan = planFor(
            """
            program P;
            begin
              WriteLn(<selection>'top level'</selection>);
            end.
            """.trimIndent()
        )
        assertEquals(
            com.activemind.intellij.pascal.PascalBundle.message(
                "refactoring.introduceVariable.refuse.placement"
            ),
            (plan as PascalIntroduceVariablePlan.Refused).reason,
        )
    }
}
