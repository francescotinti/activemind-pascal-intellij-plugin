package com.activemind.intellij.pascal.debugger.gdb

import java.nio.file.Files
import java.nio.file.Path

/**
 * Step into only the user's code (1.37.0; owner's decision of 2026-11-02).
 *
 * A step from a line such as `WriteLn(Dog.Describe)` lands first in the RTL — `fpc_pushexceptaddr`,
 * `fpc_dynarray_high`, the string helpers — whose DWARF names a source file that is not on this machine
 * (`/builddir/...` on a Fedora build) or that is not the user's. GDB's `skip` catches most of those by
 * name; this is the rule for the rest: a stop after a step whose frame is not a project file on disk is
 * answered with `-exec-finish`, until the frame is in the project or the budget runs out.
 *
 * The budget exists so a stepping session can never spin: eight finishes bring any RTL call back to the
 * user's frame, and a frame that still is not the user's after that is shown as it is.
 */
class PascalStepPolicy(private val projectRoots: List<Path>, private val maxFinishOut: Int = 8) {

    private val normalisedRoots = projectRoots.map { it.toAbsolutePath().normalize() }

    /** True when the stop is outside the user's code: no file, file absent on disk, or not under any root. */
    fun shouldFinishOut(frame: GdbFrame?): Boolean {
        val fullName = frame?.fullName ?: return true
        val path = runCatching { Path.of(fullName) }.getOrNull() ?: return true
        return !isProjectFile(path)
    }

    fun isProjectFile(path: Path): Boolean {
        if (!Files.isRegularFile(path)) return false
        val normalised = path.toAbsolutePath().normalize()
        return normalisedRoots.any { normalised.startsWith(it) }
    }

    fun newBudget(): Int = maxFinishOut
}
