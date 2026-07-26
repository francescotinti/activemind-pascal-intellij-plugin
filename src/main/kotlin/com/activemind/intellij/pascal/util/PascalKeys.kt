package com.activemind.intellij.pascal.util

import java.util.Locale

/**
 * The single canonical way to normalise a Pascal name (CLAUDE.md §11.3).
 *
 * Pascal is case-insensitive, so every index key and every name comparison must go through this
 * function. `Locale.ROOT` is mandatory: under a Turkish locale `"INDEX".lowercase()` produces a
 * dotless "ı" and lookups would silently fail.
 *
 * The original casing is never lost — it is kept in the PSI for rendering and rename.
 */
fun String.toPascalKey(): String = lowercase(Locale.ROOT)

/** Case-insensitive comparison of two Pascal names. */
fun pascalNamesEqual(a: String?, b: String?): Boolean =
    a != null && b != null && a.toPascalKey() == b.toPascalKey()
