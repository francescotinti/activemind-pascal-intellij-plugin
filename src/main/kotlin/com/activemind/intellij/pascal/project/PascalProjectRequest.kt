package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalMode
import java.nio.file.Path

/** What a new project starts with. */
enum class PascalProjectKind(private val key: String) {
    /** One program that prints a line: something to press Run on. */
    PROGRAM("wizard.kind.program"),

    /** One unit and no program: a library other projects use. */
    LIBRARY("wizard.kind.library"),

    /** A PasBuild reactor: a library module and a program module that uses it. PasBuild only. */
    MODULES("wizard.kind.modules"),

    /** The directories and the settings, no source. */
    EMPTY("wizard.kind.empty"),
    ;

    override fun toString(): String = PascalBundle.message(key)
}

/**
 * Everything the New Project wizard asks, as one value (1.50.0): the compiler and where it is, the build
 * tool, what the project starts with. The wizard's page only collects it; what it means — which files,
 * which settings, which run configurations — is decided by [PascalNewProject], which needs no page.
 */
data class PascalProjectRequest(
    val compiler: PascalCompilerKind = PascalCompilerKind.FPC,
    /** The compiler's executable; empty leaves the setting as it is (Free Pascal: the `fpc` on PATH). */
    val compilerExecutable: String = "",
    /** Free Pascal only: Blaise has one language and no mode. */
    val mode: PascalMode = PascalMode.OBJFPC,
    /** Free Pascal only; empty means "find them". */
    val fpcSourceDirectory: String = "",
    val kind: PascalProjectKind = PascalProjectKind.PROGRAM,
    val pasBuild: Boolean = false,
    /** Empty means the `pasbuild` on PATH. */
    val pasBuildExecutable: String = "",
    val layout: PascalProjectLayout = PascalProjectLayout(),
) {
    /** A reactor of modules is PasBuild's notion: asking for one is asking for PasBuild. */
    val usesPasBuild: Boolean get() = pasBuild || kind == PascalProjectKind.MODULES
}

/** What [PascalNewProject.create] left on disk, for the wizard to hand to the IDE. */
data class PascalNewProjectFiles(
    /** The file to show when the project opens: the program, or the unit of a library. */
    val open: Path?,
    /** The program Run starts, when the project has one. */
    val program: Path?,
    /** The directory the module's source root is, when there is one for the whole project. */
    val sourceRoot: Path?,
    /** The `project.xml` to import once the project is open, for a PasBuild project. */
    val pasBuildProjectFile: Path?,
)

/** A run configuration a new project is born with. */
sealed interface PascalRunPlan {
    val name: String

    /** Build and run the program. */
    data class Program(override val name: String, val mainSource: Path, val buildWithPasBuild: Boolean) : PascalRunPlan

    /** Run PasBuild goals on the project file. */
    data class Goals(override val name: String, val projectFile: Path, val goals: String) : PascalRunPlan
}

/**
 * The sample sources, per compiler. Each text was built by the compiler it is for before it was written
 * here (2026-12-10: fpc 3.2.3 and Blaise 0.16.2, alone and through PasBuild 1.11.1), and the integration
 * tests build them again.
 *
 * A Free Pascal source pins its mode in the file, so it means the same whatever the command line says. A
 * Blaise source has no directive: Blaise has one language — it tolerates a mode directive (measured), and none of
 * its own sources writes one.
 */
object PascalProjectSources {

    const val LIBRARY_UNIT = "Greeting"

    fun program(name: String, greeting: String, compiler: PascalCompilerKind, mode: PascalMode): String =
        "program $name;\n\n" + directive(compiler, mode) +
            "begin\n  WriteLn('Hello from ${quoted(greeting)}');\nend.\n"

    /** A program that uses the unit of [unit]: the `app` module of a reactor. */
    fun programUsing(name: String, unit: String, compiler: PascalCompilerKind, mode: PascalMode): String =
        "program $name;\n\n" + directive(compiler, mode) +
            "uses\n  $unit;\n\nbegin\n  WriteLn(Greet('$name'));\nend.\n"

    fun unit(name: String, compiler: PascalCompilerKind, mode: PascalMode): String =
        "unit $name;\n\n" + directive(compiler, mode) +
            "interface\n\nfunction Greet(const Name: string): string;\n\nimplementation\n\n" +
            "function Greet(const Name: string): string;\nbegin\n  Result := 'Hello, ' + Name;\nend;\n\nend.\n"

    private fun directive(compiler: PascalCompilerKind, mode: PascalMode): String = when {
        compiler != PascalCompilerKind.FPC -> ""
        mode == PascalMode.DELPHI -> "{\$mode delphi}\n\n"
        else -> "{\$mode objfpc}{\$H+}\n\n"
    }

    private fun quoted(text: String): String = text.trim().replace("'", "''")
}
