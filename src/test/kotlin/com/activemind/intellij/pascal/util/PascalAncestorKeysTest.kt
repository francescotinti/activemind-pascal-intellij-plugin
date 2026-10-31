package com.activemind.intellij.pascal.util

import java.util.Locale
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * Normalising a heritage name into an index key.
 *
 * A heritage clause is written however the author liked: `class(TParent)`, `class(SysUtils.TParent)`,
 * `class(specialize TList<Integer>)`. All three name the same kind of thing — an ancestor — and the
 * index has to be keyed on something a later lookup can reproduce from a declaration's own name.
 *
 * A plain JVM test: pure string logic must not pay for starting the platform.
 */
class PascalAncestorKeysTest {

    private val original: Locale = Locale.getDefault()

    @After
    fun restoreLocale() {
        Locale.setDefault(original)
    }

    @Test
    fun aPlainNameIsJustLowercased() {
        assertEquals("tobject", "TObject".toPascalAncestorKey())
    }

    @Test
    fun theUnitQualifierIsDropped() {
        assertEquals("tstream", "Classes.TStream".toPascalAncestorKey())
        assertEquals("tfoo", "Some.Nested.Unit.TFoo".toPascalAncestorKey())
    }

    /**
     * Type arguments go before the dotted segment is taken, not after.
     *
     * `TList<SysUtils.TFoo>` is the case that decides the order: taking the last dotted segment first
     * would key this ancestor on `tfoo>` — the argument, not the generic, and with a bracket in it.
     */
    @Test
    fun typeArgumentsAreStrippedBeforeTheQualifier() {
        assertEquals("tlist", "TList<T>".toPascalAncestorKey())
        assertEquals("tlist", "TList<SysUtils.TFoo>".toPascalAncestorKey())
        assertEquals("tdictionary", "Generics.Collections.TDictionary<String, Integer>".toPascalAncestorKey())
    }

    /** `specialize` is a keyword in the clause, never part of the name. */
    @Test
    fun theSpecializeKeywordIsNotPartOfTheName() {
        assertEquals("tlist", "specialize TList<Integer>".toPascalAncestorKey())
        assertEquals("tlist", "SPECIALIZE TList<Integer>".toPascalAncestorKey())
        assertEquals("tlist", "specialize   TList <Integer>".toPascalAncestorKey())
    }

    /**
     * A name that happens to begin with the letters of `specialize` is not the keyword.
     *
     * Stripping a prefix rather than a whole word would turn `TSpecializedThing` into
     * `dthing`, and the subclass would be filed under a key nothing ever looks up.
     */
    @Test
    fun aNameStartingWithThoseLettersIsLeftAlone() {
        assertEquals("specializedlist", "SpecializedList".toPascalAncestorKey())
        assertEquals("tspecializething", "TSpecializeThing".toPascalAncestorKey())
    }

    @Test
    fun surroundingWhitespaceIsIgnored() {
        assertEquals("tobject", "  TObject\n".toPascalAncestorKey())
    }

    @Test
    fun aNameThatIsOnlyPunctuationYieldsNoKey() {
        assertEquals("", "".toPascalAncestorKey())
        assertEquals("", "   ".toPascalAncestorKey())
        assertEquals("", "<Integer>".toPascalAncestorKey())
        assertEquals("", "Unit.".toPascalAncestorKey())
    }

    /** Same trap as [PascalKeysTest.turkishLocaleDoesNotChangeTheKey], one layer up. */
    @Test
    fun turkishLocaleDoesNotChangeTheKey() {
        val expected = "Classes.TIniFile".toPascalAncestorKey()

        Locale.setDefault(Locale.forLanguageTag("tr-TR"))

        assertEquals(expected, "Classes.TIniFile".toPascalAncestorKey())
        assertEquals("tinifile", "Classes.TIniFile".toPascalAncestorKey())
    }

    /** The key a lookup starts from is the declaration's own name through the same funnel. */
    @Test
    fun aDeclarationNameAndItsHeritageMentionAgree() {
        assertEquals("TFattura".toPascalKey(), "Fatture.TFattura".toPascalAncestorKey())
        assertEquals("TList".toPascalKey(), "specialize TList<Integer>".toPascalAncestorKey())
    }
}
