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
        section("pasbuild.import.summary.compiler", listOfNotNull(plan.compiler?.displayName))
        section("pasbuild.import.summary.defines", plan.defines)
        section("pasbuild.import.summary.mainSource", listOfNotNull(plan.mainSource?.toString()))
        section("pasbuild.import.summary.executable", listOfNotNull(plan.executable?.toString()))
        section("pasbuild.import.summary.warnings", plan.warnings)
    }

    /**
     * What to say once the import is applied. When PasBuild was asked, the plan applied is not the one
     * the dialog showed: whatever the answer added — libraries, things noticed — is said here, and so is
     * a failure to get an answer.
     */
    fun outcome(shown: PasBuildImportPlan, applied: PasBuildImportPlan, resolveFailure: String?): String = buildString {
        append(PascalBundle.message("pasbuild.import.done", applied.sourceRoots.size))
        if (applied.libraryRoots.isNotEmpty()) {
            append(PascalBundle.message("pasbuild.import.done.libraries", applied.libraryRoots.size))
        }
        resolveFailure?.let {
            append("\n")
            append(PascalBundle.message("pasbuild.import.done.resolveFailed", it))
        }
        val noticed = applied.warnings - shown.warnings.toSet()
        if (noticed.isNotEmpty()) {
            append("\n")
            append(PascalBundle.message("pasbuild.import.done.noticed"))
            noticed.forEach { append("\n").append(it) }
        }
    }

    private fun StringBuilder.section(titleKey: String, entries: List<String>) {
        if (entries.isEmpty()) return
        appendLine()
        appendLine(PascalBundle.message(titleKey))
        entries.forEach { appendLine("  $it") }
    }
}
