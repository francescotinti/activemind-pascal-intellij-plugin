package com.activemind.intellij.pascal.directives

import com.activemind.intellij.pascal.toolchain.PascalMode

/**
 * The conditional symbols Free Pascal defines by itself for a target, a CPU and a mode (CLAUDE.md §20.4
 * phase 3, "mode/target-dependent defines").
 *
 * **Source of truth: `fpc -va`**, which prints `Macro defined: X` for every predefined symbol. The host
 * table (linux / x86_64 / objfpc, fpc 3.2.3, 2026-11-01) was read from that output and is checked against
 * the installed compiler by the opt-in differential test in `PascalFpcIntegrationTest`. The other targets
 * are not installed here: their rows follow the FPC Programmer's Guide (appendix on predefined symbols) and
 * the shape of the host list, and claim no more than the OS name, the CPU name, the word size and the
 * endianness — the symbols the RTL actually branches on.
 *
 * Symbols come in **closed families**, and that is what makes `{$IFDEF WINDOWS}` provably false on Linux
 * even in a library file where unmentioned symbols are unknown: every OS symbol the chosen target does
 * not define, every CPU symbol the chosen CPU does not define, every `VERx_y` other than the baseline's and
 * every mode symbol other than the chosen one goes into the configuration's *undefined* set. `FPC_HAS_*`
 * is defined by prefix: 48 such symbols on the host, all of them on for every desktop target, and the RTL
 * guards half of `System` with them.
 *
 * The version is the **baseline** 3.2.2 (CLAUDE.md 0-bis 7), not the probed one: the probe is never
 * persisted, and an index must be a deterministic function of the stored configuration.
 */
object PascalPredefinedSymbols {

    const val BASELINE_VERSION: String = "3.2.2"

    /** `fpc -iTO` spellings, lower case. The first is the plugin's host fallback on Linux. */
    val OPERATING_SYSTEMS: List<String> = listOf(
        "linux", "win64", "win32", "darwin", "freebsd", "netbsd", "openbsd", "dragonfly", "solaris", "haiku",
        "aix", "android", "ios", "wince", "go32v2", "os2", "beos", "morphos", "amiga", "aros", "msdos", "win16",
        "embedded", "nativent", "wasi",
    )

    /** `fpc -iTP` spellings, lower case. */
    val CPUS: List<String> = listOf(
        "x86_64", "i386", "aarch64", "arm", "powerpc", "powerpc64", "sparc", "sparc64", "mips", "mipsel",
        "m68k", "avr", "i8086", "riscv32", "riscv64", "xtensa", "jvm", "wasm32", "z80", "loongarch64",
    )

    /** One of these is defined by the mode; `{$MODE X}` in a file switches to another. */
    val MODE_SYMBOLS: List<String> = listOf(
        "FPC_FPC", "FPC_OBJFPC", "FPC_DELPHI", "FPC_DELPHIUNICODE", "FPC_TP", "FPC_MACPAS", "FPC_ISO",
        "FPC_EXTENDEDPASCAL",
    )

    /** Defined for every target by this compiler generation (from `fpc -va`, minus the OS/CPU-specific ones). */
    private val GENERIC: Set<String> = setOf(
        "FPC", "REGCALL", "CONSOLE", "STR_CONCAT_PROCS", "INTERNAL_BACKTRACE", "FPC_LINK_STATIC",
        "FPC_ABI_DEFAULT", "FPC_SETBASE_USED", "FPC_RTTI_PACKSET1", "FPC_DYNARRAYCOPY_FIXED",
        "FPC_VARIANTCOPY_FIXED", "FPC_WIDESTRING_EQUAL_UNICODESTRING",
    )

    private val VERSION_SYMBOLS: Set<String> = setOf("VER3", "VER3_2", "VER3_2_2")

    private val VERSION_MACROS: Map<String, Long> = mapOf(
        "FPC_FULLVERSION" to 30202L,
        "FPC_VERSION" to 3L,
        "FPC_RELEASE" to 2L,
        "FPC_PATCH" to 2L,
    )

    /** Any `VERn`, `VERn_m`, `VERn_m_p` that is not the baseline's is provably not this compiler. */
    val VERSION_FAMILY = Regex("ver\\d+(_\\d+){0,2}")

    private val LITTLE_ENDIAN = setOf("ENDIAN_LITTLE", "FPC_LITTLE_ENDIAN")
    private val BIG_ENDIAN = setOf("ENDIAN_BIG", "FPC_BIG_ENDIAN")

    private val UNIX = setOf("UNIX", "HASUNIX")
    private val WINDOWS = setOf("WINDOWS", "MSWINDOWS")

    private val OS_SYMBOLS: Map<String, Set<String>> = mapOf(
        "linux" to setOf("LINUX") + UNIX,
        "win64" to setOf("WIN64") + WINDOWS,
        "win32" to setOf("WIN32") + WINDOWS,
        "wince" to setOf("WINCE", "WINDOWS"),
        "darwin" to setOf("DARWIN", "BSD") + UNIX,
        "ios" to setOf("IOS", "DARWIN", "BSD") + UNIX,
        "freebsd" to setOf("FREEBSD", "BSD") + UNIX,
        "netbsd" to setOf("NETBSD", "BSD") + UNIX,
        "openbsd" to setOf("OPENBSD", "BSD") + UNIX,
        "dragonfly" to setOf("DRAGONFLY", "BSD") + UNIX,
        "solaris" to setOf("SOLARIS") + UNIX,
        "haiku" to setOf("HAIKU", "BEOS") + UNIX,
        "beos" to setOf("BEOS") + UNIX,
        "aix" to setOf("AIX") + UNIX,
        "android" to setOf("ANDROID", "LINUX") + UNIX,
        "go32v2" to setOf("GO32V2"),
        "os2" to setOf("OS2"),
        "morphos" to setOf("MORPHOS", "HASAMIGA"),
        "amiga" to setOf("AMIGA", "HASAMIGA"),
        "aros" to setOf("AROS", "HASAMIGA"),
        "msdos" to setOf("MSDOS"),
        "win16" to setOf("WIN16"),
        "embedded" to setOf("EMBEDDED"),
        "nativent" to setOf("NATIVENT"),
        "wasi" to setOf("WASI"),
    )

