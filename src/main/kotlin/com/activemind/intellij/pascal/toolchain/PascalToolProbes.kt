package com.activemind.intellij.pascal.toolchain

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.pasbuild.PasBuildExecutable
import com.activemind.intellij.pascal.pasbuild.PasBuildProbe
import java.nio.file.Path

/**
 * "Test toolchain" in words: runs a tool and says what answered. One wording for the settings page and for
 * the New Project wizard (1.50.0).
 *
 * Every function here but [describe] starts external processes: never on the EDT (CLAUDE.md §4.4).
 */
object PascalToolProbes {

    fun describe(result: PascalToolchainProbe?): String = when (result) {
        is PascalToolchainProbe.Valid ->
            if (result.isSupported) {
                PascalBundle.message("settings.toolchain.detected", result.version, result.cpu, result.os)
            } else {
                PascalBundle.message("settings.toolchain.unsupported", result.version, PascalToolchainProbe.MINIMUM_VERSION)
            }
        is PascalToolchainProbe.Invalid -> PascalBundle.message("settings.toolchain.invalid", result.reason)
        null -> " "
    }

    /** The compiler of [kind] at [path]: an empty path is said to be empty, not reported as a broken compiler. */
    fun describeCompiler(kind: PascalCompilerKind, path: String): String {
        val executable = path.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Path.of(it) }.getOrNull() }
        return when (kind) {
            PascalCompilerKind.FPC ->
                if (executable == null) PascalBundle.message("settings.toolchain.noPath") else describe(PascalToolchainDetector.probe(executable))
            // Blaise is not looked for on the machine: only a path somebody typed.
            PascalCompilerKind.BLAISE ->
                if (executable == null) PascalBundle.message("wizard.blaise.noPath") else BlaiseProbe.describe(BlaiseProbe.probe(executable))
        }
    }

    /** PasBuild at [path], or the one on PATH when the path is empty; says so when there is none. */
    fun describePasBuild(path: String): String {
        val executable = if (path.isBlank()) {
            PascalExecutables.findOnPath(PasBuildExecutable.NAME)
        } else {
            runCatching { Path.of(path.trim()) }.getOrNull()
        } ?: return PascalBundle.message("wizard.pasBuild.missing")
        return PasBuildProbe.describe(PasBuildProbe.probe(executable))
    }
}
