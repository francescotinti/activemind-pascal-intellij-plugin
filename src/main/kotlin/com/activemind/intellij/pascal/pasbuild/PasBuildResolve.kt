package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.run.PascalProgramBuild
import com.intellij.openapi.project.Project
import java.nio.file.Path

sealed interface PasBuildResolveOutcome {
    data class Resolved(val resolved: PasBuildResolved) : PasBuildResolveOutcome

    /** The tool ran and did not answer; [reason] is for the user, in the tool's words where it had any. */
    data class Failed(val reason: String) : PasBuildResolveOutcome
}

/**
 * Asks PasBuild what it would build with: `pasbuild resolve` (ADR-0004).
 *
 * A process, so only ever on the user's Import (§27.4), under a cancellable progress, with a list of
 * arguments and bounded output (§27.1). Always `--offline`: without it `resolve` fetches the
 * dependencies it does not find, and an import is not the moment the IDE downloads something — a
 * missing dependency is reported with the tool's own message, which says what to run.
 *
 * [requestFor] and [interpret] are the decisions, tested without a process; [run] only joins them.
 */
object PasBuildResolve {

    const val MAX_REASON_LENGTH = 600

    fun requestFor(pasbuild: Path, projectFile: Path, profiles: List<String>, compiler: String = ""): PasBuildRequest =
        PasBuildRequest(pasbuild, projectFile, goals = listOf("resolve"), profiles = profiles, compiler = compiler, offline = true)

    fun interpret(exitCode: Int, stdout: String, stderr: String): PasBuildResolveOutcome {
        if (exitCode == 0) {
            PasBuildResolveReader.read(stdout)?.let { return PasBuildResolveOutcome.Resolved(it) }
            return PasBuildResolveOutcome.Failed(PascalBundle.message("pasbuild.resolve.error.unreadable"))
        }
        val lines = (stderr.lineSequence() + stdout.lineSequence()).map(String::trim).filter(String::isNotEmpty).toList()
        val said = lines.filter { it.startsWith(ERROR_PREFIX) }.map { it.removePrefix(ERROR_PREFIX).trim() }
            .ifEmpty { lines.takeLast(3) }
            .joinToString(" ")
        val reason = said.ifEmpty { PascalBundle.message("pasbuild.resolve.error.exitCode", exitCode) }
        return PasBuildResolveOutcome.Failed(
            if (reason.length > MAX_REASON_LENGTH) reason.take(MAX_REASON_LENGTH) + "…" else reason,
        )
    }

    /** From the EDT: the wait is inside a modal progress, off it, and Cancel kills the process. */
    fun run(project: Project, pasbuild: Path, projectFile: Path, profiles: List<String>, compiler: String = ""): PasBuildResolveOutcome {
        // PasBuild reads project.xml from disk, and it may be open and edited.
        PascalProgramBuild.saveDocuments()
        val output = PascalProgramBuild.runUnderProgress(
            project,
            PascalBundle.message("pasbuild.resolve.progress"),
            PasBuildCommandLineBuilder.commandLineFor(requestFor(pasbuild, projectFile, profiles, compiler)),
            outputLimit = PasBuildResolveReader.MAX_CHARACTERS,
        )
        return interpret(output.exitCode, output.stdout, output.stderr)
    }

    private const val ERROR_PREFIX = "[ERROR]"
}
