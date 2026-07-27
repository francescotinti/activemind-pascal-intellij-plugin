package com.activemind.intellij.pascal.lazarus

import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What the confirmation dialog says before anything changes (CLAUDE.md §16.6).
 *
 * Everything the import will do has to appear here, and so does everything it declined to do — a warning
 * that is computed and then not shown is the same as no warning.
 */
class LazarusImportSummaryTest {

    private fun plan(
        mainSourcePath: String? = null,
        unitPaths: List<String> = emptyList(),
        defines: List<String> = emptyList(),
        warnings: List<String> = emptyList(),
    ) = LazarusImportPlan(
        mainSourcePath = mainSourcePath,
        unitPathsToAdd = unitPaths,
        includePathsToAdd = emptyList(),
        libraryPathsToAdd = emptyList(),
        definesToAdd = defines,
        outputUnitDirectory = null,
        targetOs = null,
        targetCpu = null,
        warnings = warnings,
    )

    @Test
    fun `every change appears`() {
        val text = LazarusImportSummary.render(
            plan(
                mainSourcePath = "/projects/demo/demo.lpr",
                unitPaths = listOf("/projects/demo/src", "/projects/shared"),
                defines = listOf("DEBUG"),
            )
        )
        assertTrue(text, text.contains("/projects/demo/demo.lpr"))
        assertTrue(text, text.contains("/projects/demo/src"))
        assertTrue(text, text.contains("/projects/shared"))
        assertTrue(text, text.contains("DEBUG"))
    }

    @Test
    fun `warnings are shown, not just counted`() {
        val text = LazarusImportSummary.render(plan(warnings = listOf("Skipped the path 'lib/\$(TargetCPU)'")))
        assertTrue(text, text.contains("TargetCPU"))
    }

    @Test
    fun `sections with nothing in them are left out`() {
        val text = LazarusImportSummary.render(plan(defines = listOf("DEBUG")))
        assertTrue("nothing should be said about paths: $text", !text.contains("path", ignoreCase = true))
    }
}
