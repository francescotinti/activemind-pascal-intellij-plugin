package com.activemind.intellij.pascal.project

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

    /** Creates the layout. Returns the main program, or null when none was asked for. */
    fun create(root: Path, projectName: String, layout: PascalProjectLayout): Path? {
        listOf(layout.sourceDirectory, layout.unitOutputDirectory, layout.executableOutputDirectory)
            .forEach { Files.createDirectories(root.resolve(it)) }

        if (!layout.createMainProgram) {
            return null
        }

        val unitName = identifierFor(projectName)
        val main = root.resolve(layout.sourceDirectory).resolve("${unitName.lowercase(Locale.ROOT)}.lpr")
        if (Files.exists(main)) {
            LOG.info("not overwriting the existing $main")
            return main
        }
        Files.writeString(main, mainProgram(unitName))
        return main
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
    ) {
        val source = root.resolve(layout.sourceDirectory)
        if (settings.unitPaths.none { it == source.toString() }) {
            settings.unitPaths.add(source.toString())
        }
        settings.outputUnitDirectory = root.resolve(layout.unitOutputDirectory).toString()
        settings.outputExecutableDirectory = root.resolve(layout.executableOutputDirectory).toString()

        if (layout.createMainProgram) {
            val fileName = identifierFor(projectName).lowercase(Locale.ROOT)
            settings.mainSourcePath = source.resolve("$fileName.lpr").toString()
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

    private fun mainProgram(name: String): String = """
        program $name;

        {${'$'}mode objfpc}{${'$'}H+}

        begin
          WriteLn('Hello from $name');
        end.
    """.trimIndent() + "\n"
}
