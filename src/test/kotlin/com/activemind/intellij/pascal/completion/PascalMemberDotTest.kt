package com.activemind.intellij.pascal.completion

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * The predicate behind the auto-popup on `.` (1.34.0): a dot after an identifier, a `)` or a `]` starts a member
 * access; a dot inside a number, a range `..`, a comment or a string does not. The caret stands right after the
 * dot, as it does when the handler runs.
 */
class PascalMemberDotTest : BasePlatformTestCase() {

    private fun at(text: String): Boolean {
        val file = myFixture.configureByText("t.pas", text)
        return PascalMemberDot.isMemberDot(file, myFixture.caretOffset)
    }

    fun testADotAfterAReceiverIsAMemberAccess() {
        assertTrue(at("program P;\nvar S: TStream;\nbegin\n  S.<caret>\nend."))
        assertTrue(at("program P;\nbegin\n  Items[0].<caret>\nend."))
        assertTrue(at("program P;\nbegin\n  F().<caret>\nend."))
        assertTrue(at("program P;\nbegin\n  Self.<caret>\nend."))
    }

    fun testADotThatIsNotAMemberAccess() {
        assertFalse("a real literal", at("program P;\nbegin\n  X := 3.<caret>\nend."))
        assertFalse("a range", at("program P;\nvar A: array[0..<caret>3] of Byte;\nbegin\nend."))
        assertFalse("a comment", at("program P;\nbegin\n  // a.<caret>\nend."))
        assertFalse("a string", at("program P;\nbegin\n  WriteLn('a.<caret>');\nend."))
        assertFalse("the program's final dot", at("program P;\nbegin\nend.<caret>"))
    }
}
