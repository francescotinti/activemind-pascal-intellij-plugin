package com.activemind.intellij.pascal.debugger.gdb

import com.activemind.intellij.pascal.debugger.gdb.PascalDebugConditions.Verdict
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CompletableFuture
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.TimeUnit

/**
 * Conditions the plugin decides itself (1.41.0): string comparisons on the text GDB prints, everything
 * else delegated whole. The "GDB" is a map from expression to printed value; a miss is GDB's `^error`.
 */
class PascalDebugConditionsTest {

    private val asked = CopyOnWriteArrayList<String>()

    private fun gdb(vararg answers: Pair<String, String>): (String) -> CompletableFuture<String> {
        val table = answers.toMap()
        return { expression ->
            asked.add(expression)
            table[expression]?.let { CompletableFuture.completedFuture(it) }
                ?: CompletableFuture.failedFuture(GdbException("No symbol \"$expression\" in current context."))
        }
    }

    private fun decide(condition: String, evaluate: (String) -> CompletableFuture<String>): Verdict =
        PascalDebugConditions.evaluate(condition, evaluate).get(5, TimeUnit.SECONDS)

    @Test
    fun aNumericConditionIsDelegatedWhole() {
        assertEquals(Verdict(true, null), decide("I = 3", gdb("I = 3" to "true")))
        assertEquals(Verdict(false, null), decide("I > 5", gdb("I > 5" to "false")))
        assertEquals(listOf("I = 3", "I > 5"), asked)
    }

    @Test
    fun aStringComparisonEvaluatesTheOtherSideAndComparesTheText() {
        val gdb = gdb("S" to "0x491018 'Rossi\\000'", "Short" to "'brief'")
        assertEquals(Verdict(true, null), decide("S = 'Rossi'", gdb))
        assertEquals(Verdict(false, null), decide("S = 'Bianchi'", gdb))
        assertEquals(Verdict(true, null), decide("S <> 'Bianchi'", gdb))
        assertEquals(Verdict(true, null), decide("'brief' = Short", gdb))
        assertEquals(Verdict(false, null), decide("Short <> 'brief'", gdb))
        assertTrue(asked.all { it == "S" || it == "Short" })
    }

    @Test
    fun aDoubledQuoteInsideTheLiteralIsOneQuote() {
        assertEquals(Verdict(true, null), decide("S = 'l''aquila'", gdb("S" to "0x1 'l'aquila\\000'")))
    }

    @Test
    fun booleanOperatorsCombineDelegationsAndComparisons() {
        val gdb = gdb("(I > 5)" to "true", "I > 5" to "true", "Name" to "0x2 'Rex\\000'", "I = 2" to "false", "J = 1" to "true")
        assertEquals(Verdict(true, null), decide("(I > 5) and (Name = 'Rex')", gdb))
        assertEquals(Verdict(false, null), decide("(I > 5) and (Name = 'Max')", gdb))
        assertEquals(Verdict(true, null), decide("I = 2 or Name = 'Rex'", gdb))
        assertEquals(Verdict(true, null), decide("not (Name = 'Max')", gdb))
        assertEquals(Verdict(false, null), decide("not ((I > 5) and (J = 1))", gdb))
        assertEquals(Verdict(true, null), decide("(Name = 'a or b') or (J = 1)", gdb))
    }

    @Test
    fun andShortCircuitsAndOrStopsAtTheFirstTrue() {
        val gdb = gdb("I = 2" to "false", "J = 1" to "true")
        assertEquals(Verdict(false, null), decide("I = 2 and Nope = 1", gdb))
        assertFalse("the second operand must not be evaluated", asked.contains("Nope = 1"))
        asked.clear()
        assertEquals(Verdict(true, null), decide("J = 1 or Nope = 1", gdb))
        assertFalse(asked.contains("Nope = 1"))
    }

    @Test
    fun anErrorFromGdbIsAVerdictWithTheMessage() {
        val verdict = decide("Nope = 1", gdb())
        assertFalse(verdict.holds)
        assertEquals("No symbol \"Nope = 1\" in current context.", verdict.error)
        assertEquals(Verdict(false, "not a boolean: 42"), decide("I", gdb("I" to "42")))
    }

    @Test
    fun whatNeedsThePluginSide() {
        assertTrue(PascalDebugConditions.needsPluginSide("S = 'ab'"))
        assertTrue(PascalDebugConditions.needsPluginSide("Anagrafica.RagioneSociale = 'Rossi'"))
        assertTrue(PascalDebugConditions.needsPluginSide("S = ''"))
        assertFalse("a single character is a char GDB compares itself", PascalDebugConditions.needsPluginSide("A[1] = 'x'"))
        assertFalse(PascalDebugConditions.needsPluginSide("I = 3"))
        assertFalse(PascalDebugConditions.needsPluginSide("(I > 5) and (Dog.Legs = 4)"))
    }
}
