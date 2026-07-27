package com.activemind.intellij.pascal.toolchain

import com.intellij.execution.configurations.GeneralCommandLine
import java.nio.file.Path

/**
 * Everything needed to invoke the compiler once.
 *
 * A value object rather than a reference to the settings service, so the builder can be tested without
 * a project and so a run configuration can override individual fields without mutating the project's
 * configuration.
 */
class PascalBuildRequest(
    val compiler: Path,
    val mainSource: Path,
    var mode: PascalMode = PascalMode.OBJFPC,
    var workingDirectory: Path? = null,
    var outputUnitDirectory: Path? = null,
    var outputExecutableDirectory: Path? = null,
    val unitPaths: MutableList<Path> = mutableListOf(),
    val includePaths: MutableList<Path> = mutableListOf(),
    val libraryPaths: MutableList<Path> = mutableListOf(),
    val defines: MutableList<String> = mutableListOf(),
    var extraArguments: String = "",
    var targetOs: String = "",
    var targetCpu: String = "",
    val environment: MutableMap<String, String> = mutableMapOf(),
    var inheritParentEnvironment: Boolean = true,
)

/**
 * Builds the fpc invocation (CLAUDE.md §15.5).
 *
 * Arguments are produced as a **list** and handed to `GeneralCommandLine`, which passes them to the OS
 * directly. No shell is involved, so a path containing spaces needs no quoting and a project setting
 * cannot smuggle in a second command (§27.1). Every flag spelling here was verified by compiling with
 * it against fpc 3.2.3.
 */
object PascalCommandLineBuilder {

    fun argumentsFor(request: PascalBuildRequest): List<String> = buildList {
        add(request.mode.flag)

        request.targetOs.trim().takeIf { it.isNotEmpty() }?.let { add("-T$it") }
        request.targetCpu.trim().takeIf { it.isNotEmpty() }?.let { add("-P$it") }

        request.unitPaths.forEach { add("-Fu$it") }
        request.includePaths.forEach { add("-Fi$it") }
        request.libraryPaths.forEach { add("-Fl$it") }
        request.outputUnitDirectory?.let { add("-FU$it") }
        request.outputExecutableDirectory?.let { add("-FE$it") }

        request.defines.map(String::trim).filter(String::isNotEmpty).forEach { add("-d$it") }

        // Last before the source, so a user can deliberately override any flag above — which is the
        // only reason a free-text field is worth having.
        addAll(splitExtraArguments(request.extraArguments))

        add(request.mainSource.toString())
    }

    fun commandLineFor(request: PascalBuildRequest): GeneralCommandLine {
        val commandLine = GeneralCommandLine(request.compiler.toString())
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

    /**
     * Splits the free-text extra arguments on whitespace.
     *
     * Splitting is necessary — the user writes one string but the process needs separate arguments — but
     * nothing is *interpreted*: no globbing, no variable expansion, no command separators. `;` arrives
     * as an inert argument that fpc rejects, which is the intended outcome.
     */
    private fun splitExtraArguments(raw: String): List<String> =
        raw.split(Regex("\\s+")).map(String::trim).filter(String::isNotEmpty)

    /**
     * Where fpc will put the executable, so the runner can find it.
     *
     * fpc names it after the main source with the platform's executable suffix, and `-FE` decides the
     * directory; without `-FE` it lands beside the source.
     */
    fun expectedExecutable(request: PascalBuildRequest): Path {
        val baseName = request.mainSource.fileName.toString().substringBeforeLast('.')
        val executableName = if (isWindows) "$baseName.exe" else baseName
        val directory = request.outputExecutableDirectory
            ?: request.mainSource.parent
            ?: Path.of(".")
        return directory.resolve(executableName)
    }

    private val isWindows: Boolean
        get() = System.getProperty("os.name").orEmpty().startsWith("Windows", ignoreCase = true)
}
