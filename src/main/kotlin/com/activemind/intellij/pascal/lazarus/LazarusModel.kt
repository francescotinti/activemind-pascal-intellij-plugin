package com.activemind.intellij.pascal.lazarus

/**
 * What a Lazarus project file says, read out of it (CLAUDE.md §16.3).
 *
 * Deliberately a plain, immutable snapshot with no PSI and no platform types: it is produced by parsing
 * XML, consumed by the project model, and never written back. §16.7 forbids writing these files at all
 * until there is a round-trip story, so there is no mutable counterpart to this model on purpose.
 */
data class LazarusProject(
    val title: String?,
    val formatVersion: Int?,
    val mainUnit: LazarusUnit?,
    val units: List<LazarusUnit>,
    val options: LazarusCompilerOptions,
    val buildModes: List<LazarusBuildMode>,
    val requiredPackages: List<String>,
    /** Macro names seen in this file that are not in the inventoried set. §16.4: never expanded, always reported. */
    val unknownMacros: Set<String>,
) {
    val defaultBuildMode: LazarusBuildMode?
        get() = buildModes.firstOrNull { it.isDefault } ?: buildModes.firstOrNull()
}

data class LazarusUnit(
    val fileName: String,
    val unitName: String?,
    val isPartOfProject: Boolean,
)

data class LazarusBuildMode(
    val name: String,
    val isDefault: Boolean,
    /** Already merged: what this mode states, over what the project states. */
    val options: LazarusCompilerOptions,
)

data class LazarusCompilerOptions(
    val unitPaths: List<String> = emptyList(),
    val includePaths: List<String> = emptyList(),
    val libraryPaths: List<String> = emptyList(),
    val unitOutputDirectory: String? = null,
    val targetFileName: String? = null,
    val targetOs: String? = null,
    val targetCpu: String? = null,
    val syntaxMode: String? = null,
    val customOptions: String? = null,
) {
    /**
     * The `-d` symbols in the custom options.
     *
     * Kept alongside the untouched `customOptions` rather than replacing it: the remaining flags decide
     * what fpc produces, and dropping them would make the reported command differ from the real build.
     */
    val defines: List<String>
        get() = customOptions.orEmpty()
            .split(Regex("\\s+"))
            .filter { it.length > 2 && it.startsWith("-d") }
            .map { it.removePrefix("-d") }

    /** `other` wins wherever it says anything — how Lazarus layers a build mode over the project. */
    fun overriddenBy(other: LazarusCompilerOptions): LazarusCompilerOptions = LazarusCompilerOptions(
        unitPaths = other.unitPaths.ifEmpty { unitPaths },
        includePaths = other.includePaths.ifEmpty { includePaths },
        libraryPaths = other.libraryPaths.ifEmpty { libraryPaths },
        unitOutputDirectory = other.unitOutputDirectory ?: unitOutputDirectory,
        targetFileName = other.targetFileName ?: targetFileName,
        targetOs = other.targetOs ?: targetOs,
        targetCpu = other.targetCpu ?: targetCpu,
        syntaxMode = other.syntaxMode ?: syntaxMode,
        customOptions = other.customOptions ?: customOptions,
    )
}
