package com.activemind.intellij.pascal.lazarus

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import java.io.File

/**
 * What importing a Lazarus project *would* change, and — separately — applying it (CLAUDE.md §16.5, §16.6).
 *
 * Computing and applying are two steps because §16.6 requires an import to be cancellable and to leave
 * hand-made configuration alone. A plan is inert: it can be shown, discarded, or applied, and everything
 * interesting (what resolves against what, what is already configured, what cannot be resolved at all)
 * has already been decided by the time anyone sees it.
 *
 * The plan only ever **adds**. Nothing configured by hand is removed or overwritten — §16.7 keeps the
 * Lazarus files read-only, and the same courtesy is owed in the other direction.
 */
data class LazarusImportPlan(
    val mainSourcePath: String?,
    val unitPathsToAdd: List<String>,
    val includePathsToAdd: List<String>,
    val libraryPathsToAdd: List<String>,
    val definesToAdd: List<String>,
    val outputUnitDirectory: String?,
    val targetOs: String?,
    val targetCpu: String?,
    /** Everything the import declined to do, in the user's language. Never silently dropped. */
    val warnings: List<String>,
) {
    val isEmpty: Boolean
        get() = mainSourcePath == null &&
            unitPathsToAdd.isEmpty() && includePathsToAdd.isEmpty() && libraryPathsToAdd.isEmpty() &&
            definesToAdd.isEmpty() && outputUnitDirectory == null && targetOs == null && targetCpu == null

    fun applyTo(state: PascalToolchainState) {
        mainSourcePath?.let { state.mainSourcePath = it }
        state.unitPaths.addAll(unitPathsToAdd)
        state.includePaths.addAll(includePathsToAdd)
        state.libraryPaths.addAll(libraryPathsToAdd)
        state.defines.addAll(definesToAdd)
        outputUnitDirectory?.let { state.outputUnitDirectory = it }
        targetOs?.let { state.targetOs = it }
        targetCpu?.let { state.targetCpu = it }
    }
}

object LazarusImport {

    /**
     * @param baseDirectory the directory holding the `.lpi`; every relative path in it is relative to this.
     * @param buildMode the mode to import, or null for the project's default.
     */
    fun plan(
        project: LazarusProject,
        baseDirectory: File,
        current: PascalToolchainState,
        buildMode: String? = null,
    ): LazarusImportPlan {
        val warnings = mutableListOf<String>()

        val mode = when {
            buildMode == null -> project.defaultBuildMode
            else -> project.buildModes.firstOrNull { it.name.equals(buildMode, ignoreCase = true) }
                ?: project.defaultBuildMode.also {
                    warnings += PascalBundle.message("lazarus.import.warning.unknownBuildMode", buildMode)
                }
        }
        val options = mode?.options ?: project.options

        project.unknownMacros.forEach {
            warnings += PascalBundle.message("lazarus.import.warning.unknownMacro", it)
        }

        fun resolve(paths: List<String>, configured: List<String>): List<String> {
            val known = configured.map(::canonical).toMutableSet()
            return paths.mapNotNull { path ->
                if (containsMacro(path)) {
                    warnings += PascalBundle.message("lazarus.import.warning.macroInPath", path)
                    return@mapNotNull null
                }
                val absolute = absolutePath(path, baseDirectory)
                if (!known.add(canonical(absolute))) null else absolute
            }
        }

        return LazarusImportPlan(
            mainSourcePath = project.mainUnit
                ?.fileName
                ?.takeUnless(::containsMacro)
                ?.let { absolutePath(it, baseDirectory) },
            unitPathsToAdd = resolve(options.unitPaths, current.unitPaths),
            includePathsToAdd = resolve(options.includePaths, current.includePaths),
            libraryPathsToAdd = resolve(options.libraryPaths, current.libraryPaths),
            definesToAdd = options.defines.filterNot { define ->
                current.defines.any { it.equals(define, ignoreCase = true) }
            },
            // These are single-valued settings, so importing them *would* overwrite. Only fill in blanks:
            // an explicit choice outranks whatever a project file happens to say (§16.6).
            outputUnitDirectory = options.unitOutputDirectory
                ?.takeUnless(::containsMacro)
                ?.takeIf { current.outputUnitDirectory.isBlank() }
                ?.let { absolutePath(it, baseDirectory) },
            targetOs = options.targetOs?.takeIf { current.targetOs.isBlank() },
            targetCpu = options.targetCpu?.takeIf { current.targetCpu.isBlank() },
            warnings = warnings,
        )
    }

    private fun containsMacro(path: String): Boolean = path.contains("$(")

    private fun absolutePath(path: String, baseDirectory: File): String {
        val file = File(path)
        return (if (file.isAbsolute) file else File(baseDirectory, path)).normalize().path
    }

    /** For deciding "already configured": the same directory written two ways is one directory. */
    private fun canonical(path: String): String = File(path).normalize().path.trimEnd(File.separatorChar)
}
