package com.activemind.intellij.pascal.directives

/**
 * The conditional symbols Blaise defines by itself for a target (ADR-0004).
 *
 * **Source of truth: the compiler's own driver** (`Blaise.pas`, shipped with it as `rtl-src/Blaise.pas`),
 * which turns the resolved `--target` into defines: `BLAISE` always; `FREEBSD`, `WINDOWS`, `DARWIN`, and
 * `LINUX` for anything else; `UNIX` unless Windows; `CPUARM64` + `CPUAARCH64` for arm64, `CPUX86_64` +
 * `CPUAMD64` for anything else. The two `else` branches are the compiler's and are kept as they are: this
 * table says what Blaise does, not what would be tidy. The host row (linux-x86_64, 0.16.2) is checked
 * against the compiler by the opt-in `BlaiseIntegrationTest`.
 *
 * Nothing of Free Pascal's is defined — not `FPC`, not a `VERx_y`, not a mode symbol, not `CPU64` or
 * `MSWINDOWS` — and that is known, not merely unmentioned: those families go into the *undefined* set, so
 * that `{$IFDEF FPC}` is provably dead even in a library file, where an unmentioned symbol is unknown.
 * There are no numeric macros and no `FPC_HAS_*`.
 */
object BlaisePredefinedSymbols {

    private val OS_FAMILY = setOf("LINUX", "FREEBSD", "WINDOWS", "DARWIN", "UNIX")
    private val CPU_FAMILY = setOf("CPUX86_64", "CPUAMD64", "CPUARM64", "CPUAARCH64")

    /** The symbols explicitly defined for a target. [os] and [cpu] in either compiler's spelling. */
    fun definedSymbolsFor(os: String, cpu: String): Set<String> {
        val osSymbols = when (os.trim().lowercase()) {
            "freebsd" -> setOf("FREEBSD", "UNIX")
            "win64", "win32", "windows" -> setOf("WINDOWS")
            "darwin", "macos" -> setOf("DARWIN", "UNIX")
            else -> setOf("LINUX", "UNIX")
        }
        val cpuSymbols = when (cpu.trim().lowercase()) {
            "aarch64", "arm64" -> setOf("CPUARM64", "CPUAARCH64")
            else -> setOf("CPUX86_64", "CPUAMD64")
        }
        return setOf("BLAISE") + osSymbols + cpuSymbols
    }

    fun forTarget(os: String, cpu: String, strict: Boolean, defines: Collection<String> = emptyList()): PascalConditionalConfiguration {
        val defined = definedSymbolsFor(os, cpu) + defines
        return PascalConditionalConfiguration.of(
            defined = defined,
            undefined = (OS_FAMILY + CPU_FAMILY + PascalPredefinedSymbols.FREE_PASCAL_ONLY) - defined,
            undefinedPatterns = listOf(PascalPredefinedSymbols.VERSION_FAMILY),
            strict = strict,
            symbolConditionalsOnly = true,
        )
    }
}
