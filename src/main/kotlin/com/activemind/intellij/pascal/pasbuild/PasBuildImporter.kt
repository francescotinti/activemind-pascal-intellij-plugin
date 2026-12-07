package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.project.PascalContributedRoots
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.activemind.intellij.pascal.project.PascalLibraryRoots
import com.activemind.intellij.pascal.project.PascalProjectModule
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import com.intellij.openapi.project.Project
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Applies a [PasBuildImportPlan] to the IDE project, replacing what the previous import contributed.
 *
 * Runs on a user action in an open project, never on open (§27.4, 0-bis 3). The settings half is
 * [applyToSettings], a function of two state objects, so that "a reload does not touch what was typed by
 * hand" is tested without a module; the roots go through [PascalProjectModule.applyRoots].
 */
object PasBuildImporter {

    fun apply(project: Project, plan: PasBuildImportPlan, fingerprint: String?) {
        val pasbuild = PasBuildSettings.getInstance(project).state
        val toolchain = PascalToolchainSettings.getInstance(project).state

        val previousRoots = PascalContributedRoots(
            sources = pasbuild.contributedSourceRoots.map(Paths::get),
            tests = pasbuild.contributedTestRoots.map(Paths::get),
            excluded = pasbuild.contributedExcludedRoots.map(Paths::get),
        )
        val nextRoots = PascalContributedRoots(plan.sourceRoots, plan.testRoots, plan.excludedRoots)
        PascalProjectModule.applyRoots(project, plan.projectFile.parent, previousRoots, nextRoots)

        val configurationChanged = applyToSettings(plan, pasbuild, toolchain)
        pasbuild.importedFingerprint = fingerprint.orEmpty()

        // The source roots are unit paths now, and the step policy of the debugger reads those.
        PascalLibraryRoots.getInstance(project).refresh()
        // Every write of the defines goes through here (0-bis 14); a reindex nobody needs is not free.
        if (configurationChanged) PascalDefinesSettings.getInstance(project).configurationChanged()
    }

    /**
     * Imports the project file at [projectFile] as it is on disk, with no profile, no dialog and no
     * process: for the New Project wizard, whose file it is. Returns whether there was anything to import.
     */
    fun importFromDisk(project: Project, projectFile: Path): Boolean {
        val reactor = PasBuildReactorReader.read(projectFile) { path ->
            path.takeIf(Files::isRegularFile)?.let(Files::readString)
        } ?: return false
        val plan = PasBuildImportAction.planFor(project, reactor, emptyList())
        if (plan.isEmpty) return false
        apply(project, plan, PasBuildProjectService.fingerprintOf(reactor))
        return true
    }

    /**
     * @return whether the set of defines or the compiler changed, which is what the conditional
     *   configuration must hear.
     */
    fun applyToSettings(plan: PasBuildImportPlan, pasbuild: PasBuildState, toolchain: PascalToolchainState): Boolean {
        val definesBefore = toolchain.defines.map { it.lowercase() }.toSet()
        val compilerBefore = PascalCompilerKind.byName(toolchain.compilerKind)

        // What the project file declares is what PasBuild builds with, and PasBuild refuses any other
        // (measured): the editor follows. A file that declares nothing leaves the setting to the user.
        plan.compiler?.let { toolchain.compilerKind = it.name }

        pasbuild.contributedDefines = replace(toolchain.defines, pasbuild.contributedDefines, plan.defines) { it.lowercase() }
        // The compiler's -Fu when Run builds with fpc directly, and the directories the debugger steps into.
        pasbuild.contributedUnitPaths =
            replace(toolchain.unitPaths, pasbuild.contributedUnitPaths, plan.sourceRoots.map(Path::toString)) { it }

        // A single-valued setting: filled when blank, replaced only where the previous import wrote it.
        val mainSource = plan.mainSource?.toString().orEmpty()
        if (toolchain.mainSourcePath.isBlank() || toolchain.mainSourcePath == pasbuild.contributedMainSourcePath) {
            toolchain.mainSourcePath = mainSource
            pasbuild.contributedMainSourcePath = mainSource
        } else {
            pasbuild.contributedMainSourcePath = ""
        }

        pasbuild.projectFilePath = plan.projectFile.toString()
        pasbuild.activeProfiles = plan.activeProfiles.toMutableList()
        pasbuild.contributedSourceRoots = plan.sourceRoots.map(Path::toString).toMutableList()
        pasbuild.contributedTestRoots = plan.testRoots.map(Path::toString).toMutableList()
        pasbuild.contributedExcludedRoots = plan.excludedRoots.map(Path::toString).toMutableList()
        pasbuild.executablePath = plan.executable?.toString().orEmpty()
        // Replaced whole: nobody types these, they are the tool's answer or nothing.
        pasbuild.contributedLibraryRoots = plan.libraryRoots.map(Path::toString).toMutableList()

        return definesBefore != toolchain.defines.map { it.lowercase() }.toSet() ||
            compilerBefore != PascalCompilerKind.byName(toolchain.compilerKind)
    }

    /**
     * Removes from [target] what the last import put there, adds what this one brings and is not already
     * present, and returns what was actually added — a value the user had typed anyway is theirs, not
     * the import's, and a later reload must leave it.
     */
    private fun replace(
        target: MutableList<String>,
        contributed: List<String>,
        wanted: List<String>,
        key: (String) -> String,
    ): MutableList<String> {
        val old = contributed.map(key).toSet()
        target.removeAll { key(it) in old }
        val present = target.map(key).toMutableSet()
        val added = wanted.filter { present.add(key(it)) }
        target.addAll(added)
        return added.toMutableList()
    }
}
