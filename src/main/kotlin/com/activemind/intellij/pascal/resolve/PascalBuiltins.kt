package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.util.toPascalKey

/**
 * Symbols the compiler provides without any `uses` clause (CLAUDE.md §12.7).
 *
 * **Every name here was verified by compiling with it**, in `{$mode objfpc}` against fpc 3.2.3, in a
 * program with no `uses` clause at all. That matters more than it sounds: `IntToStr` and `StrToInt` feel
 * like intrinsics and are not — they live in `SysUtils`, and listing them would have made the plugin
 * silently accept code the compiler rejects.
 *
 * This is the documented minimal set §12.7 asks for in the absence of a toolchain-derived one. It is
 * versioned so that a future provider reading the RTL of the *configured* compiler can replace it and
 * invalidate anything cached from it.
 *
 * The set is deliberately conservative in one direction only: a missing name costs a false "unresolved"
 * warning, so anything doubtful was checked rather than guessed, and nothing was added on the strength of
 * looking familiar.
 */
object PascalBuiltins {

    /**
     * Increment when the contents change.
     *
     * Anything derived from these sets — cached resolutions, inspection results — must be invalidated when
     * the set changes, or a name will keep being reported as unresolved after it has been added.
     */
    const val VERSION: Int = 1

    /** Primitive and predefined types. */
    val TYPES: Set<String> = setOf(
        "integer", "cardinal", "byte", "word", "longint", "longword", "int64", "qword",
        "shortint", "smallint", "nativeint", "nativeuint",
        "single", "double", "extended", "real", "comp", "currency",
        "boolean", "bytebool", "wordbool", "longbool",
        "char", "widechar", "ansichar", "pchar", "pansichar", "pwidechar",
        "string", "ansistring", "widestring", "unicodestring", "shortstring", "rawbytestring",
        "pointer", "variant", "olevariant", "text", "file", "tobject", "tclass",
        "textfile", "thandle", "sizeint", "ptrint", "ptruint", "valreal",
    )

    /**
     * Intrinsic routines, all confirmed to compile with no `uses`.
     *
     * `New`/`Dispose` are included: the probe for them failed only because an untyped `Pointer` cannot be
     * allocated that way, not because the routines are absent.
     */
    val ROUTINES: Set<String> = setOf(
        "writeln", "write", "readln", "read",
        "length", "setlength", "copy", "pos", "concat", "insert", "delete",
        "inc", "dec", "ord", "chr", "abs", "sqr", "sqrt", "ln", "exp",
        "round", "trunc", "frac", "int", "odd", "pred", "succ",
        "high", "low", "sizeof", "assigned", "new", "dispose",
        "exit", "halt", "break", "continue",
        "str", "val", "upcase", "lowercase",
        "random", "randomize", "assert",
        "include", "exclude", "fillchar", "move",
        "hi", "lo", "swap", "eof", "eoln",
        "getmem", "freemem", "reallocmem",
        "close", "reset", "rewrite", "append", "assign", "flush", "erase", "rename",
        "seek", "filepos", "filesize", "blockread", "blockwrite", "truncate",
    )

    /** Predefined constants and values. */
    val CONSTANTS: Set<String> = setOf(
        "true", "false", "maxint", "maxlongint", "pi",
    )

    /**
     * Names that exist only inside a particular construct.
     *
     * `Result` is in scope in any function; `Self` in any method. They are listed separately because a
     * check that is *context aware* could reject them elsewhere — today they are simply accepted, which
     * errs toward silence, as §17.2 requires of anything feeding an inspection.
     */
    val CONTEXTUAL: Set<String> = setOf("result", "self")

    private val ALL: Set<String> = TYPES + ROUTINES + CONSTANTS + CONTEXTUAL

    /** Whether [name] is provided by the compiler itself. Case-insensitive, as Pascal is. */
    fun isBuiltin(name: String): Boolean = name.toPascalKey() in ALL

    /** Every builtin name, for completion. Lower-cased keys; presentation casing is the caller's business. */
    fun allNames(): Set<String> = ALL
}
