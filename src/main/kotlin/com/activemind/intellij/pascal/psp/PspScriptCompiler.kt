package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.resolve.PascalBuiltinNames
import com.activemind.intellij.pascal.resolve.PascalFileCompiler
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.project.Project

/**
 * Pascal Script as the server runs it: the compiler of every page (CLAUDE.md 0-bis 20).
 *
 * Its declarations are the server's ([PspServerApi]). Its builtins and keywords are below, and **every one
 * was measured** on 2026-12-10: one page per name, served by `pspd --dev` (server c089623, Pascal Script
 * 20c4c18); the candidates were everything `uPSCompiler.pas` registers plus Free Pascal's own list, and what
 * answered "Unknown identifier" or "Unknown type" is not here — `WriteLn`, `Format`, `TObject`, `Pointer`,
 * `Real`, `TDateTime`, `Odd`, `Random`, `Sqr`, `MaxInt`, `StringReplace`, `Exception` among them. Left out
 * although they compile: `StrGet`/`StrSet`/`WStrGet`/`WStrSet`/`VarArrayGet`/`VarArraySet`, which are what
 * Pascal Script turns `S[I]` into, not something a page writes; `StrGet2`, which compiles and then cannot be
 * loaded; and `Assigned`, which answered "Type mismatch" for the one argument tried. The probe pages and
 * their answers are in the work directory named in `.claude/rules/psp.md`.
 */
object PspScriptCompiler : PascalFileCompiler {

    override val builtins: PascalBuiltinNames = PspBuiltins

    override fun declarations(project: Project): List<PascalNamedElement> = PspServerApi.getInstance(project).declarations

    /**
     * One list and not two: a page has no `begin` of its own, declarations and statements are told apart by
     * the block they stand in, and the editor does not check which block that is. Without `raise`,
     * `inherited`, `uses`, `class` and the other words of the forms Pascal Script refuses
     * (`PspScriptSubsetAnnotator`): offering a word that is an error once written helps nobody.
     */
    override val keywords: List<String> = listOf(
        "begin", "end", "if", "then", "else", "case", "of", "for", "to", "downto", "while", "do", "repeat", "until",
        "with", "try", "except", "finally", "goto", "nil", "not", "and", "or", "xor", "div", "mod", "shl", "shr", "in",
        "const", "type", "var", "label", "procedure", "function", "forward", "record", "array", "set", "out",
    )
}

/** The names Pascal Script knows by itself, as the server builds it. See [PspScriptCompiler] for the measurement. */
object PspBuiltins : PascalBuiltinNames {

    private val TYPE_NAMES = listOf(
        "Byte", "Boolean", "LongBool", "WordBool", "ByteBool", "Char", "WideChar", "WideString", "UnicodeString",
        "AnsiString", "string", "NativeString", "AnyString", "ShortInt", "Word", "SmallInt", "LongInt", "LongWord",
        "Integer", "Cardinal", "Int64", "UInt64", "NativeInt", "NativeUInt", "Single", "Double", "Extended",
        "Currency", "PChar", "Variant", "TVariantArray", "TVarType", "TIFException", "IUnknown", "IInterface",
    )

    private val OTHER_NAMES = listOf(
        "IntToStr", "UIntToStr", "StrToInt", "StrToIntDef", "Copy", "Pos", "Delete", "Insert", "GetArrayLength",
        "SetArrayLength", "AnsiUpperCase", "AnsiLowerCase", "UpperCase", "LowerCase", "Trim", "Length", "SetLength",
        "Low", "High", "Dec", "Inc", "Include", "Exclude", "Sin", "Cos", "Sqrt", "Round", "Trunc", "Int", "Pi",
        "Abs", "StrToFloat", "FloatToStr", "PadL", "PadR", "PadZ", "Replicate", "StringOfChar", "varEmpty",
        "varNull", "varString", "varArray", "varByRef", "varTypeMask", "varSmallInt", "varInteger", "varSingle",
        "varDouble", "varCurrency", "varDate", "varOleStr", "varDispatch", "varError", "varBoolean", "varVariant",
        "varUnknown", "varShortInt", "varByte", "varWord", "varLongWord", "varInt64", "Unassigned", "VarIsEmpty",
        "Null", "VarIsNull", "VarType", "RaiseLastException", "RaiseException", "ExceptionType", "ExceptionParam",
        "ExceptionProc", "ExceptionPos", "ExceptionToString", "StrToInt64", "Int64ToStr", "StrToInt64Def",
        "StrToUInt64", "UInt64ToStr", "StrToUInt64Def", "SizeOf", "Ord", "Chr", "Succ", "Pred", "Exit", "Break",
        "Continue", "True", "False", "Result", "erCustomError",
    )

    private val PRESENTATION: Map<String, String> = (TYPE_NAMES + OTHER_NAMES).associateBy { it.toPascalKey() }

    override fun isBuiltin(name: String): Boolean = name.toPascalKey() in PRESENTATION

    override fun presentableNames(): List<String> = PRESENTATION.values.sortedBy { it.toPascalKey() }

    override fun presentable(name: String): String = PRESENTATION[name.toPascalKey()] ?: name
}
