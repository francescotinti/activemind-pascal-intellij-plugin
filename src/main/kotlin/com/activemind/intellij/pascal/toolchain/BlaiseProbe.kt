package com.activemind.intellij.pascal.toolchain

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.application.ApplicationManager
import java.nio.file.Files
import java.nio.file.Path

sealed interface BlaiseProbeResult {
    data class Found(val version: String) : BlaiseProbeResult
    data class Invalid(val reason: String) : BlaiseProbeResult
}

/**
 * Asks a `blaise` executable what it is (ADR-0004): `blaise --help`, whose first line is
 * `Blaise Compiler v0.16.2` — there is no `--version`. Run on the settings page's Test button, never by
 * itself (§27.4), never on the EDT.
 */
object BlaiseProbe {

    /** The release whose `--diagnostics=json` and `--print-unit-paths` the plugin relies on (CLAUDE.md §2.1). */
    const val MINIMUM_VERSION = "0.16.0"
    private const val TIMEOUT_MILLIS = 5_000

    private val VERSION = Regex("""Blaise Compiler v(\d+(?:\.\d+)+)""")

    fun versionOf(output: String): String? = VERSION.find(output)?.groupValues?.get(1)

    fun isSupported(version: String): Boolean = PascalToolchainProbe.compareVersions(version, MINIMUM_VERSION) >= 0

    fun probe(executable: Path): BlaiseProbeResult {
        val application = ApplicationManager.getApplication()
        check(application == null || !application.isDispatchThread) {
            "the Blaise probe runs an external process and must not be called on the EDT"
        }
        if (!Files.isRegularFile(executable) || !Files.isExecutable(executable)) {
            return BlaiseProbeResult.Invalid(PascalBundle.message("settings.toolchain.blaise.notExecutable", executable))
        }
        val commandLine = GeneralCommandLine(executable.toString(), "--help")
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
        val output = runCatching { ExecUtil.execAndGetOutput(commandLine, TIMEOUT_MILLIS) }.getOrNull()
        val version = output?.takeUnless { it.isTimeout }?.let { versionOf(it.stdout + "\n" + it.stderr) }
        return version?.let(BlaiseProbeResult::Found)
            ?: BlaiseProbeResult.Invalid(PascalBundle.message("settings.toolchain.blaise.noVersion", executable))
    }

    fun describe(result: BlaiseProbeResult): String = when (result) {
        is BlaiseProbeResult.Invalid -> result.reason
        is BlaiseProbeResult.Found ->
            if (isSupported(result.version)) {
                PascalBundle.message("settings.toolchain.blaise.detected", result.version)
            } else {
                PascalBundle.message("settings.toolchain.blaise.unsupported", result.version, MINIMUM_VERSION)
            }
    }
}
