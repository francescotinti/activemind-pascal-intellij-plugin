package com.activemind.intellij.pascal.toolchain

import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.util.ExecUtil
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.diagnostic.logger
import java.nio.file.Files
import java.nio.file.Path

/** What probing a candidate compiler produced (CLAUDE.md §15.3). */
sealed interface PascalToolchainProbe {

    data class Valid(val executable: Path, val version: String, val cpu: String, val os: String) :
        PascalToolchainProbe {
        /** The minimum supported release is 3.2.2 (CLAUDE.md §2.1, §0-bis point 8). */
        val isSupported: Boolean get() = compareVersions(version, MINIMUM_VERSION) >= 0
    }

    data class Invalid(val reason: String) : PascalToolchainProbe

    companion object {
        const val MINIMUM_VERSION: String = "3.2.2"

        /**
         * Numeric comparison, component by component.
         *
         * Never a string comparison and never an equality check against one release: §0-bis point 8 is
         * explicit that detection must accept a RANGE, because the development baseline (3.2.3) and the
         * minimum supported release (3.2.2) differ, and "3.2.10" must not sort below "3.2.9".
         */
        fun compareVersions(left: String, right: String): Int {
            val a = left.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            val b = right.split('.').map { it.takeWhile(Char::isDigit).toIntOrNull() ?: 0 }
            for (index in 0 until maxOf(a.size, b.size)) {
                val diff = (a.getOrNull(index) ?: 0) - (b.getOrNull(index) ?: 0)
                if (diff != 0) return diff
            }
            return 0
        }
    }
}

/**
 * Finds and interrogates a Free Pascal compiler (CLAUDE.md §15.3).
 *
 * Probing runs three short commands — `fpc -iV`, `-iTP`, `-iTO`, all verified against 3.2.3 — each with
 * a timeout. It must never run on the EDT: since the 2026.1 cycle, waiting on a process handler from the
 * EDT or under a read lock logs an error (§0-bis point 3), and the whole operation is I/O anyway.
 */
object PascalToolchainDetector {

    private val LOG = logger<PascalToolchainDetector>()

    /** Short, because a hung probe must not be indistinguishable from a slow one. */
    private const val PROBE_TIMEOUT_MILLIS = 5_000

    fun probe(executable: Path): PascalToolchainProbe {
        // Null when there is no platform, i.e. in a plain JVM test — where there is no EDT to be on.
        val application = ApplicationManager.getApplication()
        check(application == null || !application.isDispatchThread) {
            "the toolchain probe runs external processes and must not be called on the EDT"
        }

        if (!Files.isRegularFile(executable)) {
            return PascalToolchainProbe.Invalid("not a file: $executable")
        }
        if (!Files.isExecutable(executable)) {
            return PascalToolchainProbe.Invalid("not executable: $executable")
        }

        val version = query(executable, "-iV")
            ?: return PascalToolchainProbe.Invalid("could not read the version (fpc -iV)")
        if (!version.first().isDigit()) {
            return PascalToolchainProbe.Invalid("unexpected version output: '$version'")
        }
        val cpu = query(executable, "-iTP").orEmpty()
        val os = query(executable, "-iTO").orEmpty()

        return PascalToolchainProbe.Valid(executable, version, cpu, os)
    }

    /**
     * Runs one probe and returns its single line of output.
     *
     * Uses the platform's process execution with an explicit timeout rather than
     * `OSProcessHandler.waitFor()`, which logs an error when called from the EDT or under a read lock.
     */
    private fun query(executable: Path, flag: String): String? {
        val commandLine = GeneralCommandLine(executable.toString(), flag)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)
        return try {
            val output = ExecUtil.execAndGetOutput(commandLine, PROBE_TIMEOUT_MILLIS)
            if (output.isTimeout || output.exitCode != 0) {
                LOG.debug("probe $flag failed: timeout=${output.isTimeout} exit=${output.exitCode}")
                null
            } else {
                output.stdout.trim().lineSequence().firstOrNull()?.trim()?.takeIf { it.isNotEmpty() }
            }
        } catch (e: com.intellij.execution.ExecutionException) {
            LOG.debug("probe $flag could not start", e)
            null
        }
    }

    /**
     * Candidate compilers, in decreasing order of trust.
     *
     * `PATH` first, then the conventional install locations. Nothing recursive: §15.3 forbids invasive
     * scans, and a deep search of a home directory is exactly the kind of thing that makes an IDE feel
     * like it has locked up.
     */
    fun candidates(): List<Path> {
        val fromPath = System.getenv("PATH").orEmpty()
            .split(java.io.File.pathSeparatorChar)
            .filter { it.isNotBlank() }
            .map { Path.of(it, executableName) }

        return (fromPath + CONVENTIONAL_LOCATIONS.map(Path::of))
            .filter { Files.isRegularFile(it) && Files.isExecutable(it) }
            .distinct()
    }

    private val executableName: String
        get() = if (System.getProperty("os.name").orEmpty().startsWith("Windows", true)) {
            "fpc.exe"
        } else {
            "fpc"
        }

    private val CONVENTIONAL_LOCATIONS = listOf(
        "/usr/bin/fpc",
        "/usr/local/bin/fpc",
        "/opt/homebrew/bin/fpc",
        "/opt/local/bin/fpc",
        "C:\\FPC\\bin\\i386-win32\\fpc.exe",
        "C:\\lazarus\\fpc\\bin\\x86_64-win64\\fpc.exe",
    )
}
