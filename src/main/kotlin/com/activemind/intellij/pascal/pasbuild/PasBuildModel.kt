package com.activemind.intellij.pascal.pasbuild

/**
 * What a PasBuild `project.xml` says, as written (ADR-0004). Immutable; no path is resolved here.
 *
 * The conventions PasBuild applies when an element is absent are answered by the properties below
 * ([sourceDirectory], [outputDirectory], [executableName]…), so every consumer reads one default and the
 * reader stays a transcription of the file. They were checked against `pasbuild resolve` 1.11.1.
 */
data class PasBuildProject(
    val name: String?,
    val version: String?,
    /** `<build><packaging>` or its older spelling `<projectType>`; absent means an application. */
    val declaredType: String?,
    val mainSource: String?,
    val declaredExecutableName: String?,
    val declaredSourceDirectory: String?,
    val declaredTestSourceDirectory: String?,
    val declaredOutputDirectory: String?,
    val manualUnitPaths: Boolean,
    val unitPaths: List<PasBuildPath>,
    val includePaths: List<PasBuildPath>,
    val defines: List<String>,
    val compilerOptions: List<String>,
    val compilers: List<PasBuildCompiler>,
    val profiles: List<PasBuildProfile>,
    /** Child module directories of an aggregator, relative to this file's directory, in build order. */
    val modules: List<String>,
    /** Sibling modules this one compiles against, relative to this file's directory. */
    val moduleDependencies: List<String>,
    val dependencies: List<PasBuildDependency>,
    val testSource: String?,
) {
    val type: PasBuildProjectType get() = PasBuildProjectType.of(declaredType)

    /** Relative to the project file's directory; `.` is legal and means the directory itself. */
    val sourceDirectory: String get() = declaredSourceDirectory ?: DEFAULT_SOURCE_DIRECTORY

    val testSourceDirectory: String get() = declaredTestSourceDirectory ?: DEFAULT_TEST_SOURCE_DIRECTORY

    val outputDirectory: String get() = declaredOutputDirectory ?: DEFAULT_OUTPUT_DIRECTORY

    /** Without the platform's extension. PasBuild falls back to the project name, measured on a library. */
    val executableName: String? get() = declaredExecutableName ?: name

    fun profile(id: String): PasBuildProfile? = profiles.firstOrNull { it.id.equals(id, ignoreCase = true) }

    companion object {
        const val FILE_NAME = "project.xml"
        const val DEFAULT_SOURCE_DIRECTORY = "src/main/pascal"
        const val DEFAULT_TEST_SOURCE_DIRECTORY = "src/test/pascal"
        const val DEFAULT_OUTPUT_DIRECTORY = "target"
    }
}

enum class PasBuildProjectType {
    APPLICATION,
    LIBRARY,

    /** An aggregator: it has modules and no sources of its own. */
    POM;

    companion object {
        /** An unknown word is an application, as an absent one is: PasBuild decides, the editor does not refuse. */
        fun of(text: String?): PasBuildProjectType = when (text?.trim()?.lowercase()) {
            "library" -> LIBRARY
            "pom" -> POM
            else -> APPLICATION
        }
    }
}

/** A `<path>` of `<unitPaths>`/`<includePaths>`: relative to the source directory, optionally conditional. */
data class PasBuildPath(val path: String, val condition: String?)

/** A `<compiler>` the project declares it builds with; [name] is `fpc` or `blaise`, in any case. */
data class PasBuildCompiler(val name: String, val minimumVersion: String?)

data class PasBuildProfile(val id: String, val defines: List<String>, val compilerOptions: List<String>)

/** An external dependency, found by PasBuild in `~/.pasbuild/repository` or fetched from a registry. */
data class PasBuildDependency(val name: String, val version: String?)
