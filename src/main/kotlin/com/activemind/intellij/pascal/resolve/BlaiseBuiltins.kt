package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.util.toPascalKey

/**
 * The names the Blaise compiler provides by itself (ADR-0005): Blaise has no `System` unit, so what Free
 * Pascal's RTL declares is here the compiler's own — and it is a different list. `Integer`, `Cardinal`,
 * `Char`, `Double` are unknown types in Blaise; `Int32`, `UInt8`, `Float64` are unknown to Free Pascal.
 *
 * **Every name was put to `blaise --check` 0.16.2** (2026-12-07) in a program with no `uses` clause; the
 * candidates came from the compiler's own symbol table (`rtl-src/uSymbolTable.pas`) and from Free Pascal's
 * list, and whatever answered "Unknown type" / "Undeclared …" is not here. `BlaiseIntegrationTest` repeats
 * the measurement in both directions when `BLAISE_EXECUTABLE` is set. `Min`, `Max`, `Random`, `Ln`, `Exp`,
 * `Frac` are deliberately absent: Blaise says "it is in unit Math: add 'uses Math'".
 */
object BlaiseBuiltins : PascalBuiltinNames {

    private val TYPE_NAMES = listOf(
        "Boolean", "Byte", "Float", "Float32", "Float64", "IInterface", "Int", "Int8", "Int16", "Int32", "Int64",
        "PChar", "Pointer", "string", "TClass", "TCustomAttribute", "TMethod", "TObject", "TVarRec",
        "UInt", "UInt8", "UInt16", "UInt32", "UInt64",
    )

    private val ROUTINE_NAMES = listOf(
        "Abs", "AppendFile", "Assigned", "Ceil", "ChangeFileExt", "Chr", "ClassCreate", "CompareStr", "CompareText",
        "Concat", "Copy", "CurrentExceptionMessage", "Dec", "Delete", "DeleteFile", "DirectoryExists", "DoubleToStr",
        "Exclude", "ExcludeTrailingPathDelimiter", "Exec", "ExtractFileDir", "ExtractFileExt", "ExtractFileName",
        "ExtractFilePath", "FileAge", "FileExists", "FillByte", "FillChar", "Floor", "ForceDirectories", "Format",
        "FreeMem", "GetCurrentDir", "GetEnvironmentVariable", "GetEnvVar", "GetMem", "GetProcessID", "GetTempDir",
        "GetTempFileName", "Halt", "High", "Inc", "Include", "IncludeTrailingPathDelimiter", "Insert", "Int64ToStr",
        "IntToStr", "Length", "ListDir", "Low", "LowerCase", "MethodAddress", "Move", "Ord", "OrdAt", "ParamCount",
        "ParamStr", "Pos", "PosEx", "Pred", "ProcessAddArg", "ProcessCreate", "ProcessExecute", "ProcessExitCode",
        "ProcessFree", "ProcessReadOutput", "ProcessRunning", "ProcessSetExe", "ProcessWaitOnExit", "ReadFile",
        "ReallocMem", "RemoveDir", "RenameFile", "Round", "SameText", "SetCurrentDir", "SetLength", "SingleToStr",
        "SizeOf", "Sleep", "Sqrt", "StrToDouble", "StrToInt", "StrToInt64", "Succ", "Supports", "Trim", "Trunc",
        "UInt64ToStr",
        "UpCase", "UpperCase", "Write", "WriteFile", "WriteLn", "ZeroMem",
        // statements in Blaise, names to the editor
        "Exit", "Break", "Continue",
    )

    private val CONSTANT_NAMES = listOf(
        "True", "False", "MaxInt", "DirectorySeparator", "LineEnding", "PathSeparator", "StdErr", "TargetCPU",
        "TargetOS", "vtAnsiString", "vtBoolean", "vtEnum", "vtExtended", "vtInt64", "vtInteger", "vtObject", "vtPointer",
    )

    private val CONTEXTUAL_NAMES = listOf("Result", "Self")

    /** Normalised, for the tests that measure the list against the compiler. */
    val TYPES: Set<String> = TYPE_NAMES.mapTo(LinkedHashSet()) { it.toPascalKey() }
    val ROUTINES: Set<String> = ROUTINE_NAMES.mapTo(LinkedHashSet()) { it.toPascalKey() }
    val CONSTANTS: Set<String> = CONSTANT_NAMES.mapTo(LinkedHashSet()) { it.toPascalKey() }

    private val PRESENTATION: Map<String, String> =
        (TYPE_NAMES + ROUTINE_NAMES + CONSTANT_NAMES + CONTEXTUAL_NAMES).associateBy { it.toPascalKey() }

    override fun isBuiltin(name: String): Boolean = name.toPascalKey() in PRESENTATION

    override fun presentableNames(): List<String> = PRESENTATION.values.sorted()

    override fun presentable(name: String): String = PRESENTATION[name.toPascalKey()] ?: name
}
