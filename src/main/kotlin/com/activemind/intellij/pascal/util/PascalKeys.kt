package com.activemind.intellij.pascal.util

import java.util.Locale

/**
 * The single canonical way to normalise a Pascal name (CLAUDE.md §11.3).
 *
 * Pascal is case-insensitive, so every index key and every name comparison must go through this
 * function.
 *
 * `Locale.ROOT` is explicit rather than merely defensive. Kotlin's no-argument `lowercase()` already
 * normalises with `Locale.ROOT`, so it is safe — the trap is the locale-SENSITIVE forms,
 * `lowercase(Locale.getDefault())` and Java's `String.toLowerCase()`. Under a Turkish locale those
 * map `I` to the dotless `ı`, so `INDEX` and `index` would produce different keys and cross-unit
 * lookups would fail on Turkish machines only. Naming the locale here states the requirement instead
 * of relying on a reader knowing which of the three overloads is the dangerous one.
 * `PascalKeysTest` pins this down by setting a Turkish default locale.
 *
 * The original casing is never lost — it is kept in the PSI for rendering and rename.
 */
fun String.toPascalKey(): String = lowercase(Locale.ROOT)

/** Case-insensitive comparison of two Pascal names. */
fun pascalNamesEqual(a: String?, b: String?): Boolean =
    a != null && b != null && a.toPascalKey() == b.toPascalKey()
