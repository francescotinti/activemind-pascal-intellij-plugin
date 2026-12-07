package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.toolchain.PascalCompilerDriver
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalExecutables
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import com.intellij.execution.configurations.GeneralCommandLine
import java.nio.file.Files
import java.nio.file.Path

/** What a `pasbuild` invocation needs (ADR-0004). */
data class PasBuildRequest(
    val pasbuild: Path,
    val projectFile: Path,
    val goals: List<String>,
    val profiles: List<String> = emptyList(),
    val module: String = "",
    /** A compiler executable for `--compiler`; empty lets PasBuild choose as `project.xml` declares. */
    val compiler: String = "",
    val offline: Boolean = false,
    val verbose: Boolean = false,
    val extraArguments: String = "",
    val environment: Map<String, String> = emptyMap(),
)

/**
 * The `--compiler` of a PasBuild run started from the IDE (ADR-0004): the executable the project is set
 * to build with, so that the build and the editor — its library sources, its symbols — are about the same
 * binary. Measured on 1.11.1: a project declaring `blaise` and run without it looks for a `blaise` on the
 * PATH, and one given a compiler its `project.xml` does not declare is refused by name. Empty when no
 * executable is configured: PasBuild then chooses as it would from a terminal.
 */
object PasBuildCompilerChoice {

    fun executableFor(state: PascalToolchainState, kind: PascalCompilerKind = PascalCompilerKind.byName(state.compilerKind)): String =
        PascalCompilerDriver.of(kind).executableOf(state)
}

/**
 * Builds the `pasbuild` command line (§27.1). The spellings are those of `pasbuild --help` 1.11.1.
 *
 * Arguments are a **list** handed to `GeneralCommandLine`; no shell is involved. PasBuild runs in the
 * project file's directory, where it looks for `project.xml` by itself: `-f` is passed only for a file
 * of another name, so the common command line is the one a user would type.
 */
object PasBuildCommandLineBuilder {

    /** The goals a user can ask for, in lifecycle order, as PasBuild 1.11.1 lists them. */
    val GOALS: List<String> = listOf(
        "clean", "process-resources", "compile", "process-test-resources", "test-compile", "test",
        "package", "source-package", "install", "dependency-tree", "resolve",
    )

    fun argumentsFor(request: PasBuildRequest): List<String> = buildList {
        addAll(request.goals.map(String::trim).filter(String::isNotEmpty))
        request.profiles.map(String::trim).filter(String::isNotEmpty).takeIf { it.isNotEmpty() }?.let {
            add("-p")
            add(it.joinToString(","))
        }
        request.module.trim().takeIf { it.isNotEmpty() }?.let {
            add("-m")
            add(it)
        }
        if (request.projectFile.fileName?.toString() != PasBuildProject.FILE_NAME) {
            add("-f")
            add(request.projectFile.fileName.toString())
        }
        request.compiler.trim().takeIf { it.isNotEmpty() }?.let {
            add("--compiler")
            add(it)
        }
        if (request.offline) add("--offline")
        if (request.verbose) add("-v")
        addAll(splitArguments(request.extraArguments))
    }

    fun commandLineFor(request: PasBuildRequest): GeneralCommandLine =
        GeneralCommandLine(request.pasbuild.toString())
            .withParameters(argumentsFor(request))
            .withWorkingDirectory(request.projectFile.toAbsolutePath().parent)
            .withEnvironment(request.environment)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)

    fun splitArguments(text: String): List<String> =
        text.split(Regex("\\s+")).map(String::trim).filter(String::isNotEmpty)
}

/** Where `pasbuild` is: what was configured, or whatever is on `PATH`. */
object PasBuildExecutable {

    const val NAME = "pasbuild"

    fun resolve(configured: String): Path? {
        val path = configured.trim()
        if (path.isNotEmpty()) {
            return runCatching { Path.of(path) }.getOrNull()?.takeIf { Files.isExecutable(it) }
        }
        return PascalExecutables.findOnPath(NAME)
    }
}
