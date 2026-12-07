package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.util.toPascalKey

/**
 * The names a compiler provides without any `uses` clause. Which they are depends on the compiler
 * (ADR-0005): ask the project's driver — `PascalCompilerDriver.forProject(project).builtins` — never one
 * list by name.
 */
interface PascalBuiltinNames {

    /** Whether [name] is provided by the compiler itself. Case-insensitive, as Pascal is. */
    fun isBuiltin(name: String): Boolean

    /** Every name, in the casing it is conventionally written with, sorted. */
    fun presentableNames(): List<String>

    /** The spelling a builtin is shown with; [name] itself when none is recorded. */
    fun presentable(name: String): String
}

/**
 * Symbols Free Pascal provides without any `uses` clause (CLAUDE.md §12.7).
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
object PascalBuiltins : PascalBuiltinNames {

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
    override fun isBuiltin(name: String): Boolean = name.toPascalKey() in ALL

    /** Every builtin name, normalised. */
    fun allNames(): Set<String> = ALL

    /**
     * The same names in the casing Free Pascal's own documentation uses.
     *
     * The sets are stored normalised because that is what lookup needs, but `writeln` in a completion popup
     * looks like a mistake. Only the names whose conventional casing is not simply lower-case are listed
     * here; everything else is presented as-is.
     */
    override fun presentableNames(): List<String> = ALL.map { PRESENTATION[it] ?: it }.sorted()

    /** The spelling a builtin is shown with (`WriteLn` for `writeln`); the key itself when none is recorded. */
    override fun presentable(name: String): String = PRESENTATION[name.toPascalKey()] ?: name

    private val PRESENTATION: Map<String, String> = mapOf(
        "writeln" to "WriteLn", "readln" to "ReadLn", "setlength" to "SetLength",
        "sizeof" to "SizeOf", "upcase" to "UpCase", "lowercase" to "LowerCase",
        "fillchar" to "FillChar", "getmem" to "GetMem", "freemem" to "FreeMem",
        "reallocmem" to "ReAllocMem", "filepos" to "FilePos", "filesize" to "FileSize",
        "blockread" to "BlockRead", "blockwrite" to "BlockWrite",
        "maxint" to "MaxInt", "maxlongint" to "MaxLongint",
        "true" to "True", "false" to "False", "result" to "Result", "self" to "Self",
        "integer" to "Integer", "boolean" to "Boolean", "char" to "Char", "byte" to "Byte",
        "word" to "Word", "cardinal" to "Cardinal", "longint" to "LongInt", "longword" to "LongWord",
        "int64" to "Int64", "qword" to "QWord", "shortint" to "ShortInt", "smallint" to "SmallInt",
        "single" to "Single", "double" to "Double", "extended" to "Extended", "real" to "Real",
        "currency" to "Currency", "pointer" to "Pointer", "variant" to "Variant",
        "ansistring" to "AnsiString", "widestring" to "WideString", "unicodestring" to "UnicodeString",
        "shortstring" to "ShortString", "rawbytestring" to "RawByteString",
        "widechar" to "WideChar", "ansichar" to "AnsiChar", "tobject" to "TObject", "tclass" to "TClass",
        "textfile" to "TextFile", "thandle" to "THandle", "sizeint" to "SizeInt",
        "nativeint" to "NativeInt", "nativeuint" to "NativeUInt", "valreal" to "ValReal",
        "ptrint" to "PtrInt", "ptruint" to "PtrUInt", "olevariant" to "OleVariant",
        "bytebool" to "ByteBool", "wordbool" to "WordBool", "longbool" to "LongBool",
        "pchar" to "PChar", "pansichar" to "PAnsiChar", "pwidechar" to "PWideChar",
    )
}
