package com.activemind.intellij.pascal.completion

import com.intellij.testFramework.EdtTestUtil
import com.intellij.testFramework.fixtures.BasePlatformTestCase
import com.intellij.testFramework.fixtures.CompletionAutoPopupTester
import com.intellij.util.ThrowableRunnable

/**
 * Typing `.` after a receiver opens the member popup by itself (1.34.0, user report: "after the dot nothing
 * appears"). The platform's own auto-popup fires on identifier characters only; the dot is the language's job,
 * through `PascalTypedHandler`. Run off the EDT, as the platform's own auto-popup tests are.
 */
class PascalDotAutoPopupTest : BasePlatformTestCase() {

    private lateinit var tester: CompletionAutoPopupTester

    override fun setUp() {
        super.setUp()
        tester = CompletionAutoPopupTester(myFixture)
    }

    override fun runInDispatchThread(): Boolean = false

    override fun runTestRunnable(testRunnable: ThrowableRunnable<Throwable>) {
        tester.runWithAutoPopupEnabled(testRunnable)
    }

    private fun configure(text: String) = EdtTestUtil.runInEdtAndWait<Throwable> { myFixture.configureByText("t.pas", text) }

    fun testTheMemberPopupOpensOnTheDot() {
        configure(
            """
            program P;
            type
              TStream = class
                procedure WriteDWord(const Value: LongWord);
                procedure Seek(Offset: Int64);
              end;
            var
              Stream: TStream;
            begin
              Stream<caret>
            end.
            """.trimIndent(),
        )
        tester.typeWithPauses(".")
        val lookup = tester.lookup
        assertNotNull("the popup must open on the dot", lookup)
        assertTrue(lookup!!.items.map { it.lookupString }.toString(), lookup.items.any { it.lookupString == "WriteDWord" })
    }

    fun testADotInANumberOpensNothing() {
        configure("program P;\nvar X: Double;\nbegin\n  X := 3<caret>\nend.")
        tester.typeWithPauses(".")
        assertNull("no popup inside a real literal", tester.lookup)
    }
}
