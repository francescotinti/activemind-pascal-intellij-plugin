package com.activemind.intellij.pascal.editor

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Pressing Enter after `begin` closes the block (CLAUDE.md §10.2).
 *
 * The caret lands indented inside the block, with `end;` already below it — the same bargain every
 * bracket-closing editor makes. What matters is when it must *not* fire: a `begin` that already has its
 * `end`, and a `begin` inside a comment or a string, where inserting code would be vandalism.
 */
class PascalAutoEndTest : BasePlatformTestCase() {

    /**
     * Reads the **document**, not the PSI: after typing, the PSI may not have been re-parsed yet, and a
     * test that reads it sees the text as it was before — which reported a working feature as broken.
     */
    private fun typeEnter(source: String): String {
        myFixture.configureByText("Demo.pas", source)
        myFixture.type("\n")
        return myFixture.editor.document.text
    }

    /**
     * The `begin` is genuinely unclosed — which is the only moment this can fire, and what typing one
     * actually looks like. An earlier version of this test put `end.` underneath, so the block was
     * already closed and *not* inserting was the correct answer.
     */
    fun testEnterAfterBeginClosesTheBlock() {
        val result = typeEnter(
            """
            program Demo;
            procedure Run;
            begin<caret>
            """.trimIndent()
        )

        assertTrue("the block must be closed:\n$result", result.contains("end;"))
        assertEquals(
            "exactly one end; was added:\n$result",
            1,
            Regex("^\\s*end;\\s*$", RegexOption.MULTILINE).findAll(result).count(),
        )
    }

    fun testTheCaretEndsUpInsideTheBlock() {
        myFixture.configureByText(
            "Demo.pas",
            """
            program Demo;
            procedure Run;
            begin<caret>
            """.trimIndent()
        )
        myFixture.type("\n")
        myFixture.type("WriteLn;")

        val text = myFixture.editor.document.text
        val body = text.lines().first { it.contains("WriteLn") }
        assertTrue("what is typed next belongs to the block: '$body'", body.startsWith("  "))
        assertTrue(
            "and it is above the new end:\n$text",
            text.indexOf("WriteLn") < text.indexOf("end;"),
        )
    }

    /** The `end;` lines up with its `begin`, wherever that is. */
    fun testTheEndIsIndentedLikeItsBegin() {
        val result = typeEnter(
            """
            program Demo;
            procedure Run;
            begin
              if X then
                begin<caret>
            """.trimIndent()
        )

        val endLine = result.lines().first { it.trimEnd().endsWith("end;") }
        assertEquals(
            "the end; must sit under its own begin, not at the margin: '${'$'}endLine'",
            "    end;",
            endLine.trimEnd(),
        )
    }

    /** A block that is already closed must not gain a second `end`. */
    fun testABlockThatIsAlreadyClosedIsLeftAlone() {
        val result = typeEnter(
            """
            program Demo;
            procedure Run;
            begin<caret>
            end;
            begin
            end.
            """.trimIndent()
        )
        assertEquals(
            "no end; was added:\n$result",
            1,
            Regex("^\\s*end;\\s*$", RegexOption.MULTILINE).findAll(result).count(),
        )
    }

    fun testABeginInsideACommentIsNotCode() {
        val result = typeEnter(
            """
            program Demo;
            { begin<caret> }
            begin
            end.
            """.trimIndent()
        )
        assertFalse("nothing may be inserted from a comment:\n$result", result.contains("end;"))
    }

    fun testABeginInsideAStringIsNotCode() {
        val result = typeEnter(
            """
            program Demo;
            begin
              WriteLn('begin<caret>');
            end.
            """.trimIndent()
        )
        assertFalse("nothing may be inserted from a string:\n$result", result.contains("end;"))
    }

    fun testEnterElsewhereStillJustBreaksTheLine() {
        val result = typeEnter(
            """
            program Demo;
            var
              X: Integer;<caret>
            begin
            end.
            """.trimIndent()
        )
        assertFalse("only begin closes a block:\n$result", result.contains("end;"))
    }
}
