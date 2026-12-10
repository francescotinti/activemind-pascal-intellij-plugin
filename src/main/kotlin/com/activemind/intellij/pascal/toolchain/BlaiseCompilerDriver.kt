package com.activemind.intellij.pascal.toolchain

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.directives.BlaisePredefinedSymbols
import com.activemind.intellij.pascal.directives.PascalConditionalConfiguration
import com.intellij.execution.configurations.GeneralCommandLine
import java.nio.file.Path

/**
 * Blaise behind the compiler seam (ADR-0004): how it is invoked, where it leaves the program, how its
 * diagnostics read. Measured on 0.16.2; the minimum supported release is [BlaiseProbe.MINIMUM_VERSION].
 */
object BlaiseCompilerDriver : PascalCompilerDriver {

    override val kind: PascalCompilerKind = PascalCompilerKind.BLAISE

    override fun executableOf(state: PascalToolchainState): String = state.blaiseExecutablePath.trim()

    override fun commandLineFor(request: PascalBuildRequest): GeneralCommandLine =
        BlaiseCommandLineBuilder.commandLineFor(request)

    override fun expectedExecutable(request: PascalBuildRequest): Path =
        BlaiseCommandLineBuilder.expectedExecutable(request)

    /**
     * One of the compiler's JSON objects, or a line already rewritten by [describe] — which is what a
     * console shows, and what makes one console filter enough for both compilers.
     */
    override fun parseDiagnostic(line: String): PascalCompilerMessage? =
        BlaiseDiagnostics.parse(line) ?: PascalCompilerOutputParser.parse(line)

    override fun describe(message: PascalCompilerMessage, fileOfUnit: (String) -> Path?): String =
        BlaiseDiagnostics.describe(message, fileOfUnit)

    override val dialect: com.activemind.intellij.pascal.lang.PascalDialect
        get() = com.activemind.intellij.pascal.lang.PascalDialect.BLAISE

    /**
     * Without `with`, `resourcestring`, `object` and `library`, which Blaise does not have; with `sar` among
     * the statements and `static` and `reference` among the declarations (each measured on 0.16.2).
     */
    override fun completionKeywords(freePascal: List<String>, insideBlock: Boolean): List<String> =
        freePascal.filterNot { it in KEYWORDS_BLAISE_LACKS } + if (insideBlock) listOf("sar") else listOf("static", "reference")

    private val KEYWORDS_BLAISE_LACKS = setOf("with", "resourcestring", "object", "library")

    /** `Int32`, `Float64`, `IntToStr` without a `uses`; not `Integer`, not `Double` (measured on 0.16.2). */
    override val builtins: com.activemind.intellij.pascal.resolve.PascalBuiltinNames
        get() = com.activemind.intellij.pascal.resolve.BlaiseBuiltins

    override val primitives: com.activemind.intellij.pascal.types.PascalPrimitiveTypes
        get() = com.activemind.intellij.pascal.types.BlaisePrimitiveTypes

    /** Blaise emits OPDF for its own debugger, `pdr`; there is no DWARF for GDB to read (ADR-0004). */
    override val debuggableWithGdb: Boolean get() = false

    /** The include paths: Blaise has no include files (`{$I x.inc}` compiles as a comment, measured on 0.16.2). */
    override fun settingsWithoutEffect(state: PascalToolchainState): List<String> {
        val includePaths = state.includePaths.count { it.isNotBlank() }
        return if (includePaths == 0) emptyList() else listOf(PascalBundle.message("run.warning.blaise.includePaths", includePaths))
    }

    /** From the `blaise.cfg` beside the configured binary; [detect] changes nothing, nothing is searched for. */
    override fun librarySourceRoots(state: PascalToolchainState, detect: Boolean): List<Path> {
        val executable = executableOf(state).takeIf { it.isNotEmpty() }?.let { runCatching { Path.of(it) }.getOrNull() }
            ?: return emptyList()
        return BlaiseLibrarySources.rootsFor(executable)
    }

    /** The target decides; Blaise has one dialect, so [mode] changes nothing. */
    override fun conditionalConfiguration(
        os: String,
        cpu: String,
        mode: PascalMode,
        strict: Boolean,
        defines: Collection<String>,
    ): PascalConditionalConfiguration = BlaisePredefinedSymbols.forTarget(os, cpu, strict, defines)

    /**
     * What the command line will define: the arguments exactly as [BlaiseCommandLineBuilder] passes them,
     * so that the editor and the compiler cannot come to see different symbols.
     */
    override fun definesIn(extraArguments: String): Set<String> {
        val words = BlaiseCommandLineBuilder.extraArgumentsOf(extraArguments)
        return words.indices
            .filter { (words[it] == "--define" || words[it] == "-d") && it + 1 < words.size }
            .map { words[it + 1] }
            .filter { !it.startsWith("-") }
            .toSet()
    }

    /**
     * None. Blaise has no `System` unit to import — `WriteLn`, `Int`, `TObject` are the compiler's own —
     * and no `ObjPas`: its distribution holds no such file.
     */
    override fun implicitUnitNames(mode: PascalMode): List<String> = emptyList()
}
