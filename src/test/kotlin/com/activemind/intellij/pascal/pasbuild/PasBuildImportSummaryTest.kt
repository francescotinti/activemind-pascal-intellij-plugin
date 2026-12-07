package com.activemind.intellij.pascal.pasbuild

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.file.Paths

class PasBuildImportSummaryTest {

    private val base = Paths.get("/work/app").toAbsolutePath()

    @Test
    fun `the summary names every root, the entry point and the warnings, and omits empty sections`() {
        val text = PasBuildImportSummary.render(
            PasBuildImportPlan(
                projectFile = base.resolve("project.xml"),
                sourceRoots = listOf(base.resolve("src/main/pascal")),
                testRoots = emptyList(),
                excludedRoots = listOf(base.resolve("target")),
                defines = listOf("DEBUG"),
                activeProfiles = listOf("debug"),
                mainSource = base.resolve("src/main/pascal/Main.pas"),
                executable = base.resolve("target/demo"),
                warnings = listOf("something worth knowing"),
                libraryRoots = listOf(base.resolveSibling("core/src/main/pascal")),
            ),
        )

        assertTrue(text, text.contains(base.resolve("src/main/pascal").toString()))
        assertTrue(text, text.contains(base.resolve("target").toString()))
        assertTrue(text, text.contains("DEBUG"))
        assertTrue(text, text.contains(base.resolve("target/demo").toString()))
        assertTrue(text, text.contains("something worth knowing"))
        assertTrue(text, text.contains("Source roots:"))
        assertTrue(text, text.contains(base.resolveSibling("core/src/main/pascal").toString()))
        assertFalse("no test roots, no section for them", text.contains("Test source roots:"))
    }

    private fun plan(warnings: List<String> = emptyList(), libraries: Int = 0) = PasBuildImportPlan(
        projectFile = base.resolve("project.xml"),
        sourceRoots = listOf(base.resolve("src/main/pascal")),
        testRoots = emptyList(),
        excludedRoots = emptyList(),
        defines = emptyList(),
        activeProfiles = emptyList(),
        mainSource = null,
        executable = null,
        warnings = warnings,
        libraryRoots = (1..libraries).map { base.resolveSibling("dependency$it") },
    )

    @Test
    fun `an import that did not ask the tool says what it always said`() {
        val text = PasBuildImportSummary.outcome(plan(listOf("known")), plan(listOf("known")), null)

        assertTrue(text, text.startsWith("Imported 1 source root(s)"))
        assertFalse("what the dialog already showed is not repeated", text.contains("known"))
        assertFalse(text, text.contains("dependency"))
    }

    @Test
    fun `what the tool's answer added after the dialog is said`() {
        val text = PasBuildImportSummary.outcome(plan(listOf("known")), plan(listOf("known", "core comes compiled"), libraries = 2), null)

        assertTrue(text, text.contains("2 dependency folder(s)"))
        assertTrue(text, text.contains("core comes compiled"))
        assertFalse(text, text.contains("known\n") || text.endsWith("known"))
    }

    @Test
    fun `a tool that could not be asked is said, with its reason`() {
        val text = PasBuildImportSummary.outcome(plan(), plan(), "Dependency \"nope:1.0.0\" not found")

        assertTrue(text, text.contains("nope:1.0.0"))
        assertTrue(text, text.contains("what project.xml says"))
    }
}
