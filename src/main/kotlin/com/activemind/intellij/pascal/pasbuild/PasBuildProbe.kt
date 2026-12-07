package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.application.ApplicationManager
import java.nio.file.Files
import java.nio.file.Path

sealed interface PasBuildProbeResult {
    data class Found(val version: String) : PasBuildProbeResult
    data class Invalid(val reason: String) : PasBuildProbeResult
}

/**
 * Asks a `pasbuild` executable what it is: `pasbuild --version`, on the settings page's Test button.
 *
 * It reports and never refuses to run. [MINIMUM_VERSION] is measured: the plugin's own integration tests
 * (`PasBuildIntegrationTest`, 10 of them) were run on 2026-12-07 against the release binaries of 1.9.0,
 * 1.10.0, 1.10.1, 1.11.0 and 1.11.1 — all green from 1.10.0 on, and 1.9.0 fails because it has no
 * `--offline`, which every `pasbuild resolve` the import runs is given (§27.4: an import must not download).
 */
object PasBuildProbe {

    const val MINIMUM_VERSION = "1.10.0"
    private const val TIMEOUT_MILLIS = 5_000

    /** `PasBuild version 1.11.1`, or the banner `[INFO] PasBuild 1.11.1 - …` every run starts with. */
    private val VERSION = Regex("""PasBuild (?:version )?(\d+(?:\.\d+)+)""")

    fun versionOf(output: String): String? = VERSION.find(output)?.groupValues?.get(1)

    fun isSupported(version: String): Boolean {
        fun parts(text: String) = text.split('.').map { it.toIntOrNull() ?: 0 }
        val have = parts(version)
        val want = parts(MINIMUM_VERSION)
        for (index in 0 until maxOf(have.size, want.size)) {
            val difference = have.getOrElse(index) { 0 } - want.getOrElse(index) { 0 }
            if (difference != 0) return difference > 0
        }
        return true
    }

    fun probe(executable: Path): PasBuildProbeResult {
        val application = ApplicationManager.getApplication()
        check(application == null || !application.isDispatchThread) {
            "the PasBuild probe runs an external process and must not be called on the EDT"
        }
        if (!Files.isRegularFile(executable) || !Files.isExecutable(executable)) {
            return PasBuildProbeResult.Invalid(PascalBundle.message("settings.toolchain.pasbuild.notExecutable", executable))
        }
        val commandLine = GeneralCommandLine(executable.toString(), "--version")
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
        val output = runCatching { ExecUtil.execAndGetOutput(commandLine, TIMEOUT_MILLIS) }.getOrNull()
        val version = output?.takeUnless { it.isTimeout }?.let { versionOf(it.stdout + "\n" + it.stderr) }
        return version?.let(PasBuildProbeResult::Found)
            ?: PasBuildProbeResult.Invalid(PascalBundle.message("settings.toolchain.pasbuild.noVersion", executable))
    }

    fun describe(result: PasBuildProbeResult): String = when (result) {
        is PasBuildProbeResult.Invalid -> result.reason
        is PasBuildProbeResult.Found ->
            if (isSupported(result.version)) {
                PascalBundle.message("settings.toolchain.pasbuild.detected", result.version)
            } else {
                PascalBundle.message("settings.toolchain.pasbuild.tooOld", result.version, MINIMUM_VERSION)
            }
    }
}
