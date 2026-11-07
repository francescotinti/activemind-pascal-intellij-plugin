package com.activemind.intellij.pascal

import com.intellij.DynamicBundle
import org.jetbrains.annotations.PropertyKey

private const val BUNDLE = "messages.PascalBundle"

/**
 * Message bundle for the plugin. `object` is fine here — it is a utility, not a
 * class instantiated by the platform via plugin.xml (CLAUDE.md §6.6).
 *
 * The two-argument constructor: `DynamicBundle(String)` is deprecated in 2026.3 (the Plugin Verifier
 * reports it against `263.7307.200`; the class literal is what lets the platform find the bundle's
 * classloader without guessing).
 */
object PascalBundle : DynamicBundle(PascalBundle::class.java, BUNDLE) {
    @JvmStatic
    fun message(
        @PropertyKey(resourceBundle = BUNDLE) key: String,
        vararg params: Any,
    ): String = getMessage(key, *params)
}
