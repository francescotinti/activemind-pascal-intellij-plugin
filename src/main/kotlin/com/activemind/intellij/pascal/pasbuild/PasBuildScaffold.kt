package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.project.PascalProjectKind
import com.activemind.intellij.pascal.project.PascalProjectScaffold
import com.activemind.intellij.pascal.project.PascalProjectSources
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalMode
import com.activemind.intellij.pascal.toolchain.PascalToolchainProbe
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Lays out a new project the way PasBuild expects it (ADR-0004): `project.xml`, `src/main/pascal`,
 * `src/test/pascal`. Filesystem only — `pasbuild init` asks its questions on a terminal and is not run.
 *
 * The file names its compiler (1.50.0): the import reads `<compilers>` and sets the project's compiler from
 * it, so a Blaise project whose file said nothing would come up as a Free Pascal one.
 *
 * A Free Pascal project is born with a `debug` profile. PasBuild has no way to pass a compiler flag from
 * outside, so a project without one cannot be debugged until somebody writes these four lines by hand. A
 * Blaise project has none: the options are fpc's, and a Blaise program is not debugged with GDB.
 *
 * Every shape here was built by PasBuild 1.11.1 with the compiler it names before it was written
 * (2026-12-10), and `PasBuildIntegrationTest` builds them again.
 *
 * Nothing is ever overwritten, like [PascalProjectScaffold]: the wizard may be pointed at existing work.
 */
object PasBuildScaffold {

    const val MAIN_SOURCE = "Main.pas"

    /** The two modules of a reactor, and the program of the second. */
    const val LIBRARY_MODULE = "core"
    const val PROGRAM_MODULE = "app"
    const val MODULE_PROGRAM = "App.pas"

    /**
     * Creates the layout. Returns the file the project opens with — the main program, or the unit of a
     * library — or null when no source was asked for.
     */
    fun create(
        root: Path,
        projectName: String,
        createMainProgram: Boolean,
        compiler: PascalCompilerKind = PascalCompilerKind.FPC,
        mode: PascalMode = PascalMode.OBJFPC,
        kind: PascalProjectKind = if (createMainProgram) PascalProjectKind.PROGRAM else PascalProjectKind.EMPTY,
    ): Path? {
        if (kind == PascalProjectKind.MODULES) return createModules(root, projectName, compiler, mode)

        val sources = layOut(root)
        writeNew(root.resolve(PasBuildProject.FILE_NAME), projectXml(projectName, compiler, kind))
        return when (kind) {
            PascalProjectKind.PROGRAM ->
                writeNew(sources.resolve(MAIN_SOURCE), PascalProjectSources.program("Main", projectName, compiler, mode))
            PascalProjectKind.LIBRARY -> {
                val unit = PascalProjectScaffold.identifierFor(projectName)
                writeNew(sources.resolve("$unit.pas"), PascalProjectSources.unit(unit, compiler, mode))
            }
            else -> null
        }
    }

    /** `core`, a library with one unit, and `app`, a program that uses it, under a root that only lists them. */
    private fun createModules(root: Path, projectName: String, compiler: PascalCompilerKind, mode: PascalMode): Path {
        Files.createDirectories(root)
        writeNew(root.resolve(PasBuildProject.FILE_NAME), reactorXml(projectName, compiler))

        val library = root.resolve(LIBRARY_MODULE)
        writeNew(library.resolve(PasBuildProject.FILE_NAME), moduleXml(LIBRARY_MODULE, "    <packaging>library</packaging>"))
        writeNew(
            layOut(library).resolve(PascalProjectSources.LIBRARY_UNIT + ".pas"),
            PascalProjectSources.unit(PascalProjectSources.LIBRARY_UNIT, compiler, mode),
        )

        val program = root.resolve(PROGRAM_MODULE)
        writeNew(
            program.resolve(PasBuildProject.FILE_NAME),
            moduleXml(
                PROGRAM_MODULE,
                "    <mainSource>$MODULE_PROGRAM</mainSource>\n    <executableName>$PROGRAM_MODULE</executableName>",
                "  <moduleDependencies>\n    <module>../$LIBRARY_MODULE</module>\n  </moduleDependencies>\n",
            ),
        )
        return writeNew(
            layOut(program).resolve(MODULE_PROGRAM),
            PascalProjectSources.programUsing("App", PascalProjectSources.LIBRARY_UNIT, compiler, mode),
        )
    }

