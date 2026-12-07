package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.project.PascalProjectScaffold
import java.nio.file.Files
import java.nio.file.Path
import java.util.Locale

/**
 * Lays out a new project the way PasBuild expects it (ADR-0004): `project.xml`, `src/main/pascal`,
 * `src/test/pascal`. Filesystem only — `pasbuild init` asks its questions on a terminal and is not run.
 *
 * The file is born with a `debug` profile. PasBuild has no way to pass a compiler flag from outside, so
 * a project without one cannot be debugged until somebody writes these four lines by hand.
 *
 * Nothing is ever overwritten, like [PascalProjectScaffold]: the wizard may be pointed at existing work.
 */
object PasBuildScaffold {

    const val MAIN_SOURCE = "Main.pas"

    /** Creates the layout. Returns the main program, or null when none was asked for. */
    fun create(root: Path, projectName: String, createMainProgram: Boolean): Path? {
        val sources = Files.createDirectories(root.resolve(PasBuildProject.DEFAULT_SOURCE_DIRECTORY))
        Files.createDirectories(root.resolve(PasBuildProject.DEFAULT_TEST_SOURCE_DIRECTORY))

        val projectFile = root.resolve(PasBuildProject.FILE_NAME)
        if (!Files.exists(projectFile)) Files.writeString(projectFile, projectXml(projectName))

        if (!createMainProgram) return null
        val main = sources.resolve(MAIN_SOURCE)
        if (!Files.exists(main)) Files.writeString(main, mainProgram(projectName))
        return main
    }

    fun projectXml(projectName: String): String {
        val name = nameFor(projectName)
        val executable = PascalProjectScaffold.identifierFor(name).lowercase(Locale.ROOT)
        return """
            <?xml version="1.0" encoding="UTF-8"?>
            <project>
              <name>${escape(name)}</name>
              <version>1.0.0</version>

              <build>
                <mainSource>$MAIN_SOURCE</mainSource>
                <executableName>${escape(executable)}</executableName>
              </build>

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
            </project>
        """.trimIndent() + "\n"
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

    private fun mainProgram(projectName: String): String = """
        program Main;

        {${'$'}mode objfpc}{${'$'}H+}

        begin
          WriteLn('Hello from ${projectName.trim().replace("'", "''")}');
        end.
    """.trimIndent() + "\n"

    private fun escape(text: String): String =
        text.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
}
