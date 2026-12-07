package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.toolchain.BlaiseCompilerDriver
import com.activemind.intellij.pascal.toolchain.FpcCompilerDriver
import com.activemind.intellij.pascal.toolchain.PascalMode
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The symbols Blaise defines by itself (ADR-0004). The table is the compiler's own — `Blaise.pas`, where
 * the resolved `--target` is turned into defines — and the host row was run: on linux-x86_64, 0.16.2 takes
 * the `BLAISE`, `LINUX`, `UNIX`, `CPUX86_64`, `CPUAMD64` branches and not `FPC`, `WINDOWS`, `CPU64`, `POSIX`.
 */
class BlaisePredefinedSymbolsTest {

    private fun strict(os: String, cpu: String, defines: List<String> = emptyList()) =
        BlaisePredefinedSymbols.forTarget(os, cpu, strict = true, defines)

    private fun lenient(os: String, cpu: String) = BlaisePredefinedSymbols.forTarget(os, cpu, strict = false)

    private fun PascalConditionalConfiguration.defined(vararg symbols: String) =
        symbols.forEach { assertEquals(it, PascalDefineState.DEFINED, stateOf(it)) }

    private fun PascalConditionalConfiguration.undefined(vararg symbols: String) =
        symbols.forEach { assertEquals(it, PascalDefineState.UNDEFINED, stateOf(it)) }

    @Test
    fun `the host row, as measured`() {
        with(strict("linux", "x86_64")) {
            defined("BLAISE", "blaise", "LINUX", "UNIX", "CPUX86_64", "CPUAMD64")
            undefined("FPC", "WINDOWS", "DARWIN", "FREEBSD", "CPUARM64", "CPUAARCH64", "CPU64", "POSIX")
        }
    }

    @Test
    fun `Windows is not Unix`() {
        for (os in listOf("win64", "win32", "windows")) {
            with(strict(os, "x86_64")) {
                defined("WINDOWS", "CPUX86_64")
                undefined("UNIX", "LINUX", "MSWINDOWS", "WIN64")
            }
        }
    }

    @Test
    fun `macOS and FreeBSD are Unix, and arm64 has its two names`() {
        with(strict("darwin", "aarch64")) {
            defined("DARWIN", "UNIX", "CPUARM64", "CPUAARCH64")
            undefined("LINUX", "CPUX86_64", "CPUAMD64", "BSD")
        }
        strict("freebsd", "x86_64").defined("FREEBSD", "UNIX")
    }

    /** The compiler's `else` branches: an OS it does not name is Linux, a CPU that is not arm64 is x86-64. */
    @Test
    fun `what the compiler does not distinguish, the table does not either`() {
        strict("linux", "i386").defined("CPUX86_64", "CPUAMD64")
        strict("haiku", "x86_64").defined("LINUX", "UNIX")
    }

    @Test
    fun `the user's defines are defined`() {
        strict("linux", "x86_64", listOf("MINE")).defined("MINE", "BLAISE")
    }

    /**
     * In Blaise's own sources, read leniently, a symbol nobody mentions is unknown and both branches are
     * kept — but Free Pascal's are *known* to be undefined, so `{$IFDEF FPC}` there is dead, as it is.
     */
    @Test
    fun `in a library file Free Pascal's symbols are provably off and a stranger is unknown`() {
        with(lenient("linux", "x86_64")) {
            undefined("FPC", "FPC_OBJFPC", "VER3_2", "WINDOWS", "CPU64", "MSWINDOWS")
            assertEquals(PascalDefineState.UNKNOWN, stateOf("MYSTERY"))
            assertEquals(PascalDefineState.UNKNOWN, stateOf("FPC_HAS_FEATURE_X"))
            assertEquals(null, numericValueOf("FPC_FULLVERSION"))
        }
    }

    @Test
    fun `the drivers answer differently for the same target`() {
        val blaise = BlaiseCompilerDriver.conditionalConfiguration("linux", "x86_64", PascalMode.OBJFPC, strict = true)
        val fpc = FpcCompilerDriver.conditionalConfiguration("linux", "x86_64", PascalMode.OBJFPC, strict = true)

        assertEquals(PascalDefineState.DEFINED, blaise.stateOf("BLAISE"))
        assertEquals(PascalDefineState.UNDEFINED, blaise.stateOf("FPC"))
        assertEquals(PascalDefineState.UNDEFINED, fpc.stateOf("BLAISE"))
        assertEquals(PascalDefineState.DEFINED, fpc.stateOf("FPC"))
    }

    @Test
    fun `Blaise imports no unit by itself, and its defines are read from its own spellings`() {
        assertEquals(emptyList<String>(), BlaiseCompilerDriver.implicitUnitNames(PascalMode.OBJFPC))
        assertEquals(listOf("System", "ObjPas"), FpcCompilerDriver.implicitUnitNames(PascalMode.OBJFPC))

        assertEquals(
            setOf("A", "B", "C"),
            BlaiseCompilerDriver.definesIn("--static --define A -d B -dC -dVALUE:=1 --define --target x -d"),
        )
        assertEquals(setOf("FROM_FLAG", "WITH_VALUE"), FpcCompilerDriver.definesIn("-O2 -dFROM_FLAG -dWITH_VALUE:=1 -d --define X"))
    }
}
