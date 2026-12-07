package com.activemind.intellij.pascal.toolchain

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

    // The symbols and the implicit units are still Free Pascal's: Blaise's own come with the next change.
    override fun conditionalConfiguration(
        os: String,
        cpu: String,
        mode: PascalMode,
        strict: Boolean,
        defines: Collection<String>,
    ): PascalConditionalConfiguration = FpcCompilerDriver.conditionalConfiguration(os, cpu, mode, strict, defines)

    override fun implicitUnitNames(mode: PascalMode): List<String> = FpcCompilerDriver.implicitUnitNames(mode)
}
