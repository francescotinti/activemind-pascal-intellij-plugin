package com.activemind.intellij.pascal

import com.intellij.DynamicBundle
import org.jetbrains.annotations.PropertyKey

private const val BUNDLE = "messages.PascalBundle"

/**
 * Message bundle for the plugin. `object` is fine here — it is a utility, not a
 * class instantiated by the platform via plugin.xml (CLAUDE.md §6.6).
 */
object PascalBundle : DynamicBundle(BUNDLE) {
    @JvmStatic
    fun message(
        @PropertyKey(resourceBundle = BUNDLE) key: String,
        vararg params: Any,
    ): String = getMessage(key, *params)
}
