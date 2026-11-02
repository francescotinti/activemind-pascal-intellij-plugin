package com.activemind.intellij.pascal.debugger.gdb

import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.nio.file.Files
import java.nio.file.Path

/** Step into stays in the project (1.37.0): a frame is the user's only when its file is on disk under a root. */
class PascalStepPolicyTest {

    private lateinit var root: Path
    private lateinit var elsewhere: Path

    @Before
    fun createDirectories() {
        root = Files.createTempDirectory("step-policy-project")
        elsewhere = Files.createTempDirectory("step-policy-elsewhere")
    }

    @After
    fun deleteDirectories() {
        root.toFile().deleteRecursively()
        elsewhere.toFile().deleteRecursively()
    }

    private fun frame(fullName: String?) = GdbFrame(0, "0x1", "f", fullName?.substringAfterLast('/'), fullName, 3)

    @Test
    fun aFrameWithoutAFileIsLeft() {
        assertTrue(PascalStepPolicy(listOf(root)).shouldFinishOut(null))
        assertTrue(PascalStepPolicy(listOf(root)).shouldFinishOut(frame(null)))
    }

    /** The RTL's DWARF names the build machine's path, which does not exist here. */
    @Test
    fun aFileAbsentFromDiskIsLeft() {
        val rtl = "/builddir/build/BUILD/fpc-3.2.4_rc1-build/fpcbuild-3.2.4-rc1/fpcsrc/rtl/linux//../inc/except.inc"
        assertTrue(PascalStepPolicy(listOf(root)).shouldFinishOut(frame(rtl)))
    }

    @Test
    fun aFileOutsideEveryRootIsLeft() {
        val unit = elsewhere.resolve("sysutils.pp")
        Files.writeString(unit, "unit sysutils;")
        assertTrue(PascalStepPolicy(listOf(root)).shouldFinishOut(frame(unit.toString())))
    }

    @Test
    fun aProjectFileIsStayedIn() {
        val sub = Files.createDirectories(root.resolve("src/units"))
        val unit = sub.resolve("animals.pas")
        Files.writeString(unit, "unit animals;")
        val policy = PascalStepPolicy(listOf(root))
        assertFalse(policy.shouldFinishOut(frame(unit.toString())))
        assertTrue(policy.isProjectFile(unit))
        // A path with `..` in it, as GDB prints some, still resolves under the root.
        assertFalse(policy.shouldFinishOut(frame(sub.resolve("../units/animals.pas").toString())))
    }

    @Test
    fun theBudgetIsTheMaximumNumberOfFinishes() {
        assertEquals(8, PascalStepPolicy(listOf(root)).newBudget())
        assertEquals(2, PascalStepPolicy(listOf(root), maxFinishOut = 2).newBudget())
    }
}
