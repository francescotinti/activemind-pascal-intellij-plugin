package com.activemind.intellij.pascal.lang

import com.intellij.lang.Language

/**
 * The Object Pascal language.
 *
 * The ID string is the one referenced by every `language="Object Pascal"` attribute in
 * plugin.xml, so it must not change casually.
 *
 * Pascal is case-insensitive, and the platform does ask: `CachesBasedRefSearcher` passes
 * [isCaseSensitive] to the word search behind `ReferencesSearch`, which is what Find Usages, Rename
 * and Safe Delete run. The default happens to be `false` for a language with no base language, so
 * mixed-case usages were already found — by accident. Saying so explicitly keeps that from changing
 * under a platform update, and makes the fact readable where it belongs.
 */
object PascalLanguage : Language("Object Pascal") {

    override fun isCaseSensitive(): Boolean = false

    /** Keeps the singleton identity stable if the object is ever deserialized. */
    private fun readResolve(): Any = PascalLanguage
}
