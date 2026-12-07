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
    /** A build meant for the debugger: DWARF 3, no optimisation ([PascalCommandLineBuilder.DEBUG_FLAGS]). */
    var debugInfo: Boolean = false,
) {
    companion object {
        /**
         * A request carrying **everything** the project's settings say (CLAUDE.md §15.2).
         *
         * Building the request field by field at the call site is how the search paths, output
         * directories and defines came to be stored, shown and then silently dropped: the compiler was
         * invoked with the mode and the main source alone. A setting that does not reach the compiler is
         * worse than one that does not exist, because the build then fails for a reason the user has
         * already fixed — and it is what makes the Lazarus import mean anything, since the import writes
         * into exactly these fields.
         *
         * Blank entries are dropped rather than passed: `-Fu` with no path is not a search path.
         */
        fun fromSettings(
            settings: PascalToolchainState,
            mainSource: Path,
            mode: PascalMode,
        ): PascalBuildRequest = PascalBuildRequest(
            compiler = Path.of(PascalCompilerDriver.of(settings).executableOf(settings)),
            mainSource = mainSource,
            mode = mode,
            outputUnitDirectory = settings.outputUnitDirectory.toPathOrNull(),
            outputExecutableDirectory = settings.outputExecutableDirectory.toPathOrNull(),
            unitPaths = settings.unitPaths.toPaths(),
            includePaths = settings.includePaths.toPaths(),
            libraryPaths = settings.libraryPaths.toPaths(),
            defines = settings.defines.map(String::trim).filter(String::isNotEmpty).toMutableList(),
            extraArguments = settings.extraArguments,
            targetOs = settings.targetOs,
            targetCpu = settings.targetCpu,
        )

        private fun String.toPathOrNull(): Path? =
            trim().takeIf { it.isNotEmpty() }?.let { runCatching { Path.of(it) }.getOrNull() }

        private fun List<String>.toPaths(): MutableList<Path> =
            mapNotNull { it.toPathOrNull() }.toMutableList()
    }
}

/**
 * Builds the fpc invocation (CLAUDE.md §15.5).
 *
 * Arguments are produced as a **list** and handed to `GeneralCommandLine`, which passes them to the OS
 * directly. No shell is involved, so a path containing spaces needs no quoting and a project setting
 * cannot smuggle in a second command (§27.1). Every flag spelling here was verified by compiling with
 * it against fpc 3.2.3.
 */
object PascalCommandLineBuilder {

    /**
     * What a debug build adds (1.37.0): `-g` for debug information, `-gw3` for DWARF 3 — the format GDB
     * reads in Pascal mode, with `ANSISTRING` and the record and class layouts intact — and `-O-`, so
     * that no local is optimised away while the user is looking for it. Measured with GDB 18.1 on fpc
     * 3.2.3 (`docs/HISTORY.md`, 1.37.0).
     */
    val DEBUG_FLAGS: List<String> = listOf("-g", "-gw3", "-O-")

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

        // After the extra arguments on purpose: fpc keeps the last of two conflicting flags, and a
        // project built with `-O2` must still debug with every local visible.
        if (request.debugInfo) addAll(DEBUG_FLAGS)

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
