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

/**
 * An ancestor mention reduced to the bare type name, in the casing the author wrote.
 *
 * A heritage clause is `ancestorRef ::= SPECIALIZE? qualifiedName typeArguments?`, so the text a stub
 * records is whatever was typed: `TObject`, `Classes.TStream`, `specialize TList<Integer>`. Two
 * different callers need that reduced — an index needs a key, a view needs a label — and they must
 * reduce it identically or a node will be drawn under one name and filed under another.
 *
 * The order of the two reductions is load-bearing. Type arguments come off **first**, because
 * `TList<SysUtils.TFoo>` would otherwise have its last dotted segment taken from the argument and come
 * out as `TFoo>`: the wrong type, with a bracket in it. Returns an empty string for text that names
 * nothing, which callers drop rather than index or draw.
 */
fun String.toPascalAncestorName(): String {
    val withoutSpecialize = trim().let { text ->
        // A whole word, not a prefix: stripping `specialize` as a prefix would turn
        // `TSpecializeThing` into `Thing` and file the subclass under a key nobody looks up.
        val firstWord = text.takeWhile { !it.isWhitespace() }
        if (firstWord.toPascalKey() == "specialize") text.drop(firstWord.length).trim() else text
    }
    return withoutSpecialize
        .substringBefore('<')
        .trim()
        .substringAfterLast('.')
        .trim()
}

/** The index key an ancestor mention contributes to: [toPascalAncestorName], normalised. */
fun String.toPascalAncestorKey(): String = toPascalAncestorName().toPascalKey()
