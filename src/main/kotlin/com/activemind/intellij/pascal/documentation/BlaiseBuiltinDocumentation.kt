package com.activemind.intellij.pascal.documentation

import com.activemind.intellij.pascal.resolve.BlaiseBuiltins
import com.activemind.intellij.pascal.util.toPascalKey

/**
 * Quick Documentation for the names Blaise provides without a declaration (ADR-0005): the cards of
 * [PascalBuiltinDocumentation] describe Free Pascal, and the same name is another thing here — `Int` is a type,
 * `MaxInt` is 64 bits wide, `Pos` counts from zero.
 *
 * **Every sentence was measured on Blaise 0.16.2** (2026-12-10) by compiling and running a program: sizes with
 * `SizeOf`, values by printing them. A name of [BlaiseBuiltins] that was not measured has no card rather than
 * a guessed one; signatures show how the name is called, not types nobody read from the compiler.
 */
object BlaiseBuiltinDocumentation {

    private class Entry(val kind: String, val signature: String, val description: String)

    private val ENTRIES: Map<String, Entry> = buildMap {
        fun type(name: String, description: String) = put(name.toPascalKey(), Entry("type", "type $name", description))
        fun routine(name: String, signature: String, description: String) = put(name.toPascalKey(), Entry("routine", signature, description))
        fun constant(name: String, signature: String, description: String) = put(name.toPascalKey(), Entry("constant", signature, description))
        fun statement(name: String, signature: String, description: String) = put(name.toPascalKey(), Entry("statement", signature, description))

        // ---- types (SizeOf, linux-x86_64)
        type("Int", "Signed integer, 8 bytes on linux-x86_64. Free Pascal's `Integer` does not exist in Blaise.")
        type("UInt", "Unsigned integer, 8 bytes on linux-x86_64.")
        type("Int8", "Signed 8-bit integer; `Low(Int8)` is -128.")
        type("Int16", "Signed 16-bit integer.")
        type("Int32", "Signed 32-bit integer; `High(Int32)` is 2147483647.")
        type("Int64", "Signed 64-bit integer.")
        type("UInt8", "Unsigned 8-bit integer.")
        type("UInt16", "Unsigned 16-bit integer.")
        type("UInt32", "Unsigned 32-bit integer.")
        type("UInt64", "Unsigned 64-bit integer.")
        type("Byte", "One byte, unsigned.")
        type("Float", "Floating point, 8 bytes. Free Pascal's `Double` does not exist in Blaise.")
        type("Float32", "Floating point, 4 bytes.")
        type("Float64", "Floating point, 8 bytes.")
        type("Boolean", "`True` or `False`, one byte.")
        type("Pointer", "Untyped pointer, 8 bytes on linux-x86_64.")
        type("PChar", "Pointer to a C string, 8 bytes on linux-x86_64.")
        type("string", "A string of bytes, indexed from zero: `S[0]` is the first byte, and it is a number (104 for 'hello'), since Blaise has no `Char` type.")

        // ---- routines
        routine("WriteLn", "WriteLn(Args...)", "Writes the arguments to standard output and ends the line.")
        routine("Write", "Write(Args...)", "Writes the arguments to standard output.")
        routine("Length", "Length(S | A)", "Number of bytes in a string or of elements in an array.")
        routine("SetLength", "SetLength(A, NewLength)", "Resizes a dynamic array; its indices then run from 0 to NewLength - 1.")
        routine("High", "High(A | T)", "The last index of an array, or the largest value of a type: `High(Int32)` is 2147483647.")
        routine("Low", "Low(A | T)", "The first index of an array — 0 for a dynamic array — or the smallest value of a type.")
        routine("SizeOf", "SizeOf(T)", "The size of a type in bytes.")
        routine("Ord", "Ord(X)", "The ordinal value: `Ord('A')` is 65.")
        routine("Chr", "Chr(N)", "The one-character string with that code: `Chr(66)` is 'B'.")
        routine("Abs", "Abs(X)", "The absolute value.")
        routine("Round", "Round(X)", "Rounds to the nearest integer, halves to even: `Round(2.5)` is 2.")
        routine("Trunc", "Trunc(X)", "Drops the fraction: `Trunc(2.9)` is 2.")
        routine("Ceil", "Ceil(X)", "The smallest integer not below X: `Ceil(1.2)` is 2.")
        routine("Floor", "Floor(X)", "The largest integer not above X: `Floor(1.8)` is 1.")
        routine("Sqrt", "Sqrt(X)", "The square root.")
        routine("Succ", "Succ(X)", "The next value: `Succ(1)` is 2.")
        routine("Pred", "Pred(X)", "The previous value: `Pred(1)` is 0.")
        routine("Inc", "Inc(X[, N])", "Adds 1, or N, to a variable.")
        routine("Dec", "Dec(X[, N])", "Subtracts 1, or N, from a variable.")
        routine("Pos", "Pos(Sub, S)", "Where Sub starts in S, **counted from zero**: `Pos('b', 'abc')` is 1.")
        routine("PosEx", "PosEx(Sub, S, From)", "Like `Pos`, searching from the zero-based index From: `PosEx('l', 'hello', 3)` is 3.")
        routine("Copy", "Copy(S, Index, Count)", "Count bytes of S from the **zero-based** Index: `Copy('abcd', 2, 2)` is 'cd'.")
        routine("Delete", "Delete(S, Index, Count)", "Removes Count bytes from S at the zero-based Index: `Delete(S, 0, 1)` turns 'hello' into 'ello'.")
        routine("Concat", "Concat(A, B)", "The two strings joined.")
        routine("UpperCase", "UpperCase(S)", "S in upper case.")
        routine("LowerCase", "LowerCase(S)", "S in lower case.")
        routine("Trim", "Trim(S)", "S without leading and trailing blanks.")
        routine("IntToStr", "IntToStr(N)", "The decimal text of an integer.")
        routine("Int64ToStr", "Int64ToStr(N)", "The decimal text of an `Int64`.")
        routine("UInt64ToStr", "UInt64ToStr(N)", "The decimal text of a `UInt64`.")
        routine("StrToInt", "StrToInt(S)", "The integer a decimal text stands for.")
        routine("StrToInt64", "StrToInt64(S)", "The `Int64` a decimal text stands for.")
        routine("DoubleToStr", "DoubleToStr(X)", "The text of a floating-point value: `DoubleToStr(1.5)` is '1.5'.")
        routine("StrToDouble", "StrToDouble(S)", "The floating-point value a text stands for.")
        routine("Format", "Format(Pattern, [Args])", "Fills the pattern's placeholders from the bracketed list: `Format('%d-%s', [1, 'x'])` is '1-x'.")
        routine("CompareStr", "CompareStr(A, B)", "Negative, zero or positive as A sorts before, with or after B; case matters. `CompareStr('a', 'b')` is -1.")
        routine("CompareText", "CompareText(A, B)", "Like `CompareStr`, ignoring case: `CompareText('A', 'a')` is 0.")
        routine("SameText", "SameText(A, B)", "Whether the two strings are equal ignoring case.")
        routine("OrdAt", "OrdAt(S, Index)", "The byte of S at the zero-based Index: `OrdAt('hello', 1)` is 101.")
        routine("ExtractFileName", "ExtractFileName(Path)", "The last component: 'b.txt' for '/a/b.txt'.")
        routine("ExtractFileExt", "ExtractFileExt(Path)", "The extension with its dot: '.txt' for '/a/b.txt'.")
        routine("ExtractFilePath", "ExtractFilePath(Path)", "The directory with its trailing separator: '/a/' for '/a/b.txt'.")
        routine("ChangeFileExt", "ChangeFileExt(Path, Ext)", "The path with another extension: `ChangeFileExt('b.txt', '.md')` is 'b.md'.")
        routine("FileExists", "FileExists(Path)", "Whether a file is there.")
        routine("ParamCount", "ParamCount()", "The number of command-line arguments.")
        routine("Halt", "Halt(Code)", "Ends the program with that exit code.")
        routine("Assigned", "Assigned(X)", "Whether a pointer, an object, an interface or a routine value is not `nil`. The literal `nil` itself is refused.")
        routine("Supports", "Supports(Obj, IFoo)", "Whether the object implements the interface.")
        routine("GetMem", "P := GetMem(Size)", "Allocates Size bytes. A function in Blaise: its result is assigned, `GetMem(P, Size)` is an error.")
        routine("FreeMem", "FreeMem(P)", "Releases memory obtained with `GetMem`.")
        routine("FillChar", "FillChar", "Not available in Blaise, which has no `Char` type: the compiler says to use `FillByte`.")

        // ---- statements
        statement("Exit", "Exit; | Exit(Value);", "Leaves the routine, optionally with the function's result. A statement, not a call: `Exit()` is an error.")
        statement("Break", "Break;", "Leaves the innermost loop. A statement, not a call: `Break()` is an error.")
        statement("Continue", "Continue;", "Goes to the next iteration of the innermost loop. A statement, not a call: `Continue()` is an error.")

        // ---- constants
        constant("True", "const True", "The Boolean truth value.")
        constant("False", "const False", "The Boolean false value.")
        constant("MaxInt", "const MaxInt = 9223372036854775807", "The largest `Int`: 64 bits wide, unlike Free Pascal's.")
        constant("LineEnding", "const LineEnding", "The line terminator of the target; one byte on Linux.")
        constant("DirectorySeparator", "const DirectorySeparator", "The path separator of the target: '/' on Linux.")
        constant("TargetOS", "const TargetOS", "The operating system compiled for: 'linux' on the host target.")
        constant("TargetCPU", "const TargetCPU", "The processor compiled for: 'x86_64' on the host target.")
        constant("Result", "Result: <function result type>", "The implicit variable holding a function's return value.")
        constant("Self", "Self: <the enclosing class>", "Inside a method, the instance it was called on.")
    }

    /** The names that have a card, for the test that keeps them inside [BlaiseBuiltins]. */
    val DOCUMENTED: Set<String> get() = ENTRIES.keys

    /** The documentation html for one of Blaise's own names, or null when it has no measured card. */
    fun render(name: String): String? {
        val entry = ENTRIES[name.toPascalKey()] ?: return null
        return builtinCardHtml(entry.signature, entry.description, entry.kind, BlaiseBuiltins.presentable(name))
    }
}
