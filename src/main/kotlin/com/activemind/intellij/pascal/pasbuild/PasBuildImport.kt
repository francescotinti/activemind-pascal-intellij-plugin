package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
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
    /**
     * Directories outside the project whose sources the project compiles against, as `pasbuild resolve`
     * located them: indexed as a read-only library, never as content. Empty when the tool was not asked.
     */
    val libraryRoots: List<Path> = emptyList(),
    /**
     * The compiler the project file declares it builds with — the first one named, as PasBuild itself
     * chooses — or null when it declares none and the project's own setting stands (ADR-0004).
     */
    val compiler: PascalCompilerKind? = null,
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
     * @param resolved what `pasbuild resolve` answered for the same profiles, when it was asked: its
     *   directories, defines and executable replace the estimate module by module, and it is the only
     *   source of [PasBuildImportPlan.libraryRoots]. A module it does not mention keeps its estimate.
     * @param holdsSources whether a directory has Pascal sources directly in it.
     * @param isDirectory injected, last, so the plan is decided without a disk in the tests.
     */
    fun plan(
        reactor: PasBuildReactor,
        activeProfiles: List<String> = emptyList(),
        isDefined: (String) -> Boolean? = { null },
        windows: Boolean = false,
        resolved: PasBuildResolved? = null,
        holdsSources: (Path) -> Boolean = ::holdsSources,
        isDirectory: (Path) -> Boolean = { Files.isDirectory(it) },
    ): PasBuildImportPlan {
        val warnings = mutableListOf<String>()
        val modules = reactor.buildable
        val answers = resolved?.modules.orEmpty().associateBy { it.directory }
        fun answerFor(module: PasBuildModule): PasBuildResolvedModule? = answers[module.directory.normalize()]
        fun sourceOf(module: PasBuildModule): Path = answerFor(module)?.sourceDirectory ?: module.sourceDirectory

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

        val sourceRoots = modules.map(::sourceOf).filter(isDirectory).distinct()
        // A source directory of `.` holds the tests too; a root cannot be both, and the sources win.
        val testRoots = modules.map { answerFor(it)?.testSourceDirectory ?: it.testSourceDirectory }
            .filter(isDirectory).distinct() - sourceRoots.toSet()

        val defines = LinkedHashMap<String, String>()
        fun define(symbol: String) = defines.putIfAbsent(symbol.lowercase(), symbol)
        // A profile declared on an aggregator applies to its modules, so every file of the reactor is asked.
        reactor.modules.forEach { module ->
            module.project.defines.forEach(::define)
            profiles.mapNotNull(module.project::profile).flatMap { it.defines }.forEach(::define)
        }
        resolved?.modules?.flatMap { it.defines }?.forEach(::define)

        // The root's declaration first, then the modules in order: the first known name decides.
        val compiler = (listOf(reactor.root) + modules).firstNotNullOfOrNull { module ->
            module.compilers.firstNotNullOfOrNull { knownCompiler(it.name) }
        }

        modules.forEach { module ->
            (module.project.unitPaths + module.project.includePaths).distinct().forEach { path ->
                val condition = path.condition ?: return@forEach
                // A condition may name a define of the project itself; the target knows nothing of those.
                val holds = isDefined(condition) == true || defines.containsKey(condition.lowercase())
                if (!holds) {
                    warnings += PascalBundle.message(
                        "pasbuild.import.warning.conditionalPath",
                        sourceOf(module).resolve(path.path).normalize(),
                        condition,
                    )
                }
            }
            val answer = answerFor(module)
            answer?.dependencies?.filter { it.sourceDirectory == null }?.forEach { dependency ->
                warnings += PascalBundle.message(
                    "pasbuild.import.warning.compiledDependency",
                    module.project.name ?: module.directory.fileName,
                    listOfNotNull(dependency.name, dependency.version).joinToString(" "),
                )
            }
            // What the tool answered for is said above, dependency by dependency.
            if (answer == null && module.project.dependencies.isNotEmpty()) {
                warnings += PascalBundle.message(
                    "pasbuild.import.warning.dependencies",
                    module.project.name ?: module.directory.fileName,
                    module.project.dependencies.joinToString { it.name },
                )
            }
            // PasBuild refuses to build a module with a compiler it does not declare (measured): one
            // editor configuration cannot be right for it and for the rest of the project.
            val compilers = module.compilers
            val editor = compiler ?: PascalCompilerKind.FPC
            if (compilers.isNotEmpty() && compilers.none { knownCompiler(it.name) == editor }) {
                warnings += PascalBundle.message(
                    "pasbuild.import.warning.compiler",
                    module.project.name ?: module.directory.fileName,
                    compilers.joinToString { it.name },
                    editor.displayName,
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
            excludedRoots = modules.map { answerFor(it)?.outputDirectory ?: it.outputDirectory }.distinct() - sourceRoots.toSet(),
            defines = defines.values.toList(),
            activeProfiles = profiles,
            mainSource = application?.let { sourceOf(it).resolve(it.project.mainSource!!).normalize() },
            executable = application?.let { answerFor(it)?.executable ?: executableOf(it, windows) },
            warnings = warnings,
            libraryRoots = resolved?.let { libraryRootsOf(reactor, it, isDirectory, holdsSources) }.orEmpty(),
            compiler = compiler,
        )
    }

    /**
     * The directories outside every module of the reactor that hold sources the project compiles
     * against: a sibling's source directory PasBuild names as such, and any unit path with Pascal files
     * directly in it. A unit path of compiled units only — an installed dependency — is not one: there
     * is nothing in it the editor can read. A root under another root is already covered by it.
     */
    private fun libraryRootsOf(
        reactor: PasBuildReactor,
        resolved: PasBuildResolved,
        isDirectory: (Path) -> Boolean,
        holdsSources: (Path) -> Boolean,
    ): List<Path> {
        val projectDirectories = reactor.modules.map { it.directory.normalize() }
        fun outside(path: Path) = projectDirectories.none { path.startsWith(it) }

        val declared = resolved.modules.flatMap { it.dependencies }.mapNotNull { it.sourceDirectory }
        val unitPaths = resolved.modules.flatMap { it.unitPaths }
        val candidates = (declared.filter(isDirectory) + unitPaths.filter { isDirectory(it) && holdsSources(it) })
            .distinct()
            .filter(::outside)
        return candidates
            .filter { root -> candidates.none { other -> other != root && root.startsWith(other) } }
            .take(MAX_LIBRARY_ROOTS)
    }

    /** Whether [directory] has a Pascal source directly in it; a bounded look, not a walk. */
    fun holdsSources(directory: Path): Boolean = runCatching {
        Files.newDirectoryStream(directory).use { entries ->
            entries.asSequence().take(MAX_ENTRIES_LOOKED_AT).any { entry ->
                entry.fileName.toString().substringAfterLast('.', "").lowercase() in SOURCE_EXTENSIONS
            }
        }
    }.getOrDefault(false)

    /** `<outputDirectory>/<executableName>`, with `.exe` on Windows — what `pasbuild resolve` reports. */
    fun executableOf(module: PasBuildModule, windows: Boolean): Path? {
        val name = module.project.executableName ?: return null
        return module.outputDirectory.resolve(if (windows) "$name.exe" else name)
    }

    /** `<name>` of a `<compiler>`, in any case, as one of the compilers the plugin drives; null for another. */
    fun knownCompiler(name: String): PascalCompilerKind? = when (name.trim().lowercase()) {
        "fpc" -> PascalCompilerKind.FPC
        "blaise" -> PascalCompilerKind.BLAISE
        else -> null
    }

    /** More than any project declares; a bound on what another program's answer can make the IDE index. */
    const val MAX_LIBRARY_ROOTS = 64
    private const val MAX_ENTRIES_LOOKED_AT = 5000
    private val SOURCE_EXTENSIONS = setOf("pas", "pp", "inc", "lpr", "dpr")
}
