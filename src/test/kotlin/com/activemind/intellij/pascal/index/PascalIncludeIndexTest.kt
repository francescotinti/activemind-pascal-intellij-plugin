package com.activemind.intellij.pascal.index

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Reading include directives out of source (CLAUDE.md §20.5, Appendix E).
 *
 * Lexed rather than matched with a regular expression, and these tests are what holds that line: a
 * pattern over raw text finds `{$I x.inc}` inside a comment and inside a string, and would record an
 * include edge that does not exist.
 */
class PascalIncludeIndexTest {

    private fun namesIn(text: String): Set<String> = PascalIncludeIndex.includedNamesIn(text)

    @Test
    fun `an include directive is recorded`() {
        assertEquals(setOf("sysutilh.inc"), namesIn("unit U;\ninterface\n{\$i sysutilh.inc}\n"))
    }

    @Test
    fun `the long spelling is recorded too`() {
        assertEquals(setOf("parts.inc"), namesIn("{\$INCLUDE parts.inc}"))
    }

    /** Only the file name is the key: a directory is a hint about where to look, not an identity. */
    @Test
    fun `a path is reduced to the file name`() {
        assertEquals(setOf("sysutilh.inc"), namesIn("{\$i objpas/sysutils/sysutilh.inc}"))
    }

    @Test
    fun `the name is normalised so a lookup does not depend on casing`() {
        assertEquals(setOf("parts.inc"), namesIn("{\$I Parts.INC}"))
    }

    /** `{$I+}` and `{$I-}` are the I/O-checking switch. They share the letter and nothing else. */
    @Test
    fun `the io checking switch is not an include`() {
        assertTrue(namesIn("{\$I+}\n{\$I-}").isEmpty())
    }

    @Test
    fun `a directive inside a comment is not an include`() {
        assertTrue(namesIn("// {\$i ghost.inc}\nunit U;").isEmpty())
        assertTrue(namesIn("{ was: {\$i ghost.inc} }").isEmpty())
    }

    @Test
    fun `text that looks like a directive inside a string is not an include`() {
        assertTrue(namesIn("const S = '{\$i ghost.inc}';").isEmpty())
    }

    @Test
    fun `every include of a file is recorded, once each`() {
        val names = namesIn("{\$i a.inc}\n{\$i b.inc}\n{\$i a.inc}")

        assertEquals(setOf("a.inc", "b.inc"), names)
    }

    @Test
    fun `a directive that is not an include contributes nothing`() {
        assertNull(PascalIncludeIndex.includedNameIn("{\$MODE objfpc}"))
    }
}
