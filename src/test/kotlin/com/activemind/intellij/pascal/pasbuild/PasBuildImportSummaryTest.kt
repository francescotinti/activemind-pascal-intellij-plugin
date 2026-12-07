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
}
