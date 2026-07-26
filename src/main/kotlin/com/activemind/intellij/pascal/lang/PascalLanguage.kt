package com.activemind.intellij.pascal.lang

import com.intellij.lang.Language

/**
 * The Object Pascal language.
 *
 * The ID string is the one referenced by every `language="Object Pascal"` attribute in
 * plugin.xml, so it must not change casually.
 *
 * Note: Pascal is a case-insensitive language, but that is a property of the lexer and of
 * name resolution (see docs/GRAMMAR-DESIGN.md), not of [Language] itself — the platform has
 * no case-sensitivity flag on this constructor.
 */
object PascalLanguage : Language("Object Pascal") {

    /** Keeps the singleton identity stable if the object is ever deserialized. */
    private fun readResolve(): Any = PascalLanguage
}
