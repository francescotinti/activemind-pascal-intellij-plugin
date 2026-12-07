package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.run.PascalBuiltProgram
import com.activemind.intellij.pascal.run.PascalProgramBuild
import com.activemind.intellij.pascal.run.PascalRunConfiguration
import com.activemind.intellij.pascal.toolchain.PascalLibrarySources
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.ExecutionException
import java.nio.file.Files
import java.nio.file.Path

/**
 * What building a program through PasBuild comes to, decided before anything runs (ADR-0004, ADR-0003:
 * the decision is here, platform-free, not in the run or debug adapter).
 */
sealed interface PasBuildProgramDecision {

    /** Run `pasbuild compile` with these profiles on this file; the program will be at [executable]. */
    data class Build(val projectFile: Path, val profiles: List<String>, val executable: Path) : PasBuildProgramDecision

    /** Do not start: [reason] says, in the user's language, what to change. */
    data class Refuse(val reason: String) : PasBuildProgramDecision
}

object PasBuildProgramPlanner {

    /**
     * @param mainSource the program the run configuration starts.
     * @param importedProfiles the profiles of the last import, kept for every build.
     * @param debugProfile the profile a debug build adds; PasBuild has no option that adds a compiler
     *   flag, so `-g` can only come from a profile of the project.
     */
    fun decide(
        reactor: PasBuildReactor,
        mainSource: Path,
        importedProfiles: List<String>,
        debugInfo: Boolean,
        debugProfile: String,
        windows: Boolean,
    ): PasBuildProgramDecision {
        val wanted = mainSource.toAbsolutePath().normalize()
        val module = reactor.buildable.firstOrNull { module ->
            val declared = module.project.mainSource ?: return@firstOrNull false
            module.project.type == PasBuildProjectType.APPLICATION &&
                module.sourceDirectory.resolve(declared).normalize() == wanted
        } ?: return PasBuildProgramDecision.Refuse(
            PascalBundle.message("pasbuild.build.error.notAModule", wanted, reactor.root.projectFile),
        )

        val profiles = importedProfiles.toMutableList()
        if (debugInfo) {
            val name = debugProfile.trim()
            // A profile may be declared on the module or on an aggregator above it; PasBuild merges them.
            val declarations = reactor.modules.mapNotNull { it.project.profile(name) }
            if (name.isEmpty() || declarations.isEmpty()) {
                return PasBuildProgramDecision.Refuse(PascalBundle.message("pasbuild.build.error.noDebugProfile", name.ifEmpty { "debug" }))
            }
            if (profiles.none { it.equals(name, ignoreCase = true) }) profiles += name

            val options = module.project.compilerOptions +
                reactor.modules.flatMap { file -> profiles.mapNotNull(file.project::profile) }.flatMap { it.compilerOptions }
            if (options.none(::isDebugInformation)) {
                return PasBuildProgramDecision.Refuse(PascalBundle.message("pasbuild.build.error.noDebugInfo", name))
            }
        }

        val executable = PasBuildImport.executableOf(module, windows)
            ?: return PasBuildProgramDecision.Refuse(PascalBundle.message("pasbuild.build.error.notAModule", wanted, reactor.root.projectFile))
        return PasBuildProgramDecision.Build(reactor.root.projectFile, profiles, executable)
    }

    /** `-g`, `-gw3`, `-gl`…: fpc's debug-information switches; `-gh` (heap trace) alone gives none. */
    private fun isDebugInformation(option: String): Boolean {
        val flag = option.trim()
        return flag == "-g" || (flag.startsWith("-g") && flag.length > 2 && flag[2] in "wsl")
    }
}

/** Builds the program of a run configuration with `pasbuild compile` — the PasBuild side of Run and Debug. */
object PasBuildProgramBuilder {

    /** What stops this configuration from building with PasBuild, or `null`: for `checkConfiguration`. */
    fun problemOf(configuration: PascalRunConfiguration): String? {
        val state = PasBuildSettings.getInstance(configuration.project).state
        return when {
            state.projectFilePath.isEmpty() -> PascalBundle.message("pasbuild.build.error.notImported")
            PasBuildExecutable.resolve(state.pasbuildExecutablePath) == null -> PascalBundle.message("pasbuild.error.noPasBuild")
            else -> null
        }
    }

    @Throws(ExecutionException::class)
    fun build(configuration: PascalRunConfiguration, debugInfo: Boolean): PascalBuiltProgram {
        val project = configuration.project
        problemOf(configuration)?.let { throw ExecutionException(it) }
        val state = PasBuildSettings.getInstance(project).state
        val pasbuild = PasBuildExecutable.resolve(state.pasbuildExecutablePath)!!

        // PasBuild reads from disk, and so does the reactor read just below.
        PascalProgramBuild.saveDocuments()

        val projectFile = Path.of(state.projectFilePath)
        val reactor = PasBuildReactorReader.read(projectFile) { it.takeIf(Files::isRegularFile)?.let(Files::readString) }
            ?: throw ExecutionException(PascalBundle.message("pasbuild.build.error.unreadable", projectFile))

        val toolchain = PascalToolchainSettings.getInstance(project).state
        val os = toolchain.targetOs.trim().lowercase().ifEmpty { PascalLibrarySources.hostOs() }
        val decision = PasBuildProgramPlanner.decide(
            reactor = reactor,
            mainSource = Path.of(configuration.mainSourcePath),
            importedProfiles = state.activeProfiles,
            debugInfo = debugInfo,
            debugProfile = configuration.pasBuildDebugProfile,
            windows = os.startsWith("win"),
        )
        val build = when (decision) {
            is PasBuildProgramDecision.Refuse -> throw ExecutionException(decision.reason)
            is PasBuildProgramDecision.Build -> decision
        }

        if (configuration.buildBeforeRun) {
            val request = PasBuildRequest(
                pasbuild, build.projectFile, listOf("compile"), build.profiles,
                compiler = PasBuildCompilerChoice.executableFor(toolchain),
            )
            val output = PascalProgramBuild.runUnderProgress(
                project,
                PascalBundle.message("pasbuild.build.progress"),
                PasBuildCommandLineBuilder.commandLineFor(request),
            )
            if (output.exitCode != 0) {
                val lines = output.stdoutLines + output.stderrLines
                val detail = lines.filter { PasBuildDiagnostics.parse(it)?.message?.severity?.isFailure == true }
                    .joinToString("\n")
                    .ifBlank { lines.takeLast(12).joinToString("\n") }
                throw ExecutionException(PascalBundle.message("pasbuild.build.failed") + "\n" + detail)
            }
        }

        if (!Files.isRegularFile(build.executable)) {
            throw ExecutionException(PascalBundle.message("pasbuild.build.error.noExecutable", build.executable))
        }
        return PascalBuiltProgram(
            executable = build.executable,
            workingDirectory = PascalProgramBuild.workingDirectoryFor(configuration),
            programArguments = configuration.programArguments,
        )
    }
}