    private val CPU_SYMBOLS: Map<String, Set<String>> = mapOf(
        "x86_64" to setOf(
            "CPUX86_64", "CPUAMD64", "CPUATHLON64", "CPUX64", "CPU64", "CPUINT64", "CPUX86_HAS_CMOV",
            "CPUX86_HAS_SSE2", "CPUX86_HAS_SSEUNIT", "FPUSSE64", "FPC_STATICRIPFIXED",
        ) + LITTLE_ENDIAN,
        "i386" to setOf("CPUI386", "CPU386", "CPU86", "CPU32", "CPUINT32") + LITTLE_ENDIAN,
        "aarch64" to setOf("CPUAARCH64", "CPU64", "CPUINT64") + LITTLE_ENDIAN,
        "arm" to setOf("CPUARM", "CPU32", "CPUINT32") + LITTLE_ENDIAN,
        "powerpc" to setOf("CPUPOWERPC", "CPUPOWERPC32", "CPU32", "CPUINT32") + BIG_ENDIAN,
        "powerpc64" to setOf("CPUPOWERPC", "CPUPOWERPC64", "CPU64", "CPUINT64") + BIG_ENDIAN,
        "sparc" to setOf("CPUSPARC", "CPUSPARCGEN", "CPU32") + BIG_ENDIAN,
        "sparc64" to setOf("CPUSPARC64", "CPUSPARCGEN", "CPU64") + BIG_ENDIAN,
        "mips" to setOf("CPUMIPS", "CPUMIPS32", "CPU32") + BIG_ENDIAN,
        "mipsel" to setOf("CPUMIPSEL", "CPUMIPS32", "CPU32") + LITTLE_ENDIAN,
        "m68k" to setOf("CPUM68K", "CPU32") + BIG_ENDIAN,
        "avr" to setOf("CPUAVR", "CPU8") + LITTLE_ENDIAN,
        "i8086" to setOf("CPUI8086", "CPU86", "CPU16", "CPUINT16") + LITTLE_ENDIAN,
        "riscv32" to setOf("CPURISCV32", "CPURISCV", "CPU32") + LITTLE_ENDIAN,
        "riscv64" to setOf("CPURISCV64", "CPURISCV", "CPU64") + LITTLE_ENDIAN,
        "xtensa" to setOf("CPUXTENSA", "CPU32") + LITTLE_ENDIAN,
        "jvm" to setOf("CPUJVM") + BIG_ENDIAN,
        "wasm32" to setOf("CPUWASM32", "CPUWASM", "CPU32") + LITTLE_ENDIAN,
        "z80" to setOf("CPUZ80", "CPU8") + LITTLE_ENDIAN,
        "loongarch64" to setOf("CPULOONGARCH64", "CPU64", "CPUINT64") + LITTLE_ENDIAN,
    )

    private val OS_FAMILY: Set<String> = OS_SYMBOLS.values.flatten().toSet()
    private val CPU_FAMILY: Set<String> = CPU_SYMBOLS.values.flatten().toSet()

    /**
     * Every symbol that only Free Pascal defines, on any target: what another compiler (ADR-0004) knows
     * to be undefined rather than merely unmentioned.
     */
    val FREE_PASCAL_ONLY: Set<String> = GENERIC + OS_FAMILY + CPU_FAMILY + MODE_SYMBOLS + VERSION_MACROS.keys

    /** The symbols explicitly defined for a target — what the differential test compares with `fpc -va`. */
    fun definedSymbolsFor(os: String, cpu: String, mode: PascalMode): Set<String> =
        GENERIC + VERSION_SYMBOLS + osSymbolsOf(os) + cpuSymbolsOf(cpu) + modeSymbolOf(mode)

    /**
     * The configuration for a target: predefined symbols, the family members the target does *not* define,
     * the version macros, plus the user's own [defines]. [strict] is the two-semantics switch of
     * [PascalConditionalConfiguration].
     */
    fun forTarget(os: String, cpu: String, mode: PascalMode, strict: Boolean, defines: Collection<String> = emptyList()): PascalConditionalConfiguration {
        val defined = definedSymbolsFor(os, cpu, mode) + defines
        val undefined = (OS_FAMILY + CPU_FAMILY + MODE_SYMBOLS) - defined
        return PascalConditionalConfiguration.of(
            defined = defined,
            undefined = undefined,
            numeric = VERSION_MACROS,
            definedPrefixes = setOf("FPC_HAS_"),
            undefinedPatterns = listOf(VERSION_FAMILY),
            strict = strict,
        )
    }

    fun osSymbolsOf(os: String): Set<String> = OS_SYMBOLS[os.trim().lowercase()] ?: setOf(os.trim().uppercase()).filter { it.isNotEmpty() }.toSet()

    fun cpuSymbolsOf(cpu: String): Set<String> = CPU_SYMBOLS[cpu.trim().lowercase()] ?: setOf("CPU" + cpu.trim().uppercase()).filter { it != "CPU" }.toSet()

    fun modeSymbolOf(mode: PascalMode): Set<String> = setOf("FPC_" + mode.name.uppercase())
}
