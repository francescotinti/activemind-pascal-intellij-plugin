package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import java.nio.file.Path

/** The text shown before a PasBuild import is applied: what changes, and what the import only noticed. */
object PasBuildImportSummary {

    fun render(plan: PasBuildImportPlan): String = buildString {
        appendLine(PascalBundle.message("pasbuild.import.summary.header"))

        section("pasbuild.import.summary.sourceRoots", plan.sourceRoots.map(Path::toString))
        section("pasbuild.import.summary.testRoots", plan.testRoots.map(Path::toString))
        section("pasbuild.import.summary.excludedRoots", plan.excludedRoots.map(Path::toString))
        section("pasbuild.import.summary.libraryRoots", plan.libraryRoots.map(Path::toString))
        section("pasbuild.import.summary.profiles", plan.activeProfiles)
        section("pasbuild.import.summary.defines", plan.defines)
        section("pasbuild.import.summary.mainSource", listOfNotNull(plan.mainSource?.toString()))
        section("pasbuild.import.summary.executable", listOfNotNull(plan.executable?.toString()))
        section("pasbuild.import.summary.warnings", plan.warnings)
    }

    private fun StringBuilder.section(titleKey: String, entries: List<String>) {
        if (entries.isEmpty()) return
        appendLine()
        appendLine(PascalBundle.message(titleKey))
        entries.forEach { appendLine("  $it") }
    }
}
