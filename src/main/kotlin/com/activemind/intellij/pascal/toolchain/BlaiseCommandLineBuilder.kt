package com.activemind.intellij.pascal.toolchain

import com.intellij.execution.configurations.GeneralCommandLine
import java.nio.file.Path

/**
 * Builds the Blaise invocation (ADR-0004). Every flag here was run against Blaise 0.16.2.
 *
 * The request is the one Free Pascal is driven with, and **everything in it that Blaise has a word for
 * reaches Blaise**: a setting that is stored, shown and then not passed makes the build fail for a reason
 * the user has already fixed. The extra arguments are passed whole and in order — an fpc spelling with an
 * exact Blaise equivalent (`-dX`, `-Fu`, `-Fl`, `-FU`) is respelled, anything else goes as written, and
 * if Blaise does not know it Blaise says so (`Unknown flag: -O2`, exit 1) where the user can read it.
 * A debug build asks for Blaise's own debug information, `--debug-opdf`.
 *
 * Two things have no word at all, measured rather than assumed: the **mode** (one dialect, no `-M`), and
 * the **include paths** — Blaise has no include files; `{$I x.inc}` compiles as a comment. The run
 * configuration warns about the second instead of letting it pass unnoticed.
 *
 * A list handed to `GeneralCommandLine`, never a shell string (§27.1).
 */
object BlaiseCommandLineBuilder {

    fun argumentsFor(
        request: PascalBuildRequest,
        hostOs: String = PascalLibrarySources.hostOs(),
        hostCpu: String = PascalLibrarySources.hostCpu(),
    ): List<String> = buildList {
        add("--source"); add(request.mainSource.toString())
        // Without the suffix: Blaise adds `.exe` itself for a Windows target (measured).
        add("--output"); add(outputOf(request).toString())

        targetOf(request.targetOs, request.targetCpu, hostOs, hostCpu)?.let { add("--target"); add(it) }

        request.unitPaths.forEach { add("--unit-path"); add(it.toString()) }
        request.libraryPaths.forEach { add("--lib-path"); add(it.toString()) }
        // Without it the per-unit objects land beside the output, or in the working directory.
        request.outputUnitDirectory?.let { add("--unit-cache"); add(it.toString()) }

        request.defines.map(String::trim).filter(String::isNotEmpty).forEach { add("--define"); add(it) }

        // After everything the settings say, so that a user can add to it; whole, see [extraArgumentsOf].
        addAll(extraArgumentsOf(request.extraArguments))

        if (request.debugInfo) add(DEBUG_FLAG)

        // Last, and not the user's to remove: it is how the build's errors are read (BlaiseDiagnostics).
        add(DIAGNOSTICS)
    }

    fun commandLineFor(request: PascalBuildRequest): GeneralCommandLine {
        val commandLine = GeneralCommandLine(request.compiler.toString()).withParameters(argumentsFor(request))
        request.workingDirectory?.let { commandLine.withWorkingDirectory(it) }
        commandLine.withEnvironment(request.environment)
        commandLine.withParentEnvironmentType(
            if (request.inheritParentEnvironment) {
                GeneralCommandLine.ParentEnvironmentType.CONSOLE
            } else {
                GeneralCommandLine.ParentEnvironmentType.NONE
            }
        )
        return commandLine
    }

    /**
     * Where the program is after the build: the `--output` given, plus `.exe` when the target is Windows.
     * The Linux host producing `Main.exe` for `windows-x86_64` is measured; a Windows host is not.
     */
    fun expectedExecutable(request: PascalBuildRequest, hostOs: String = PascalLibrarySources.hostOs()): Path {
        val output = outputOf(request)
        val os = blaiseOs(request.targetOs.ifBlank { hostOs })
        return if (os == "windows") output.resolveSibling(output.fileName.toString() + ".exe") else output
    }

    /**
     * `<os>-<cpu>` in Blaise's spelling, or null when the project names no target and the compiler's own
     * default applies. A half that is not configured is the host's. A target Blaise does not have is passed
     * as written: refusing it is the compiler's to do, and its message names the ones it has.
     */
    fun targetOf(targetOs: String, targetCpu: String, hostOs: String, hostCpu: String): String? {
        if (targetOs.isBlank() && targetCpu.isBlank()) return null
        return blaiseOs(targetOs.ifBlank { hostOs }) + "-" + blaiseCpu(targetCpu.ifBlank { hostCpu })
    }

    /** The settings keep `fpc -iTO` spellings; Blaise says `windows` and `macos`. */
    fun blaiseOs(os: String): String = when (val name = os.trim().lowercase()) {
        "win64", "win32", "windows" -> "windows"
        "darwin", "macos" -> "macos"
        else -> name
    }

    fun blaiseCpu(cpu: String): String = when (val name = cpu.trim().lowercase()) {
        "aarch64", "arm64" -> "arm64"
        "amd64" -> "x86_64"
        else -> name
    }

    private fun outputOf(request: PascalBuildRequest): Path {
        val baseName = request.mainSource.fileName.toString().substringBeforeLast('.')
        val directory = request.outputExecutableDirectory ?: request.mainSource.parent ?: Path.of(".")
        return directory.resolve(baseName)
    }

    /**
     * The free-text extra arguments, all of them, split on whitespace and never interpreted (§27.1).
     *
     * A project written for fpc carries fpc's joined spellings; the four with an exact Blaise equivalent
     * are respelled so that they keep meaning what they meant — above all `-dX`, which the editor already
     * reads as a define ([com.activemind.intellij.pascal.project.PascalDefinesSettings.activeDefines]):
     * the compiler and the editor must see the same symbols. Nothing is dropped.
     */
    fun extraArgumentsOf(raw: String): List<String> =
        raw.split(Regex("\\s+")).filter(String::isNotEmpty).flatMap { word ->
            val respelled = FPC_SPELLINGS.firstOrNull { (prefix, _) -> word.startsWith(prefix) && word.length > prefix.length }
            when {
                respelled == null -> listOf(word)
                respelled.first == "-d" && !SYMBOL.matches(word.substring(2)) -> listOf(word)
                else -> listOf(respelled.second, word.substring(respelled.first.length))
            }
        }

    /** Case matters: `-Fu` is the unit path and `-FU` the unit output directory. */
    private val FPC_SPELLINGS = listOf(
        "-Fu" to "--unit-path",
        "-Fl" to "--lib-path",
        "-FU" to "--unit-cache",
        "-d" to "--define",
    )

    /** `-dNAME` only: `-dX:=1` is an fpc macro with a value, which `--define` does not take. */
    private val SYMBOL = Regex("[A-Za-z_][A-Za-z0-9_]*")

    /** Blaise's own debug information; GDB does not read it, which is the Debug runner's to say. */
    const val DEBUG_FLAG = "--debug-opdf"

    private const val DIAGNOSTICS = "--diagnostics=json"
}
