package com.activemind.intellij.pascal.util

import com.intellij.testFramework.fixtures.BasePlatformTestCase

/**
 * Identifier validity (CLAUDE.md §14.3).
 *
 * The lexer is the authority, so these tests double as a check that the two never drift apart: if a word
 * is added to or removed from the keyword table, they change behaviour here without anyone editing a
 * second list.
 */
class PascalIdentifiersTest : BasePlatformTestCase() {

    fun testOrdinaryNamesAreValid() {
        listOf("Total", "_private", "Item2", "TPerson", "a").forEach {
            assertTrue("$it should be a valid identifier", PascalIdentifiers.isValidIdentifier(it))
        }
    }

    fun testReservedWordsAreRejected() {
        listOf("begin", "end", "type", "function", "class", "uses").forEach {
            assertFalse("$it is reserved", PascalIdentifiers.isValidIdentifier(it))
            assertTrue("$it should be reported as reserved", PascalIdentifiers.isReservedWord(it))
        }
    }

    /** Pascal is case-insensitive, so a different casing does not make a keyword available. */
    fun testReservedWordsAreRejectedInAnyCasing() {
        listOf("Begin", "BEGIN", "BeGiN").forEach {
            assertFalse("$it is still the keyword", PascalIdentifiers.isValidIdentifier(it))
        }
    }

    /** `&begin` exists precisely so a reserved word can be used as a name. */
    fun testEscapedReservedWordsAreValid() {
        assertTrue(PascalIdentifiers.isValidIdentifier("&begin"))
        assertTrue(PascalIdentifiers.isValidIdentifier("&end"))
    }

    fun testMalformedNamesAreRejected() {
        listOf("", "2Item", "has space", "has-dash", "a.b", "'quoted'", "&777").forEach {
            assertFalse("'$it' should not be a valid identifier", PascalIdentifiers.isValidIdentifier(it))
        }
    }

    /** A name that only *starts* with something valid must not be accepted. */
    fun testPartialMatchesAreRejected() {
        assertFalse("trailing junk must not be ignored", PascalIdentifiers.isValidIdentifier("Total;"))
        assertFalse(PascalIdentifiers.isValidIdentifier("Total Extra"))
    }
}
