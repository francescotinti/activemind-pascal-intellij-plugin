package com.activemind.intellij.pascal.util

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Name normalisation (CLAUDE.md §11.3 explicitly requires a Turkish-locale test).
 *
 * A plain JVM test: this is pure logic and must not pay for starting the platform.
 */
class PascalKeysTest {

    private val original: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(original)
    }

    @Test
    fun mixedCasingCollapsesToOneKey() {
        val keys = listOf("WriteLn", "writeln", "WRITELN", "wRiTeLn").map { it.toPascalKey() }
        assertEquals("every casing must yield one key", setOf("writeln"), keys.toSet())
    }

    /**
     * The reason `Locale.ROOT` is not optional.
     *
     * Under a Turkish locale, `"INDEX".lowercase()` maps `I` to the dotless `ı`, so `INDEX` and
     * `index` would produce different keys and cross-unit lookups would silently fail — on the
     * machines of Turkish users only, which is the worst kind of bug to find in the field.
     */
    @Test
    fun turkishLocaleDoesNotChangeTheKey() {
        val expected = "INDEX".toPascalKey()

        Locale.setDefault(Locale.forLanguageTag("tr-TR"))

        assertEquals("the key must not depend on the ambient locale", expected, "INDEX".toPascalKey())
        assertEquals("INDEX and index must agree", "INDEX".toPascalKey(), "index".toPascalKey())
        assertFalse(
            "the dotless i is what a locale-sensitive lowercase would produce",
            "INDEX".toPascalKey().contains('ı'),
        )
    }

    @Test
    fun turkishLocaleDoesNotChangeIdentifierComparison() {
        Locale.setDefault(Locale.forLanguageTag("tr-TR"))

        assertTrue(pascalNamesEqual("IndexOf", "INDEXOF"))
        assertTrue(pascalNamesEqual("Initialize", "initialize"))
        assertFalse(pascalNamesEqual("IndexOf", "IndexOff"))
    }

    @Test
    fun nullNamesNeverCompareEqual() {
        assertFalse(pascalNamesEqual(null, "A"))
        assertFalse(pascalNamesEqual("A", null))
        assertFalse(pascalNamesEqual(null, null))
    }
}