    private fun layOut(directory: Path): Path {
        Files.createDirectories(directory.resolve(PasBuildProject.DEFAULT_TEST_SOURCE_DIRECTORY))
        return Files.createDirectories(directory.resolve(PasBuildProject.DEFAULT_SOURCE_DIRECTORY))
    }

    private fun writeNew(file: Path, text: String): Path {
        if (!Files.exists(file)) {
            Files.createDirectories(file.parent)
            Files.writeString(file, text)
        }
        return file
    }

    fun projectXml(
        projectName: String,
        compiler: PascalCompilerKind = PascalCompilerKind.FPC,
        kind: PascalProjectKind = PascalProjectKind.PROGRAM,
    ): String {
        val name = nameFor(projectName)
        val build = if (kind == PascalProjectKind.LIBRARY) {
            "    <packaging>library</packaging>"
        } else {
            val executable = PascalProjectScaffold.identifierFor(name).lowercase(Locale.ROOT)
            "    <mainSource>$MAIN_SOURCE</mainSource>\n    <executableName>${escape(executable)}</executableName>"
        }
        return document(name, build, compilers(compiler) + debugProfile(compiler))
    }

    /** The root of a reactor: it builds nothing itself, and what it says of compiler and profiles its modules inherit. */
    fun reactorXml(projectName: String, compiler: PascalCompilerKind = PascalCompilerKind.FPC): String = document(
        nameFor(projectName),
        "    <packaging>pom</packaging>",
        "\n  <modules>\n    <module>$LIBRARY_MODULE</module>\n    <module>$PROGRAM_MODULE</module>\n  </modules>\n" +
            compilers(compiler) + debugProfile(compiler),
    )

    private fun moduleXml(name: String, build: String, rest: String = ""): String =
        document(name, build, if (rest.isEmpty()) "" else "\n" + rest)

    private fun document(name: String, build: String, rest: String): String =
        "<?xml version=\"1.0\" encoding=\"UTF-8\"?>\n<project>\n  <name>${escape(name)}</name>\n  <version>1.0.0</version>\n\n" +
            "  <build>\n$build\n  </build>\n$rest</project>\n"

    private fun compilers(compiler: PascalCompilerKind): String {
        val entry = when (compiler) {
            PascalCompilerKind.FPC ->
                "      <name>fpc</name>\n      <minimumVersion>${PascalToolchainProbe.MINIMUM_VERSION}</minimumVersion>"
            PascalCompilerKind.BLAISE -> "      <name>blaise</name>"
        }
        return "\n  <compilers>\n    <compiler>\n$entry\n    </compiler>\n  </compilers>\n"
    }

    private fun debugProfile(compiler: PascalCompilerKind): String {
        if (compiler != PascalCompilerKind.FPC) return ""
        return """

  <profiles>
    <!-- pasbuild compile -p debug; the IDE's Debug button adds this profile by itself. -->
    <profile>
      <id>debug</id>
      <compilerOptions>
        <option>-g</option>
        <option>-gw3</option>
        <option>-O-</option>
      </compilerOptions>
    </profile>
  </profiles>
"""
    }

    /**
     * PasBuild refuses a name with anything but letters, digits, hyphens and underscores ("Invalid
     * project name", measured on 1.11.1), and a directory name is free to have spaces.
     */
    fun nameFor(projectName: String): String =
        projectName.trim()
            .map { if (it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' || it == '-' || it == '_') it else '_' }
            .joinToString("")
            .ifEmpty { "project" }

    private fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
