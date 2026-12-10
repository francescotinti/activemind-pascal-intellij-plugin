package com.activemind.intellij.pascal.documentation

import com.activemind.intellij.pascal.resolve.PascalBuiltins
import com.activemind.intellij.pascal.util.toPascalKey

/**
 * Quick Documentation for the names the compiler provides without a declaration (1.33.0, asked for by the user:
 * `Ctrl+B` on `WriteLn` can go nowhere, `Ctrl+Q` can at least say what it is).
 *
 * The entries mirror `PascalBuiltins`: a routine, type or constant is documented here only when it is in that
 * table (`PascalBuiltinDocumentationTest` checks the two stay aligned), and only shown when the name does not
 * resolve to a real declaration — `Abs` and `Pi` are real routines in `mathh.inc` once the FPC sources are
 * configured, and then the RTL's own text wins. Signatures follow the Free Pascal reference manual for the
 * `objfpc` mode; an intrinsic with several forms shows the general one.
 */
object PascalBuiltinDocumentation {

    private class Entry(val kind: String, val signature: String, val description: String)

    private val ENTRIES: Map<String, Entry> = buildMap {
        fun type(name: String, description: String) = put(name.toPascalKey(), Entry("type", "type $name", description))
        fun routine(name: String, signature: String, description: String) = put(name.toPascalKey(), Entry("intrinsic routine", signature, description))
        fun constant(name: String, signature: String, description: String) = put(name.toPascalKey(), Entry("constant", signature, description))

        // ---- types
        type("Integer", "Signed integer. 16-bit in the default and `tp` modes, 32-bit (`LongInt`) in `objfpc` and `delphi` modes, where `ObjPas` redefines it.")
        type("Cardinal", "Unsigned 32-bit integer, 0 .. 4 294 967 295 (`LongWord`).")
        type("Byte", "Unsigned 8-bit integer, 0 .. 255.")
        type("Word", "Unsigned 16-bit integer, 0 .. 65 535.")
        type("LongInt", "Signed 32-bit integer, −2 147 483 648 .. 2 147 483 647.")
        type("LongWord", "Unsigned 32-bit integer, 0 .. 4 294 967 295.")
        type("Int64", "Signed 64-bit integer.")
        type("QWord", "Unsigned 64-bit integer.")
        type("ShortInt", "Signed 8-bit integer, −128 .. 127.")
        type("SmallInt", "Signed 16-bit integer, −32 768 .. 32 767.")
        type("NativeInt", "Signed integer the size of a pointer on the target: 32 or 64 bits (`PtrInt`).")
        type("NativeUInt", "Unsigned integer the size of a pointer on the target (`PtrUInt`).")
        type("Single", "IEEE single-precision floating point, 4 bytes, about 7 significant digits.")
        type("Double", "IEEE double-precision floating point, 8 bytes, about 15 significant digits.")
        type("Extended", "Extended-precision floating point: 10 bytes on x86, an alias of `Double` on targets without an 80-bit FPU type.")
        type("Real", "Floating point in the platform's native precision; `Double` on all current targets.")
        type("Comp", "64-bit integer stored in the FPU: whole numbers only, no fractional part.")
        type("Currency", "Fixed-point decimal with four decimal places, stored in a scaled 64-bit integer.")
        type("Boolean", "`True` or `False`, one byte; the result type of every comparison.")
        type("ByteBool", "Boolean the size of a `Byte`, where any non-zero value is `True` (C compatibility).")
        type("WordBool", "Boolean the size of a `Word`, where any non-zero value is `True`.")
        type("LongBool", "Boolean the size of a `LongInt`, where any non-zero value is `True` (Windows API compatibility).")
        type("Char", "One character; an alias of `AnsiChar` (8-bit) unless `{\$modeswitch unicodestrings}` is on.")
        type("WideChar", "One UTF-16 code unit, 16 bits.")
        type("AnsiChar", "One 8-bit character, 0 .. 255.")
        type("PChar", "Pointer to a null-terminated string of `Char`.")
        type("PAnsiChar", "Pointer to a null-terminated string of `AnsiChar`.")
        type("PWideChar", "Pointer to a null-terminated string of `WideChar`.")
        type("String", "The default string type: `ShortString` by default and under `{\$H-}`, `AnsiString` under `{\$H+}`, `UnicodeString` with `{\$modeswitch unicodestrings}`.")
        type("AnsiString", "Reference-counted 8-bit string with no length limit, carrying a code page.")
        type("WideString", "COM-compatible 16-bit string; reference-counted on non-Windows targets.")
        type("UnicodeString", "Reference-counted UTF-16 string with no length limit.")
        type("ShortString", "Length-prefixed string of at most 255 `AnsiChar`, stored in place; `string[N]` declares one with a smaller limit.")
        type("RawByteString", "An `AnsiString` with no code page attached (`CP_NONE`): takes any 8-bit string without conversion.")
        type("Pointer", "Untyped pointer; assignable to and from any pointer type, incrementable in bytes.")
        type("Variant", "A value whose type is decided at run time; requires the `Variants` unit for most operations.")
        type("OleVariant", "A `Variant` restricted to the types COM can marshal.")
        type("Text", "A text file: lines read with `ReadLn` and written with `WriteLn`. `Input`, `Output` and `StdErr` are of this type.")
        type("File", "An untyped file, read and written in blocks with `BlockRead`/`BlockWrite`; `file of T` is a typed file of records.")
        type("TObject", "The root of the class hierarchy: `Create`, `Destroy`, `Free`, `ClassName`, `ClassType`, `InheritsFrom`, … Declared in the `System` unit (`objpash.inc`); every class without an ancestor clause descends from it.")
        type("TClass", "The class reference type `class of TObject`: a variable that holds a class, as `Obj.ClassType` returns.")
        type("TextFile", "An alias of `Text`.")
        type("THandle", "An operating-system handle; an integer of the platform's handle size.")
        type("SizeInt", "Signed integer able to hold any size or count the target can address.")
        type("PtrInt", "Signed integer the size of a pointer.")
        type("PtrUInt", "Unsigned integer the size of a pointer.")
        type("ValReal", "The widest floating-point type the target supports, used by `Val`, `Str` and the math routines.")

        // ---- routines
        routine("WriteLn", "procedure WriteLn([var F: Text;] Args...)", "Writes the arguments to a text file (`Output` when omitted) and ends the line. Each argument may carry a width and, for reals, a precision: `WriteLn(X:8:2)`.")
        routine("Write", "procedure Write([var F: Text;] Args...)", "Writes the arguments to a text file (`Output` when omitted) without ending the line; same formatting as `WriteLn`.")
        routine("ReadLn", "procedure ReadLn([var F: Text;] Vars...)", "Reads the variables from a text file (`Input` when omitted) and skips the rest of the line.")
        routine("Read", "procedure Read([var F: Text;] Vars...)", "Reads the variables from a text file (`Input` when omitted), stopping after the last one without consuming the line end.")
        routine("Length", "function Length(S: string | A: array): SizeInt", "Number of characters in a string or elements in an array; 0 for an empty dynamic array or `nil`.")
        routine("SetLength", "procedure SetLength(var S: string | var A: dynamic array; NewLength: SizeInt [, ...])", "Resizes a string or dynamic array, keeping its contents; a multi-dimensional array takes one length per dimension.")
        routine("Copy", "function Copy(S: string | A: array; Index, Count: SizeInt)", "Returns `Count` characters or elements starting at `Index` (1-based for strings, 0-based for arrays); fewer when the source is shorter.")
        routine("Pos", "function Pos(Sub, S: string [; Offset: SizeInt]): SizeInt", "Position of the first occurrence of `Sub` in `S`, 1-based, or 0 when absent; the search starts at `Offset` when given.")
        routine("Concat", "function Concat(S1, S2, ...: string): string", "Concatenates its string arguments; equivalent to the `+` operator.")
        routine("Insert", "procedure Insert(Source: string; var S: string; Index: SizeInt)", "Inserts `Source` into `S` at position `Index` (1-based). Also inserts an element into a dynamic array.")
        routine("Delete", "procedure Delete(var S: string; Index, Count: SizeInt)", "Removes `Count` characters from `S` starting at `Index` (1-based). Also removes elements from a dynamic array.")
        routine("Inc", "procedure Inc(var X: ordinal [; N: ordinal])", "Increments an ordinal or pointer variable by 1 or by `N`; a pointer moves by `N` elements of its target type.")
        routine("Dec", "procedure Dec(var X: ordinal [; N: ordinal])", "Decrements an ordinal or pointer variable by 1 or by `N`.")
        routine("Ord", "function Ord(X: ordinal): Integer", "The ordinal value of an enumerated, character or boolean value.")
        routine("Chr", "function Chr(B: Byte): Char", "The character with ordinal value `B`.")
        routine("Abs", "function Abs(X: numeric): numeric", "Absolute value, of the argument's own type.")
        routine("Sqr", "function Sqr(X: numeric): numeric", "The square of `X`.")
        routine("Sqrt", "function Sqrt(X: real): real", "The square root of `X`; a run-time error for a negative argument.")
        routine("Ln", "function Ln(X: real): real", "The natural logarithm of `X`; `X` must be positive.")
        routine("Exp", "function Exp(X: real): real", "`e` raised to the power `X`.")
        routine("Round", "function Round(X: real): Int64", "Rounds to the nearest integer, halves to the even neighbour (banker's rounding).")
        routine("Trunc", "function Trunc(X: real): Int64", "The integer part of `X`, truncated toward zero.")
        routine("Frac", "function Frac(X: real): real", "The fractional part of `X`: `X - Int(X)`.")
        routine("Int", "function Int(X: real): real", "The integer part of `X` as a real, truncated toward zero.")
        routine("Odd", "function Odd(X: integer): Boolean", "`True` when `X` is odd.")
        routine("Pred", "function Pred(X: ordinal): ordinal", "The predecessor of an ordinal value.")
        routine("Succ", "function Succ(X: ordinal): ordinal", "The successor of an ordinal value.")
        routine("High", "function High(T: ordinal type | A: array | S: string)", "The highest value of an ordinal type, or the highest index of an array or string.")
        routine("Low", "function Low(T: ordinal type | A: array | S: string)", "The lowest value of an ordinal type, or the lowest index of an array or string (0 for dynamic arrays, 1 for strings).")
        routine("SizeOf", "function SizeOf(X: variable | type): SizeInt", "The storage size in bytes of a variable or a type, decided at compile time.")
        routine("Assigned", "function Assigned(P: pointer | class | procedure variable): Boolean", "`True` when the pointer, object reference or procedural variable is not `nil`.")
        routine("New", "procedure New(var P: ^T [; Constructor])", "Allocates memory for a variable of the pointer's target type and stores its address in `P`; for an `object`, optionally calls a constructor.")
        routine("Dispose", "procedure Dispose(P: ^T [; Destructor])", "Frees memory allocated with `New`; for an `object`, optionally calls a destructor first.")
        routine("Exit", "procedure Exit([Value])", "Leaves the current routine, optionally setting the function result; in the main block, ends the program.")
        routine("Halt", "procedure Halt([ExitCode: Integer])", "Ends the program with the given exit code (0 when omitted), after running the units' finalization sections.")
        routine("Break", "procedure Break", "Leaves the innermost `for`, `while` or `repeat` loop.")
        routine("Continue", "procedure Continue", "Skips to the next iteration of the innermost loop.")
        routine("Str", "procedure Str(X [: Width [: Decimals]]; var S: string)", "Converts a number to its textual form into `S`, with the same width and precision formatting as `Write`.")
        routine("Val", "procedure Val(S: string; var V; var Code: Word)", "Parses `S` as a number into `V`; `Code` is 0 on success, or the 1-based position of the first invalid character.")
        routine("UpCase", "function UpCase(C: Char): Char", "The upper-case form of an ASCII letter; other characters unchanged. Also accepts a string.")
        routine("LowerCase", "function LowerCase(C: Char | S: string)", "The lower-case form of an ASCII letter or of every ASCII letter in a string.")
        routine("Random", "function Random([Range: LongInt]): LongInt | Extended", "A pseudo-random number: in `0 .. Range-1` with an argument, in `[0, 1)` as a real without one. Seeded by `RandSeed`; call `Randomize` first for a varying sequence.")
        routine("Randomize", "procedure Randomize", "Seeds the generator used by `Random` from the clock.")
        routine("Assert", "procedure Assert(Expr: Boolean [; Message: string])", "Raises `EAssertionFailed` (or calls the assert error handler) when `Expr` is `False`; compiled out unless `{\$C+}`/`{\$ASSERTIONS ON}`.")
        routine("Include", "procedure Include(var S: set; Element)", "Adds an element to a set variable.")
        routine("Exclude", "procedure Exclude(var S: set; Element)", "Removes an element from a set variable.")
        routine("FillChar", "procedure FillChar(var X; Count: SizeInt; Value: Byte | Char | Boolean)", "Fills `Count` bytes starting at `X` with `Value`. Does no bounds checking.")
        routine("Move", "procedure Move(const Source; var Dest; Count: SizeInt)", "Copies `Count` bytes from `Source` to `Dest`; the two may overlap. Does no bounds checking.")
        routine("Hi", "function Hi(X: Word | LongInt)", "The high byte of a `Word`, or the high word of a `LongInt`.")
        routine("Lo", "function Lo(X: Word | LongInt)", "The low byte of a `Word`, or the low word of a `LongInt`.")
        routine("Swap", "function Swap(X: Word | LongInt)", "Exchanges the two bytes of a `Word` or the two words of a `LongInt`.")
        routine("Eof", "function Eof([var F: file]): Boolean", "`True` at the end of a file (`Input` when omitted).")
        routine("Eoln", "function Eoln([var F: Text]): Boolean", "`True` at the end of the current line of a text file (`Input` when omitted).")
        routine("GetMem", "procedure GetMem(out P: Pointer; Size: PtrUInt) | function GetMem(Size: PtrUInt): Pointer", "Allocates `Size` bytes from the heap; released with `FreeMem`.")
        routine("FreeMem", "procedure FreeMem(P: Pointer [; Size: PtrUInt])", "Releases memory obtained with `GetMem`.")
        routine("ReAllocMem", "function ReAllocMem(var P: Pointer; Size: PtrUInt): Pointer", "Resizes a heap block, moving it when necessary and keeping its contents up to the smaller size.")
        routine("Close", "procedure Close(var F: file)", "Closes an open file, flushing buffered output.")
        routine("Reset", "procedure Reset(var F: file [; RecordSize: LongInt])", "Opens an existing file for reading (text) or for reading and writing (typed and untyped files, per `FileMode`).")
        routine("Rewrite", "procedure Rewrite(var F: file [; RecordSize: LongInt])", "Creates a file, or truncates an existing one, and opens it for writing.")
        routine("Append", "procedure Append(var F: Text)", "Opens an existing text file for writing at its end.")
        routine("Assign", "procedure Assign(var F: file; Name: string)", "Associates a file variable with a file name; the file is not opened until `Reset`, `Rewrite` or `Append`.")
        routine("Flush", "procedure Flush(var F: Text)", "Writes a text file's buffered output to the operating system.")
        routine("Erase", "procedure Erase(var F: file)", "Deletes the file associated with `F`, which must be closed.")
        routine("Rename", "procedure Rename(var F: file; NewName: string)", "Renames the file associated with `F`, which must be closed.")
        routine("Seek", "procedure Seek(var F: file; Position: Int64)", "Moves the file position of a typed or untyped file to record number `Position` (0-based).")
        routine("FilePos", "function FilePos(var F: file): Int64", "The current record position of a typed or untyped file, 0-based.")
        routine("FileSize", "function FileSize(var F: file): Int64", "The size of a typed or untyped file in records.")
        routine("BlockRead", "procedure BlockRead(var F: file; var Buf; Count: Int64 [; var Result: Int64])", "Reads up to `Count` records from an untyped file into `Buf`; `Result` receives how many were read.")
        routine("BlockWrite", "procedure BlockWrite(var F: file; const Buf; Count: Int64 [; var Result: Int64])", "Writes `Count` records from `Buf` to an untyped file; `Result` receives how many were written.")
        routine("Truncate", "procedure Truncate(var F: file)", "Cuts the file at the current position.")

        // ---- constants and contextual names
        constant("True", "const True: Boolean", "The boolean true value, ordinal 1.")
        constant("False", "const False: Boolean", "The boolean false value, ordinal 0.")
        constant("MaxInt", "const MaxInt: Integer", "The largest `Integer`: 32 767 in the default mode, 2 147 483 647 in `objfpc`/`delphi` modes.")
        constant("MaxLongInt", "const MaxLongInt = 2147483647", "The largest `LongInt`.")
        constant("Pi", "const Pi: Extended", "The circle constant π, 3.14159265358979323846.")
        constant("Result", "Result: <function result type>", "The implicit variable holding a function's return value; assign to it or read it anywhere in the body.")
        constant("Self", "Self: <the enclosing class>", "Inside a method, the instance it was called on; inside a class method, the class.")
    }

    /** The documentation html for a builtin, or null when [name] is not one. */
    fun render(name: String): String? {
        val entry = ENTRIES[name.toPascalKey()] ?: return null
        return builtinCardHtml(entry.signature, entry.description, entry.kind, PascalBuiltins.presentable(name))
    }
}

/** One card: signature, description, and the table that says there is no declaration to go to. */
internal fun builtinCardHtml(signature: String, description: String, kind: String, shown: String): String {
    fun String.escapeHtml(): String = replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")
    return buildString {
        run {
            append("<div class='definition'><pre>")
            append(signature.escapeHtml())
            append("</pre></div>")
            append("<div class='content'>")
            append(description.escapeHtml().replace(Regex("`([^`]+)`"), "<code>$1</code>"))
            append("</div>")
            append("<table class='sections'>")
            append("<tr><td valign='top' class='section'><p>Kind</td><td valign='top'>built-in ${kind}</td></tr>")
            append("<tr><td valign='top' class='section'><p>Name</td><td valign='top'>${shown.escapeHtml()}</td></tr>")
            append("<tr><td valign='top' class='section'><p>Declared</td><td valign='top'>by the compiler, without a unit: there is no declaration to go to</td></tr>")
            append("</table>")
        }
    }
}
