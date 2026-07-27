package com.activemind.intellij.pascal.lazarus

import com.intellij.execution.configurations.GeneralCommandLine
import java.nio.file.Path

/** What a `lazbuild` invocation needs (CLAUDE.md §16.5). */
data class LazbuildRequest(
    val lazbuild: Path,
    val projectFile: Path,
    val buildMode: String = "",
    val buildAll: Boolean = false,
    val targetOs: String = "",
    val targetCpu: String = "",
    val widgetSet: String = "",
    val extraArguments: String = "",
    val workingDirectory: Path? = null,
    val environment: Map<String, String> = emptyMap(),
    val inheritParentEnvironment: Boolean = true,
)

/**
 * Builds the `lazbuild` command line (CLAUDE.md §16.5, §27.1).
 *
 * The spellings below were taken from `lazbuild --help` on the installed Lazarus 4.8 rather than from
 * documentation for some other release — §16.5 asks for exactly that, and the long forms (`--build-mode=`,
 * `--os=`, `--cpu=`, `--ws=`) have short aliases that are easy to get subtly wrong.
 *
 * As with fpc, arguments are a **list** handed to `GeneralCommandLine`. No shell is involved, so a project
 * path containing spaces needs no quoting and a `;` in the extra-arguments field is an inert argument that
 * lazbuild rejects rather than a command separator.
 */
object LazbuildCommandLineBuilder {

    fun argumentsFor(request: LazbuildRequest): List<String> = buildList {
        if (request.buildAll) add("-B")
        request.buildMode.trim().takeIf { it.isNotEmpty() }?.let { add("--build-mode=$it") }
        request.targetOs.trim().takeIf { it.isNotEmpty() }?.let { add("--os=$it") }
        request.targetCpu.trim().takeIf { it.isNotEmpty() }?.let { add("--cpu=$it") }
        request.widgetSet.trim().takeIf { it.isNotEmpty() }?.let { add("--ws=$it") }

        addAll(request.extraArguments.split(Regex("\\s+")).map(String::trim).filter(String::isNotEmpty))

        // Last: lazbuild takes the project file as a positional argument, and keeping it there means an
        // extra argument can never be mistaken for it.
        add(request.projectFile.toString())
    }

    fun commandLineFor(request: LazbuildRequest): GeneralCommandLine {
        val commandLine = GeneralCommandLine(request.lazbuild.toString())
            .withParameters(argumentsFor(request))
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
}
