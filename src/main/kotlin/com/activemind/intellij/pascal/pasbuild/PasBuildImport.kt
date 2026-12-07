package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import java.nio.file.Files
import java.nio.file.Path

/**
 * What importing a PasBuild reactor contributes to the IDE project (ADR-0004). Inert: it can be shown,
 * discarded or applied, and everything that needed deciding has been decided by the time anyone sees it.
 *
 * Unlike a Lazarus import this is mostly **roots**. The plugin's resolution searches content and
 * libraries, not unit paths, so what makes a PasBuild project work in the editor is that its source
 * directories are sources, its test directories are tests, and its `target/` — which holds a generated
 * `bootstrap_program.pas` naming every unit of a library, and copies of the resources — is excluded.
 */
data class PasBuildImportPlan(
    val projectFile: Path,
    val sourceRoots: List<Path>,
    val testRoots: List<Path>,
    /** Every module's output directory, whether it exists yet or not: it will after the first build. */
    val excludedRoots: List<Path>,
    /** The defines of every module and of the active profiles, once each. */
    val defines: List<String>,
    val activeProfiles: List<String>,
    /** The entry point of the application the Run configuration starts; null in a reactor of libraries. */
    val mainSource: Path?,
    /** Where PasBuild puts that application's executable. */
    val executable: Path?,
    /** Everything the import noticed and did not act on, in the user's language. Never silently dropped. */
    val warnings: List<String>,
) {
    val isEmpty: Boolean
        get() = sourceRoots.isEmpty() && testRoots.isEmpty() && defines.isEmpty() && mainSource == null
}

object PasBuildImport {

    /**
     * @param activeProfiles the profile ids to build with, as `pasbuild -p` takes them.
     * @param isDefined whether a condition symbol of a `<path condition="…">` holds for the configured
     *   target; `null` when that cannot be told.
     * @param windows whether the target's executables carry `.exe`.
     * @param isDirectory injected so the plan is decided without a disk in the tests.
     */
    fun plan(
        reactor: PasBuildReactor,
        activeProfiles: List<String> = emptyList(),
        isDefined: (String) -> Boolean? = { null },
        windows: Boolean = false,
        isDirectory: (Path) -> Boolean = { Files.isDirectory(it) },
    ): PasBuildImportPlan {
        val warnings = mutableListOf<String>()
        val modules = reactor.buildable

        reactor.problems.forEach { problem ->
            val key = when (problem.kind) {
                PasBuildReactorProblemKind.MODULE_NOT_READABLE -> "pasbuild.import.warning.moduleNotReadable"
                PasBuildReactorProblemKind.MODULE_REPEATED -> "pasbuild.import.warning.moduleRepeated"
                PasBuildReactorProblemKind.TOO_MANY_MODULES -> "pasbuild.import.warning.tooManyModules"
            }
            warnings += PascalBundle.message(key, problem.projectFile)
        }

        val knownProfiles = reactor.modules.flatMap { it.project.profiles }.map { it.id }
        val profiles = activeProfiles.filter { requested ->
            knownProfiles.any { it.equals(requested, ignoreCase = true) }.also { known ->
                if (!known) warnings += PascalBundle.message("pasbuild.import.warning.unknownProfile", requested)
            }
        }

        val sourceRoots = modules.map { it.sourceDirectory }.filter(isDirectory).distinct()
        // A source directory of `.` holds the tests too; a root cannot be both, and the sources win.
        val testRoots = modules.map { it.testSourceDirectory }.filter(isDirectory).distinct() - sourceRoots.toSet()

        val defines = LinkedHashMap<String, String>()
        fun define(symbol: String) = defines.putIfAbsent(symbol.lowercase(), symbol)
        // A profile declared on an aggregator applies to its modules, so every file of the reactor is asked.
        reactor.modules.forEach { module ->
            module.project.defines.forEach(::define)
            profiles.mapNotNull(module.project::profile).flatMap { it.defines }.forEach(::define)
        }

        modules.forEach { module ->
            (module.project.unitPaths + module.project.includePaths).distinct().forEach { path ->
                val condition = path.condition ?: return@forEach
                // A condition may name a define of the project itself; the target knows nothing of those.
                val holds = isDefined(condition) == true || defines.containsKey(condition.lowercase())
                if (!holds) {
                    warnings += PascalBundle.message(
                        "pasbuild.import.warning.conditionalPath",
                        module.sourceDirectory.resolve(path.path).normalize(),
                        condition,
                    )
                }
            }
            if (module.project.dependencies.isNotEmpty()) {
                warnings += PascalBundle.message(
                    "pasbuild.import.warning.dependencies",
                    module.project.name ?: module.directory.fileName,
                    module.project.dependencies.joinToString { it.name },
                )
            }
            val compilers = module.compilers
            if (compilers.isNotEmpty() && compilers.none { it.name.equals(FPC, ignoreCase = true) }) {
                warnings += PascalBundle.message(
                    "pasbuild.import.warning.compiler",
                    module.project.name ?: module.directory.fileName,
                    compilers.joinToString { it.name },
                )
            }
        }

        val applications = modules.filter {
            it.project.type == PasBuildProjectType.APPLICATION && it.project.mainSource != null
        }
        val application = applications.firstOrNull()
        if (applications.size > 1) {
            warnings += PascalBundle.message(
                "pasbuild.import.warning.severalApplications",
                application?.project?.name ?: "",
                applications.drop(1).joinToString { it.project.name ?: it.directory.fileName.toString() },
            )
        }

        return PasBuildImportPlan(
            projectFile = reactor.root.projectFile,
            sourceRoots = sourceRoots,
            testRoots = testRoots,
            excludedRoots = modules.map { it.outputDirectory }.distinct() - sourceRoots.toSet(),
            defines = defines.values.toList(),
            activeProfiles = profiles,
            mainSource = application?.let { it.sourceDirectory.resolve(it.project.mainSource!!).normalize() },
            executable = application?.let { executableOf(it, windows) },
            warnings = warnings,
        )
    }

    /** `<outputDirectory>/<executableName>`, with `.exe` on Windows — what `pasbuild resolve` reports. */
    fun executableOf(module: PasBuildModule, windows: Boolean): Path? {
        val name = module.project.executableName ?: return null
        return module.outputDirectory.resolve(if (windows) "$name.exe" else name)
    }

    private const val FPC = "fpc"
}
