package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.intellij.openapi.diagnostic.logger
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

private val LOG = logger<PascalProjectScaffold>()

/** Where a new project keeps its sources and what the compiler writes where (CLAUDE.md §15.2). */
data class PascalProjectLayout(
    val sourceDirectory: String = "src",
    val unitOutputDirectory: String = "out/units",
    val executableOutputDirectory: String = "out/bin",
    val createMainProgram: Boolean = true,
)

/**
 * Lays out a new Free Pascal project and points the settings at it (CLAUDE.md §15.2, §15.6).
 *
 * Three directories are what a Free Pascal build actually needs — where the sources are (`-Fu`), where
 * compiled units go (`-FU`), and where the executable goes (`-FE`) — and deciding them one at a time in
 * a settings dialog is how they end up inconsistent. Creating them together, and writing them into the
 * project's configuration in the same step, is the whole point.
 *
 * Nothing is ever overwritten: the wizard may well be pointed at a directory that already holds work.
 */
object PascalProjectScaffold {

    /**
     * Creates the layout. Returns the file the project opens with — the main program, or the unit of a
     * library — or null when no source was asked for.
     */
    fun create(
        root: Path,
        projectName: String,
        layout: PascalProjectLayout,
        request: PascalProjectRequest = requestFor(layout),
    ): Path? {
        listOf(layout.sourceDirectory, layout.unitOutputDirectory, layout.executableOutputDirectory)
            .forEach { Files.createDirectories(root.resolve(it)) }

        val unitName = identifierFor(projectName)
        val sources = root.resolve(layout.sourceDirectory)
        val (file, text) = when (request.kind) {
            PascalProjectKind.PROGRAM ->
                sources.resolve(mainFileName(projectName, request.compiler)) to
                    PascalProjectSources.program(unitName, unitName, request.compiler, request.mode)
            // Named as the unit is, case included: that is the one spelling every compiler finds.
            PascalProjectKind.LIBRARY ->
                sources.resolve("$unitName.pas") to PascalProjectSources.unit(unitName, request.compiler, request.mode)
            // A reactor of modules is PasBuild's (`PasBuildScaffold`); without it there is nothing to write.
            PascalProjectKind.MODULES, PascalProjectKind.EMPTY -> return null
        }
        if (Files.exists(file)) {
            LOG.info("not overwriting the existing $file")
            return file
        }
        Files.writeString(file, text)
        return file
    }

    /** What the layout alone asks for: the wizard before it knew of compilers and project kinds. */
    private fun requestFor(layout: PascalProjectLayout): PascalProjectRequest = PascalProjectRequest(
        kind = if (layout.createMainProgram) PascalProjectKind.PROGRAM else PascalProjectKind.EMPTY,
        layout = layout,
    )

    /**
     * `demo.lpr` for Free Pascal — the extension Lazarus and fpc give a program — and `demo.pas` for Blaise,
     * which knows nothing of Lazarus.
     */
    fun mainFileName(projectName: String, compiler: PascalCompilerKind): String {
        val extension = if (compiler == PascalCompilerKind.FPC) "lpr" else "pas"
        return identifierFor(projectName).lowercase(Locale.ROOT) + "." + extension
    }

    /**
     * Points the settings at the layout, without touching decisions already made.
     *
     * The compiler path in particular: an empty one is filled in by detection elsewhere, but a path the
     * user chose outranks anything a wizard would guess.
     */
    fun configure(
        settings: PascalToolchainState,
        root: Path,
        projectName: String,
        layout: PascalProjectLayout,
        request: PascalProjectRequest = requestFor(layout),
    ) {
        val source = root.resolve(layout.sourceDirectory)
        if (settings.unitPaths.none { it == source.toString() }) {
            settings.unitPaths.add(source.toString())
        }
        settings.outputUnitDirectory = root.resolve(layout.unitOutputDirectory).toString()
        settings.outputExecutableDirectory = root.resolve(layout.executableOutputDirectory).toString()

        if (request.kind == PascalProjectKind.PROGRAM) {
            settings.mainSourcePath = source.resolve(mainFileName(projectName, request.compiler)).toString()
        }
    }

    /**
     * A project name is a directory name; a program name has to be a Pascal identifier.
     *
     * Spaces and punctuation become underscores, and a leading digit gains one — `2048` is a fine
     * directory and not a name. The result is checked against the lexer rather than against a second
     * copy of the rules.
     */
    fun identifierFor(projectName: String): String {
        val cleaned = projectName.trim().map { if (it.isLetterOrDigit() || it == '_') it else '_' }.joinToString("")
        val candidate = when {
            cleaned.isEmpty() -> "Project"
            cleaned.first().isDigit() -> "_$cleaned"
            else -> cleaned
        }
        // A reserved word survives the character rules — `program Type;` does not compile.
        return if (PascalIdentifiers.isValidIdentifier(candidate)) candidate else "${candidate}_"
    }

}
