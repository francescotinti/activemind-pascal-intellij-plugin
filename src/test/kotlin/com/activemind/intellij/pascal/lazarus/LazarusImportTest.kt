package com.activemind.intellij.pascal.lazarus

import com.activemind.intellij.pascal.toolchain.PascalToolchainState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/**
 * Turning a read Lazarus project into a change to the plugin's own settings (CLAUDE.md §16.5, §16.6).
 *
 * The plan is computed separately from being applied, because the interesting decisions are all in the
 * computation — what is relative to what, what is already configured, what cannot be resolved — and
 * because §16.6 requires the import to be cancellable and never destructive. A plan that is never applied
 * has changed nothing.
 */
class LazarusImportTest {

    private val base = File("/projects/demo")

    private fun project(
        mainUnit: String? = null,
        unitPaths: List<String> = emptyList(),
        includePaths: List<String> = emptyList(),
        customOptions: String? = null,
        unknownMacros: Set<String> = emptySet(),
    ) = LazarusProject(
        title = "demo",
        formatVersion = 12,
        mainUnit = mainUnit?.let { LazarusUnit(it, null, true) },
        units = emptyList(),
        options = LazarusCompilerOptions(
            unitPaths = unitPaths,
            includePaths = includePaths,
            customOptions = customOptions,
        ),
        buildModes = emptyList(),
        requiredPackages = emptyList(),
        unknownMacros = unknownMacros,
    )

    @Test
    fun `the main source is resolved against the directory holding the project file`() {
        val plan = LazarusImport.plan(project(mainUnit = "src/demo.lpr"), base, PascalToolchainState())

        assertEquals(File(base, "src/demo.lpr").path, plan.mainSourcePath)
    }

    @Test
    fun `search paths become absolute`() {
        val plan = LazarusImport.plan(
            project(unitPaths = listOf("src", "../shared"), includePaths = listOf("inc")),
            base,
            PascalToolchainState(),
        )
        assertEquals(
            listOf(File("/projects/demo/src").path, File("/projects/shared").path),
            plan.unitPathsToAdd,
        )
        assertEquals(listOf(File("/projects/demo/inc").path), plan.includePathsToAdd)
    }

    @Test
    fun `paths already configured are not proposed again`() {
        val existing = PascalToolchainState().apply {
            unitPaths = mutableListOf(File("/projects/demo/src").path)
        }
        val plan = LazarusImport.plan(project(unitPaths = listOf("src", "other")), base, existing)

        assertEquals(listOf(File("/projects/demo/other").path), plan.unitPathsToAdd)
    }

    /** §16.6: an import must not quietly discard configuration someone typed in by hand. */
    @Test
    fun `applying a plan keeps manual configuration`() {
        val existing = PascalToolchainState().apply {
            unitPaths = mutableListOf("/hand/typed/path")
            defines = mutableListOf("HANDMADE")
        }
        val plan = LazarusImport.plan(
            project(unitPaths = listOf("src"), customOptions = "-dRELEASE"),
            base,
            existing,
        )
        plan.applyTo(existing)

        assertTrue("the hand-typed path survives", existing.unitPaths.contains("/hand/typed/path"))
        assertTrue("the hand-typed define survives", existing.defines.contains("HANDMADE"))
        assertTrue("and the imported ones are there too", existing.defines.contains("RELEASE"))
        assertEquals(2, existing.unitPaths.size)
    }

    @Test
    fun `an empty plan changes nothing`() {
        val existing = PascalToolchainState().apply {
            unitPaths = mutableListOf("/hand/typed/path")
            mainSourcePath = "/hand/typed/main.lpr"
        }
        val plan = LazarusImport.plan(project(), base, existing)

        assertTrue("nothing to do", plan.isEmpty)
        plan.applyTo(existing)
        assertEquals(listOf("/hand/typed/path"), existing.unitPaths)
        assertEquals("an absent main unit must not clear the configured one", "/hand/typed/main.lpr", existing.mainSourcePath)
    }

    /** §16.4: an unexpanded macro is not a path. Adding it would send fpc somewhere that does not exist. */
    @Test
    fun `a path containing a macro is reported rather than imported`() {
        val plan = LazarusImport.plan(
            project(unitPaths = listOf("src", "lib/\$(TargetCPU)-\$(TargetOS)")),
            base,
            PascalToolchainState(),
        )
        assertEquals(listOf(File("/projects/demo/src").path), plan.unitPathsToAdd)
        assertTrue(
            "the skipped path must be explained: ${plan.warnings}",
            plan.warnings.any { it.contains("TargetCPU") },
        )
    }

    @Test
    fun `macros the inventory does not know are carried into the warnings`() {
        val plan = LazarusImport.plan(
            project(unknownMacros = setOf("SomeoneElsesMacro")),
            base,
            PascalToolchainState(),
        )
        assertTrue(
            "an unknown macro must be surfaced: ${plan.warnings}",
            plan.warnings.any { it.contains("SomeoneElsesMacro") },
        )
    }

    @Test
    fun `defines come from the custom options`() {
        val plan = LazarusImport.plan(
            project(customOptions = "-gt -dDEBUG -dVERBOSE"),
            base,
            PascalToolchainState(),
        )
        assertEquals(listOf("DEBUG", "VERBOSE"), plan.definesToAdd)
    }

    @Test
    fun `a build mode selects the options that are imported`() {
        val release = LazarusBuildMode(
            name = "Release",
            isDefault = false,
            options = LazarusCompilerOptions(unitPaths = listOf("rel"), customOptions = "-dRELEASE"),
        )
        val debug = LazarusBuildMode(
            name = "Debug",
            isDefault = true,
            options = LazarusCompilerOptions(unitPaths = listOf("dbg"), customOptions = "-dDEBUG"),
        )
        val withModes = project(unitPaths = listOf("src")).copy(buildModes = listOf(debug, release))

        val defaulted = LazarusImport.plan(withModes, base, PascalToolchainState())
        assertEquals("with no choice made, the project's default mode is used", listOf("DEBUG"), defaulted.definesToAdd)
        assertEquals(listOf(File("/projects/demo/dbg").path), defaulted.unitPathsToAdd)

        val chosen = LazarusImport.plan(withModes, base, PascalToolchainState(), buildMode = "Release")
        assertEquals(listOf("RELEASE"), chosen.definesToAdd)
        assertEquals(listOf(File("/projects/demo/rel").path), chosen.unitPathsToAdd)
    }

    @Test
    fun `a build mode that does not exist is reported instead of silently ignored`() {
        val withModes = project().copy(
            buildModes = listOf(LazarusBuildMode("Debug", true, LazarusCompilerOptions()))
        )
        val plan = LazarusImport.plan(withModes, base, PascalToolchainState(), buildMode = "Nonexistent")

        assertTrue(
            "choosing a mode that is gone must say so: ${plan.warnings}",
            plan.warnings.any { it.contains("Nonexistent") },
        )
    }

    @Test
    fun `the target os and cpu are proposed only when nothing is configured`() {
        val lazarusProject = project().copy(
            options = LazarusCompilerOptions(targetOs = "win32", targetCpu = "i386")
        )
        val empty = PascalToolchainState()
        LazarusImport.plan(lazarusProject, base, empty).applyTo(empty)
        assertEquals("win32", empty.targetOs)

        val configured = PascalToolchainState().apply { targetOs = "linux"; targetCpu = "x86_64" }
        LazarusImport.plan(lazarusProject, base, configured).applyTo(configured)
        assertEquals("an explicit choice is not overwritten by an import", "linux", configured.targetOs)
        assertFalse(configured.targetCpu == "i386")
    }
}
