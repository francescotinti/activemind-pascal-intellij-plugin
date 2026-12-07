package com.activemind.intellij.pascal.pasbuild

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.nio.file.Path
import java.nio.file.Paths

/**
 * Reading what `pasbuild resolve` prints. The fixtures are the tool's own output (PasBuild 1.11.1,
 * measured 2026-12-07) with the directories shortened: one flat object for a single project, a `modules`
 * array under an aggregator, paths relative to each `projectDir` unless they leave it.
 */
class PasBuildResolveReaderTest {

    private val base: Path = Paths.get("/work").toAbsolutePath()

    private val single = """
        {
          "project": {
            "name": "demo", "version": "1.0.0", "projectType": "application",
            "projectDir": "$base/single", "mainSource": "Main.pas", "executableName": "demo"
          },
          "activeProfiles": [], "availableProfiles": ["debug"],
          "compiler": { "executable": "fpc", "compilerName": "FPC", "commandLine": "fpc -Mobjfpc" },
          "defines": ["APPDEF"],
          "unitPaths": ["src/main/pascal", "src/main/pascal/util", "$base/repo/core/1.0.0/fpc-x86_64-linux-3.2.3/units", "target/units"],
          "includePaths": ["target"],
          "dependencies": [ { "name": "core", "version": "1.0.0", "type": "external" } ],
          "test": { "testSource": "TestRunner.pas" },
          "directories": { "source": "src/main/pascal", "testSource": "src/test/pascal", "resources": "src/main/resources" },
          "output": { "directory": "target", "unitDirectory": "target/units", "executable": "target/demo" }
        }
    """

    private val multi = """
        {
          "project": { "name": "multi", "version": "1.0.0", "projectType": "pom", "projectDir": "$base/multi" },
          "activeProfiles": [], "availableProfiles": [], "buildOrder": ["core", "app"],
          "modules": [
            {
              "name": "core", "projectType": "library", "projectDir": "$base/multi/core", "executableName": "core",
              "defines": [], "unitPaths": ["src/main/pascal", "target/units"], "includePaths": ["target"],
              "dependencies": [],
              "directories": { "source": "src/main/pascal", "testSource": "src/test/pascal" },
              "output": { "directory": "target", "unitDirectory": "target/units" }
            },
            {
              "name": "app", "projectType": "application", "projectDir": "$base/multi/app",
              "mainSource": "App.pas", "executableName": "app",
              "defines": ["X"], "unitPaths": ["src/main/pascal", "$base/multi/core/target/units", "target/units"],
              "includePaths": ["target"],
              "dependencies": [
                { "name": "core", "version": "1.0.0", "type": "local", "projectDir": "$base/multi/core",
                  "sourceDir": "$base/multi/core/src/main/pascal", "unitDir": "$base/multi/core/target/units" }
              ],
              "directories": { "source": "src/main/pascal", "testSource": "src/test/pascal" },
              "output": { "directory": "target", "unitDirectory": "target/units", "executable": "target/app" }
            }
          ]
        }
    """

    @Test
    fun `a single project is one module, with every path made absolute against its directory`() {
        val module = PasBuildResolveReader.read(single)!!.modules.single()

        assertEquals("demo", module.name)
        assertEquals(base.resolve("single"), module.directory)
        assertEquals(PasBuildProjectType.APPLICATION, module.type)
        assertEquals(listOf("APPDEF"), module.defines)
        assertEquals(base.resolve("single/src/main/pascal"), module.sourceDirectory)
        assertEquals(base.resolve("single/src/test/pascal"), module.testSourceDirectory)
        assertEquals(base.resolve("single/target"), module.outputDirectory)
        assertEquals(base.resolve("single/target/demo"), module.executable)
        assertEquals(
            listOf(
                base.resolve("single/src/main/pascal"),
                base.resolve("single/src/main/pascal/util"),
                base.resolve("repo/core/1.0.0/fpc-x86_64-linux-3.2.3/units"),
                base.resolve("single/target/units"),
            ),
            module.unitPaths,
        )
    }

    @Test
    fun `an external dependency has a name and no sources`() {
        val dependency = PasBuildResolveReader.read(single)!!.modules.single().dependencies.single()

        assertEquals("core", dependency.name)
        assertEquals("1.0.0", dependency.version)
        assertEquals("external", dependency.type)
        assertNull(dependency.sourceDirectory)
    }

    @Test
    fun `an aggregator gives its modules and is not one itself`() {
        val resolved = PasBuildResolveReader.read(multi)!!

        assertEquals(listOf("core", "app"), resolved.modules.map { it.name })
        val app = resolved.modules[1]
        assertEquals(base.resolve("multi/app/target/app"), app.executable)
        assertNull("a library has no executable", resolved.modules[0].executable)
        assertEquals(base.resolve("multi/core/src/main/pascal"), app.dependencies.single().sourceDirectory)
    }

    @Test
    fun `what is not the tool's JSON is not read`() {
        assertNull(PasBuildResolveReader.read(""))
        assertNull(PasBuildResolveReader.read("[ERROR] Invalid XML in project.xml"))
        assertNull(PasBuildResolveReader.read("[1, 2]"))
        assertNull(PasBuildResolveReader.read("""{ "project": { "name": "x" } }"""))
        assertNull("truncated", PasBuildResolveReader.read(single.trimIndent().dropLast(40)))
        assertNull("over the size limit", PasBuildResolveReader.read(" ".repeat(PasBuildResolveReader.MAX_CHARACTERS) + single))
    }

    @Test
    fun `a field of the wrong shape costs that field, not the module`() {
        val odd = """
            { "project": { "name": "odd", "projectDir": "$base/odd" },
              "defines": "APPDEF", "unitPaths": [1, "src", {"a": 1}, "bad\u0000path"],
              "dependencies": [ "core", { "version": "1" }, { "name": "ok" } ], "output": [] }
        """
        val module = PasBuildResolveReader.read(odd)
        assertNotNull(module)
        with(module!!.modules.single()) {
            assertEquals(emptyList<String>(), defines)
            assertEquals(listOf(base.resolve("odd/src")), unitPaths)
            assertEquals(listOf("ok"), dependencies.map { it.name })
            assertNull(executable)
        }
    }
}
