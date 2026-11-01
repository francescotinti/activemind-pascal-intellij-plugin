package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.directives.PascalDefineState.DEFINED
import com.activemind.intellij.pascal.directives.PascalDefineState.UNDEFINED
import com.activemind.intellij.pascal.directives.PascalDefineState.UNKNOWN
import com.activemind.intellij.pascal.toolchain.PascalMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The compiler's predefined symbols, per target (CLAUDE.md §20.4 phase 3). Pure.
 *
 * The host row is checked against `fpc -va` by `PascalFpcIntegrationTest`; these tests pin the *shape*:
 * closed families whose other members are provably undefined, the `FPC_HAS_` prefix, the version baseline.
 */
class PascalPredefinedSymbolsTest {

    private fun linux(strict: Boolean) = PascalPredefinedSymbols.forTarget("linux", "x86_64", PascalMode.OBJFPC, strict)

    @Test
    fun theHostTargetDefinesItsOsCpuModeAndVersion() {
        val configuration = linux(strict = true)
        listOf("LINUX", "UNIX", "HASUNIX", "CPUX86_64", "CPUAMD64", "CPU64", "ENDIAN_LITTLE", "FPC", "VER3", "VER3_2", "VER3_2_2", "FPC_OBJFPC")
            .forEach { assertEquals(it, DEFINED, configuration.stateOf(it)) }
        assertEquals(30202L, configuration.numericValueOf("FPC_FULLVERSION"))
        assertEquals(3L, configuration.numericValueOf("fpc_version"))
    }

    @Test
    fun theOtherMembersOfEachFamilyAreUndefinedEvenWhenLenient() {
        val configuration = linux(strict = false)
        listOf("WINDOWS", "MSWINDOWS", "WIN64", "DARWIN", "BSD", "CPUI386", "CPU32", "ENDIAN_BIG", "FPC_DELPHI", "VER3_0", "VER2_6_4", "VER3_2_4")
            .forEach { assertEquals(it, UNDEFINED, configuration.stateOf(it)) }
    }

    @Test
    fun featureFlagsAreDefinedByPrefix() {
        assertEquals(DEFINED, linux(strict = false).stateOf("FPC_HAS_FEATURE_ANSISTRINGS"))
        assertEquals(DEFINED, linux(strict = false).stateOf("fpc_has_cpstring"))
        assertEquals(DEFINED, linux(strict = true).stateOf("FPC_HAS_SOMETHING_NEW"))
    }

    @Test
    fun whatNoFamilyCoversDependsOnStrictness() {
        assertEquals(UNKNOWN, linux(strict = false).stateOf("SYSTEMINLINE"))
        assertEquals(UNDEFINED, linux(strict = true).stateOf("SYSTEMINLINE"))
    }

    @Test
    fun anotherTargetSwapsTheFamilies() {
        val configuration = PascalPredefinedSymbols.forTarget("win64", "i386", PascalMode.DELPHI, strict = false)
        listOf("WIN64", "WINDOWS", "MSWINDOWS", "CPUI386", "CPU386", "CPU32", "FPC_DELPHI").forEach { assertEquals(it, DEFINED, configuration.stateOf(it)) }
        listOf("LINUX", "UNIX", "CPUX86_64", "CPU64", "FPC_OBJFPC", "WIN32").forEach { assertEquals(it, UNDEFINED, configuration.stateOf(it)) }
    }

    @Test
    fun bigEndianCpusSaySo() {
        val configuration = PascalPredefinedSymbols.forTarget("linux", "powerpc", PascalMode.OBJFPC, strict = false)
        assertEquals(DEFINED, configuration.stateOf("ENDIAN_BIG"))
        assertEquals(UNDEFINED, configuration.stateOf("ENDIAN_LITTLE"))
    }

    @Test
    fun theUsersDefinesAreAddedOnTop() {
        val configuration = PascalPredefinedSymbols.forTarget("linux", "x86_64", PascalMode.OBJFPC, strict = true, listOf("DEBUG", "use_x"))
        assertEquals(DEFINED, configuration.stateOf("debug"))
        assertEquals(DEFINED, configuration.stateOf("USE_X"))
    }

    @Test
    fun anUnlistedTargetStillDefinesItsOwnName() {
        val configuration = PascalPredefinedSymbols.forTarget("plan9", "vax", PascalMode.OBJFPC, strict = false)
        assertEquals(DEFINED, configuration.stateOf("PLAN9"))
        assertEquals(DEFINED, configuration.stateOf("CPUVAX"))
        assertEquals(UNDEFINED, configuration.stateOf("LINUX"))
    }

    @Test
    fun theTablesSpellTargetsAsFpcDoes() {
        assertTrue("linux" in PascalPredefinedSymbols.OPERATING_SYSTEMS)
        assertTrue("x86_64" in PascalPredefinedSymbols.CPUS)
        assertEquals(PascalPredefinedSymbols.OPERATING_SYSTEMS, PascalPredefinedSymbols.OPERATING_SYSTEMS.map { it.lowercase() })
        assertEquals("3.2.2", PascalPredefinedSymbols.BASELINE_VERSION)
    }
}
