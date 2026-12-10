package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.pasbuild.PasBuildProject
import com.activemind.intellij.pascal.pasbuild.PasBuildScaffold
import com.activemind.intellij.pascal.pasbuild.PasBuildState
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import java.nio.file.Path

/**
 * What the New Project wizard does with a [PascalProjectRequest] (1.50.0): the files, the settings, the run
 * configurations. No page, no project and no IDE are needed to ask it, which is why it can be tested — and
 * why the wizard's own step is only fields and three calls.
 *
 * Filesystem and settings only (CLAUDE.md 0-bis 3): the module, its roots and the import of a PasBuild
 * project happen once the project is open (`PascalGeneratedFileOpener`).
 */
object PascalNewProject {

    fun create(root: Path, projectName: String, request: PascalProjectRequest): PascalNewProjectFiles {
        if (!request.usesPasBuild) {
            val file = PascalProjectScaffold.create(root, projectName, request.layout, request)
            return PascalNewProjectFiles(
                open = file,
                program = file.takeIf { request.kind == PascalProjectKind.PROGRAM },
                sourceRoot = root.resolve(request.layout.sourceDirectory),
                pasBuildProjectFile = null,
            )
        }
        val file = PasBuildScaffold.create(
            root, projectName, request.kind == PascalProjectKind.PROGRAM, request.compiler, request.mode, request.kind,
        )
        return PascalNewProjectFiles(
            open = file,
            program = file.takeIf { request.kind == PascalProjectKind.PROGRAM || request.kind == PascalProjectKind.MODULES },
            // A reactor has a source root per module and none of its own: the import contributes them.
            sourceRoot = root.resolve(PasBuildProject.DEFAULT_SOURCE_DIRECTORY).takeIf { request.kind != PascalProjectKind.MODULES },
            pasBuildProjectFile = root.resolve(PasBuildProject.FILE_NAME),
        )
    }

    /**
     * Writes what was chosen into the project's settings, and nothing that was not: an empty field leaves
     * the setting alone. [fpcOnPath] is the `fpc` found on the machine, used only for a Free Pascal project
     * whose executable nobody named — a compiler someone chose outranks one that was found.
     */
    fun configure(
        toolchain: PascalToolchainState,
        pasBuild: PasBuildState,
        root: Path,
        projectName: String,
        request: PascalProjectRequest,
        fpcOnPath: String?,
    ) {
        toolchain.compilerKind = request.compiler.name
        val executable = request.compilerExecutable.trim()
        when (request.compiler) {
            PascalCompilerKind.FPC -> {
                toolchain.mode = request.mode.name
                if (executable.isNotEmpty()) toolchain.fpcExecutablePath = executable
                if (request.fpcSourceDirectory.isNotBlank()) toolchain.fpcSourceDirectory = request.fpcSourceDirectory.trim()
            }
            // Never looked for on the machine: only the path somebody gave.
            PascalCompilerKind.BLAISE -> if (executable.isNotEmpty()) toolchain.blaiseExecutablePath = executable
        }
        // PasBuild drives Free Pascal by default, so a PasBuild project for Blaise does not need an fpc.
        if (toolchain.fpcExecutablePath.isEmpty() && request.compiler == PascalCompilerKind.FPC && fpcOnPath != null) {
            toolchain.fpcExecutablePath = fpcOnPath
        }
        if (request.pasBuildExecutable.isNotBlank()) pasBuild.pasbuildExecutablePath = request.pasBuildExecutable.trim()

        // PasBuild decides its own directories, and the import writes them; the three of a plain project are ours.
        if (!request.usesPasBuild) PascalProjectScaffold.configure(toolchain, root, projectName, request.layout, request)
    }

    /**
     * The run configurations a new project is born with, the first being the one selected.
     *
     * A program gets the configuration that builds and runs it — through PasBuild when the project is
     * PasBuild's and the tool is there ([pasBuildAvailable]); without the tool it still runs, with the
     * compiler directly. A PasBuild project also gets its `compile` goal, which for a library is the only
     * thing there is to run.
     */
    fun runPlans(
        projectName: String,
        files: PascalNewProjectFiles,
        request: PascalProjectRequest,
        pasBuildAvailable: Boolean,
    ): List<PascalRunPlan> {
        val plans = mutableListOf<PascalRunPlan>()
        files.program?.let { program ->
            plans += PascalRunPlan.Program(
                name = program.fileName.toString().substringBeforeLast('.'),
                mainSource = program,
                buildWithPasBuild = request.usesPasBuild && pasBuildAvailable,
            )
        }
        files.pasBuildProjectFile?.let { projectFile ->
            plans += PascalRunPlan.Goals("${PasBuildScaffold.nameFor(projectName)} [compile]", projectFile, "compile")
        }
        return plans
    }
}
