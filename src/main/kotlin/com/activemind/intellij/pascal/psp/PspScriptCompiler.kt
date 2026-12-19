package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.resolve.PascalBuiltinNames
import com.activemind.intellij.pascal.resolve.PascalFileCompiler
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.project.Project

/**
 * The page interpreter of the server (`pspscript.pas`, written in Blaise): the compiler of every page
 * (CLAUDE.md 0-bis 20). Until 1.51.0 this was Pascal Script, which the server's `fpc` branch still runs; by
 * the owner's decision of 2026-12-19 the plugin follows the `main` branch only from 1.52.0.
 *
 * Its declarations are the server's ([PspServerApi]). Its builtins and keywords are below, and **every one
 * was measured** on 2026-12-19: one page per name, served by `pspd --dev` (server 13c99c6); the candidates
 * were the names of the Pascal Script list, Free Pascal's common ones and the server's own tables
 * (`FindBuiltin`, the `case` of `ParseType`, `IsReserved`), and what answered "identificatore sconosciuto"
 * or "tipo sconosciuto" is not here — `WriteLn`, `Format`, `Variant`, `TObject`, `Pointer`, `Sqrt`, `Pi`,
 * `Succ`, `SizeOf`, `Now`, `Date`, `StringReplace`, `Exception` among them. `Result` and `Self` are unknown
 * at the level of the page and known inside a function and a method: they are offered, the editor does not
 * check where. The probe pages and their answers are in the work directory named in `.claude/rules/psp.md`.
 */
object PspScriptCompiler : PascalFileCompiler {

    override val builtins: PascalBuiltinNames = PspBuiltins

    override fun declarations(project: Project): List<PascalNamedElement> = PspServerApi.getInstance(project).declarations

    /**
     * One list and not two: a page has no `begin` of its own, declarations and statements are told apart by
     * the block they stand in, and the editor does not check which block that is. Without `raise`, `with`,
     * `uses`, `set`, `goto` and the other words of the forms the interpreter refuses
     * (`PspScriptSubsetAnnotator`): offering a word that is an error once written helps nobody.
     */
    override val keywords: List<String> = listOf(
        "begin", "end", "if", "then", "else", "case", "of", "for", "to", "downto", "while", "do", "repeat", "until",
        "try", "except", "finally", "nil", "not", "and", "or", "xor", "div", "mod", "shl", "shr", "is",
        "const", "type", "var", "procedure", "function", "forward", "record", "array", "out",
        "class", "constructor", "inherited", "virtual", "override", "abstract", "property", "private", "protected", "public",
    )
}

/** The names the page interpreter knows by itself. See [PspScriptCompiler] for the measurement. */
object PspBuiltins : PascalBuiltinNames {

    /** The `case` of `TCompiler.ParseType`; the date types and `TPspQuery` are declarations ([PspServerApi]). */
    val TYPE_NAMES: List<String> = listOf(
        "Integer", "LongInt", "Int64", "Byte", "Word", "Cardinal", "SmallInt", "ShortInt", "LongWord",
        "Double", "Extended", "Single", "Real", "Currency",
        "string", "AnsiString", "WideString", "UnicodeString", "Char", "AnsiChar", "Boolean",
    )

    /** `FindBuiltin`, without `Write`, which [PspServerApi] declares so that it has a signature. */
    val FUNCTION_NAMES: List<String> = listOf(
        "IntToStr", "StrToInt", "StrToIntDef", "FloatToStr", "StrToFloat", "Length", "Copy", "Pos", "Trim",
        "UpperCase", "LowerCase", "Inc", "Dec", "Chr", "Ord", "Abs", "Round", "Trunc", "SetLength", "High", "Low",
        "Delete", "Insert",
    )

    private val OTHER_NAMES = listOf("Exit", "Break", "Continue", "True", "False", "Result", "Self")

    private val PRESENTATION: Map<String, String> = (TYPE_NAMES + FUNCTION_NAMES + OTHER_NAMES).associateBy { it.toPascalKey() }

    override fun isBuiltin(name: String): Boolean = name.toPascalKey() in PRESENTATION

    override fun presentableNames(): List<String> = PRESENTATION.values.sortedBy { it.toPascalKey() }

    override fun presentable(name: String): String = PRESENTATION[name.toPascalKey()] ?: name
}
