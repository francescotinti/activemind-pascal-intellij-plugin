package com.activemind.intellij.pascal.lazarus

import com.activemind.intellij.pascal.PascalBundle

/**
 * The text shown before an import is applied (CLAUDE.md §16.6).
 *
 * Plain text rather than a table, because it goes into a confirmation dialog and because everything it
 * says has to be readable at a glance: what changes, and what the import refused to do.
 */
object LazarusImportSummary {

    fun render(plan: LazarusImportPlan): String = buildString {
        appendLine(PascalBundle.message("lazarus.import.summary.header"))

        plan.mainSourcePath?.let { section(PascalBundle.message("lazarus.import.summary.mainSource"), listOf(it)) }
        section(PascalBundle.message("lazarus.import.summary.unitPaths"), plan.unitPathsToAdd)
        section(PascalBundle.message("lazarus.import.summary.includePaths"), plan.includePathsToAdd)
        section(PascalBundle.message("lazarus.import.summary.libraryPaths"), plan.libraryPathsToAdd)
        section(PascalBundle.message("lazarus.import.summary.defines"), plan.definesToAdd)
        plan.outputUnitDirectory?.let {
            section(PascalBundle.message("lazarus.import.summary.outputDirectory"), listOf(it))
        }
        listOfNotNull(plan.targetOs, plan.targetCpu).takeIf { it.isNotEmpty() }?.let {
            section(PascalBundle.message("lazarus.import.summary.target"), it)
        }

        if (plan.warnings.isNotEmpty()) {
            appendLine()
            appendLine(PascalBundle.message("lazarus.import.summary.warnings"))
            plan.warnings.forEach { appendLine("  $it") }
        }
    }

    private fun StringBuilder.section(title: String, entries: List<String>) {
        if (entries.isEmpty()) return
        appendLine()
        appendLine(title)
        entries.forEach { appendLine("  $it") }
    }
}
