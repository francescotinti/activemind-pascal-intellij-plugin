package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.directives.PascalDefineState.DEFINED
import com.activemind.intellij.pascal.directives.PascalDefineState.UNDEFINED
import com.activemind.intellij.pascal.directives.PascalDefineState.UNKNOWN
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The text of a `{$IF …}` / `{$ELSEIF …}` directive, evaluated in three-valued logic (CLAUDE.md §20.4 phase 3).
 *
 * Pure: no platform. The shapes come from a survey of the FPC RTL — `defined(x)`, `not`, `and`, `or`,
 * parentheses, version comparisons — plus the ones the plugin refuses to guess (`declared`, `sizeof`,
 * `option`), which must come out UNKNOWN rather than false.
 */
class PascalConditionalExpressionTest {

    private val strict = PascalConditionalConfiguration.of(
        defined = setOf("A", "FPC"),
        numeric = mapOf("FPC_FULLVERSION" to 30202L, "FPC_VERSION" to 3L),
        strict = true,
    )

    private val lenient = PascalConditionalConfiguration.of(defined = setOf("A"), undefined = setOf("B"), strict = false)

    private fun eval(text: String, configuration: PascalConditionalConfiguration = strict): PascalDefineState =
        PascalConditionalExpression.evaluate(text, configuration)

    @Test
    fun definedAndUndefined() {
        assertEquals(DEFINED, eval("defined(A)"))
        assertEquals(UNDEFINED, eval("defined(B)"))
        assertEquals(UNDEFINED, eval("undefined(A)"))
        assertEquals(DEFINED, eval("undefined(B)"))
    }

    @Test
    fun aBareSymbolMeansDefined() {
        assertEquals(DEFINED, eval("A"))
        assertEquals(UNDEFINED, eval("B"))
    }

    @Test
    fun keywordsAndNamesAreCaseInsensitive() {
        assertEquals(DEFINED, eval("DEFINED(a) AND NOT Defined(b)"))
        assertEquals(DEFINED, eval("defined(fpc)"))
    }

    @Test
    fun booleanOperatorsAndPrecedence() {
        assertEquals(DEFINED, eval("defined(A) and not defined(B)"))
        assertEquals(UNDEFINED, eval("defined(A) and defined(B)"))
        assertEquals(DEFINED, eval("defined(B) or defined(A)"))
        assertEquals(DEFINED, eval("defined(A) xor defined(B)"))
        assertEquals(UNDEFINED, eval("defined(A) xor defined(A)"))
        // `and` binds tighter than `or`: false or (true and true).
        assertEquals(DEFINED, eval("defined(B) or defined(A) and defined(FPC)"))
        assertEquals(UNDEFINED, eval("(defined(B) or defined(A)) and defined(B)"))
        assertEquals(DEFINED, eval("not(defined(B) and not defined(C))"))
    }

    @Test
    fun trueAndFalseLiterals() {
        assertEquals(DEFINED, eval("true"))
        assertEquals(UNDEFINED, eval("FALSE"))
    }

    @Test
    fun numericComparisonsOnVersionMacros() {
        assertEquals(DEFINED, eval("FPC_FULLVERSION >= 30000"))
        assertEquals(DEFINED, eval("FPC_FULLVERSION > 30201"))
        assertEquals(UNDEFINED, eval("FPC_FULLVERSION < 30000"))
        assertEquals(UNDEFINED, eval("FPC_FULLVERSION <= 30000"))
        assertEquals(DEFINED, eval("FPC_FULLVERSION = 30202"))
        assertEquals(DEFINED, eval("FPC_FULLVERSION <> 30000"))
        assertEquals(DEFINED, eval("FPC_VERSION = 3"))
        assertEquals(DEFINED, eval("(FPC_FULLVERSION >= 30000) and defined(A)"))
        assertEquals(DEFINED, eval("$7606 >= 30000"))
    }

    @Test
    fun aComparisonWithAnUnknownMacroIsUnknown() {
        assertEquals(UNKNOWN, eval("_CALL_ELF = 2"))
        assertEquals(UNKNOWN, eval("defined(A) and (_CALL_ELF = 2)"))
        assertEquals(DEFINED, eval("defined(A) or (_CALL_ELF = 2)"))
    }

    @Test
    fun whatThePluginRefusesToGuessIsUnknown() {
        assertEquals(UNKNOWN, eval("declared(UseTzThreading)"))
        assertEquals(UNKNOWN, eval("sizeof(Pointer) = 4"))
        assertEquals(UNKNOWN, eval("option(H)"))
        assertEquals(UNKNOWN, eval("not declared(X)"))
        assertEquals(UNDEFINED, eval("declared(X) and defined(B)"))
        assertEquals(DEFINED, eval("declared(X) or defined(A)"))
    }

    @Test
    fun garbageIsUnknownNotFalse() {
        assertEquals(UNKNOWN, eval(""))
        assertEquals(UNKNOWN, eval("defined(A"))
        assertEquals(UNKNOWN, eval("and defined(A)"))
        assertEquals(UNKNOWN, eval("defined(A) B"))
        assertEquals(UNKNOWN, eval("'x' = 'y'"))
        assertEquals(UNKNOWN, eval("30000"))
    }

    @Test
    fun lenientConfigurationYieldsUnknownForUnmentionedSymbols() {
        assertEquals(DEFINED, eval("defined(A)", lenient))
        assertEquals(UNDEFINED, eval("defined(B)", lenient))
        assertEquals(UNKNOWN, eval("defined(MYSTERY)", lenient))
        assertEquals(DEFINED, eval("defined(MYSTERY) or defined(A)", lenient))
        assertEquals(UNDEFINED, eval("defined(MYSTERY) and defined(B)", lenient))
        assertEquals(UNKNOWN, eval("defined(MYSTERY) and defined(A)", lenient))
    }
}
