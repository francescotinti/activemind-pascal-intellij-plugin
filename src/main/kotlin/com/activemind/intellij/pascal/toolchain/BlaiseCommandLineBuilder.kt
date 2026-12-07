package com.activemind.intellij.pascal.toolchain

import com.intellij.execution.configurations.GeneralCommandLine
import java.nio.file.Path

/**
 * Builds the Blaise invocation (ADR-0004). Every flag here was run against Blaise 0.16.2.
 *
 * The request is the one Free Pascal is driven with, and Blaise is stricter about what it is told: an
 * argument it does not know ends the build (`Unknown flag: -Fu/x`, exit 1). So what has no Blaise spelling
 * is left out rather than translated by guess — the mode (Blaise has one dialect), the include paths (it
 * has no such option), the debug flags (GDB cannot read what it emits; the Debug runner says so) — and of
 * the free-text extra arguments only those written the way Blaise writes its own, with `--`, are passed.
 * A project that carried `-O2` for fpc still builds.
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

        addAll(ownArguments(request.extraArguments))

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
     * The extra arguments that are Blaise's: a word starting with `--`, and the word after it when that is
     * its value (`--assembler external`). Split on whitespace and never interpreted, like fpc's.
     */
    private fun ownArguments(raw: String): List<String> {
        val kept = mutableListOf<String>()
        var valueMayFollow = false
        for (word in raw.split(Regex("\\s+")).filter(String::isNotEmpty)) {
            when {
                word == DIAGNOSTICS -> valueMayFollow = false
                word.startsWith("--") -> { kept += word; valueMayFollow = '=' !in word }
                valueMayFollow && !word.startsWith("-") -> { kept += word; valueMayFollow = false }
                else -> valueMayFollow = false
            }
        }
        return kept
    }

    private const val DIAGNOSTICS = "--diagnostics=json"
}
