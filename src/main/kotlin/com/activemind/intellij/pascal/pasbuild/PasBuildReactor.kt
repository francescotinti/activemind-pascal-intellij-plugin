package com.activemind.intellij.pascal.pasbuild

import java.nio.file.Path

/** One `project.xml` and where it is. Every path the file mentions is relative to [directory]. */
data class PasBuildModule(
    val projectFile: Path,
    val project: PasBuildProject,
    /** The compilers of the nearest aggregator that declares some; a module's own are not merged with them. */
    val inheritedCompilers: List<PasBuildCompiler>,
) {
    val directory: Path get() = projectFile.parent

    /** What PasBuild builds this module with: its own declaration, else the aggregator's, else anything. */
    val compilers: List<PasBuildCompiler> get() = project.compilers.ifEmpty { inheritedCompilers }

    val sourceDirectory: Path get() = directory.resolve(project.sourceDirectory).normalize()
    val testSourceDirectory: Path get() = directory.resolve(project.testSourceDirectory).normalize()
    val outputDirectory: Path get() = directory.resolve(project.outputDirectory).normalize()
}

enum class PasBuildReactorProblemKind {
    /** A `<module>` names a directory with no readable PasBuild `project.xml`. */
    MODULE_NOT_READABLE,

    /** A `<module>` leads back to a file already read: a cycle, or the same module listed twice. */
    MODULE_REPEATED,

    /** More modules than any real project has; reading stopped. */
    TOO_MANY_MODULES,
}

data class PasBuildReactorProblem(val kind: PasBuildReactorProblemKind, val projectFile: Path)

/**
 * A root `project.xml` and every module reachable from it, aggregators included, in declaration order
 * (depth first) — the order PasBuild lists them before it sorts by dependency.
 */
data class PasBuildReactor(
    val root: PasBuildModule,
    val modules: List<PasBuildModule>,
    val problems: List<PasBuildReactorProblem>,
) {
    /** The modules that have sources: everything but the aggregators. */
    val buildable: List<PasBuildModule> get() = modules.filter { it.project.type != PasBuildProjectType.POM }
}

/**
 * Follows `<modules>` from a root file. Platform-free: the caller says how a file is loaded.
 *
 * Only **declared** paths are followed — nothing is scanned (CLAUDE.md §0.1). A module that cannot be
 * read, or that was already read, is reported and skipped; the rest of the reactor is still returned,
 * because half a project in the editor is better than none while somebody is editing the other half.
 */
object PasBuildReactorReader {

    /** Far above any real reactor (Blaise's own has six); a bound so that a hostile tree ends. */
    const val MAX_MODULES = 2000

    fun read(rootFile: Path, load: (Path) -> String?): PasBuildReactor? {
        val normalizedRoot = rootFile.toAbsolutePath().normalize()
        val rootProject = load(normalizedRoot)?.let(PasBuildProjectReader::read) ?: return null

        val modules = mutableListOf<PasBuildModule>()
        val problems = mutableListOf<PasBuildReactorProblem>()
        val seen = mutableSetOf<Path>()

        fun visit(file: Path, project: PasBuildProject, inherited: List<PasBuildCompiler>) {
            seen.add(file) // not `+=`: a Path is an Iterable of its own segments
            val module = PasBuildModule(file, project, inherited)
            modules += module
            for (child in project.modules) {
                val childFile = module.directory.resolve(child).resolve(PasBuildProject.FILE_NAME).normalize()
                when {
                    childFile in seen ->
                        problems += PasBuildReactorProblem(PasBuildReactorProblemKind.MODULE_REPEATED, childFile)
                    modules.size >= MAX_MODULES -> {
                        problems += PasBuildReactorProblem(PasBuildReactorProblemKind.TOO_MANY_MODULES, childFile)
                        return
                    }
                    else -> {
                        val childProject = load(childFile)?.let(PasBuildProjectReader::read)
                        if (childProject == null) {
                            problems += PasBuildReactorProblem(PasBuildReactorProblemKind.MODULE_NOT_READABLE, childFile)
                        } else {
                            visit(childFile, childProject, module.compilers)
                        }
                    }
                }
            }
        }

        visit(normalizedRoot, rootProject, emptyList())
        return PasBuildReactor(modules.first(), modules, problems)
    }
}
