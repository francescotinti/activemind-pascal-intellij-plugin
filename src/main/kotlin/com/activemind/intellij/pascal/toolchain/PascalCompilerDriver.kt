package com.activemind.intellij.pascal.toolchain

import com.activemind.intellij.pascal.directives.PascalConditionalConfiguration
import com.activemind.intellij.pascal.directives.PascalPredefinedSymbols
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.openapi.project.Project
import java.nio.file.Path

/** Which compiler the project builds with (ADR-0004). Persisted by name; an unknown name is Free Pascal. */
enum class PascalCompilerKind(val displayName: String) {
    FPC("Free Pascal"),
    BLAISE("Blaise"),
    ;

    override fun toString(): String = displayName

    companion object {
        fun byName(name: String?): PascalCompilerKind =
            entries.firstOrNull { it.name.equals(name?.trim(), ignoreCase = true) } ?: FPC
    }
}

/**
 * Everything that differs between two compilers, in one place (ADR-0004).
 *
 * The plugin grew up knowing one compiler, and that knowledge was spread over objects with no common
 * shape: how it is invoked, where it puts the executable, what a line of its output means, which
 * conditional symbols it defines by itself, which units it imports without being asked, whether GDB can
 * read what it produces. A second compiler answers every one of those differently, so the answers are
 * asked of a driver and the callers stop naming fpc.
 *
 * Platform-free except for [forProject]: each driver is tested on a stock JVM.
 */
interface PascalCompilerDriver {

    val kind: PascalCompilerKind

    /** The configured executable of this compiler; empty when none is. */
    fun executableOf(state: PascalToolchainState): String

    fun commandLineFor(request: PascalBuildRequest): GeneralCommandLine

    /** Where the build of [request] leaves the program, so that Run and Debug can find it. */
    fun expectedExecutable(request: PascalBuildRequest): Path

    /** One line of the compiler's output as a diagnostic, or null when it is not one. */
    fun parseDiagnostic(line: String): PascalCompilerMessage?

    /**
     * The line that reports [message] to the user, in the one shape the console filter reads:
     * `file(line,col) Severity: text`. Free Pascal already writes that; a compiler that blames a unit
     * by name asks [fileOfUnit] where the unit is — the only question here that needs a project.
     */
    fun describe(message: PascalCompilerMessage, fileOfUnit: (String) -> Path?): String = message.rawLine

    /** The conditional symbols this compiler defines by itself for a target, plus the user's [defines]. */
    fun conditionalConfiguration(
        os: String,
        cpu: String,
        mode: PascalMode,
        strict: Boolean,
        defines: Collection<String> = emptyList(),
    ): PascalConditionalConfiguration

    /**
     * Whether GDB reads the debug information this compiler emits. The Debug runner asks before building
     * (ADR-0003: the decision is here, not in the XDebugger adapter).
     */
    val debuggableWithGdb: Boolean get() = true

    /**
     * The language this compiler accepts, which is the language the editor reads the project's files in
     * (ADR-0005). Free Pascal unless a driver says otherwise.
     */
    val dialect: com.activemind.intellij.pascal.lang.PascalDialect
        get() = com.activemind.intellij.pascal.lang.PascalDialect.FREE_PASCAL

    /**
     * The names this compiler provides without any `uses` clause: what the unresolved-reference inspection
     * keeps silent about and completion offers as "builtin". Free Pascal's unless a driver says otherwise.
     */
    val builtins: com.activemind.intellij.pascal.resolve.PascalBuiltinNames
        get() = com.activemind.intellij.pascal.resolve.PascalBuiltins

    /** The primitive types and the types of literals, for expression typing. Free Pascal's by default. */
    val primitives: com.activemind.intellij.pascal.types.PascalPrimitiveTypes
        get() = com.activemind.intellij.pascal.types.FreePascalPrimitiveTypes

    /** The symbols the free-text extra arguments define, in this compiler's spellings. */
    fun definesIn(extraArguments: String): Set<String>

    /**
     * What the project's settings say that this compiler has no way to be told, as sentences for the user.
     * Empty for a compiler that takes everything — which is every one but a compiler lacking a feature.
     */
    fun settingsWithoutEffect(state: PascalToolchainState): List<String> = emptyList()

    /**
     * The directories of this compiler's own sources worth indexing, for the project's target.
     *
     * @param detect whether a location nobody configured may be looked for on the machine. Off under
     *   test, where a suite must not index whatever the host happens to have installed.
     */
    fun librarySourceRoots(state: PascalToolchainState, detect: Boolean): List<Path>

    /** The units every file uses without saying so, in the order the compiler inserts them. */
    fun implicitUnitNames(mode: PascalMode): List<String>

    /**
     * The keywords completion offers under this compiler, from Free Pascal's list for the position (ADR-0005):
     * a word the compiler does not have is not suggested, and its own are.
     */
    fun completionKeywords(freePascal: List<String>, insideBlock: Boolean): List<String> = freePascal

    companion object {
        fun of(kind: PascalCompilerKind): PascalCompilerDriver = when (kind) {
            PascalCompilerKind.FPC -> FpcCompilerDriver
            PascalCompilerKind.BLAISE -> BlaiseCompilerDriver
        }

        fun of(state: PascalToolchainState): PascalCompilerDriver = of(PascalCompilerKind.byName(state.compilerKind))

        fun forProject(project: Project): PascalCompilerDriver = of(PascalToolchainSettings.getInstance(project).state)
    }
}

/** Free Pascal: the behaviour the plugin has always had, behind the seam. */
object FpcCompilerDriver : PascalCompilerDriver {

    override val kind: PascalCompilerKind = PascalCompilerKind.FPC

    override fun executableOf(state: PascalToolchainState): String = state.fpcExecutablePath.trim()

    override fun commandLineFor(request: PascalBuildRequest): GeneralCommandLine =
        PascalCommandLineBuilder.commandLineFor(request)

    override fun expectedExecutable(request: PascalBuildRequest): Path =
        PascalCommandLineBuilder.expectedExecutable(request)

    override fun parseDiagnostic(line: String): PascalCompilerMessage? = PascalCompilerOutputParser.parse(line)

    override fun librarySourceRoots(state: PascalToolchainState, detect: Boolean): List<Path> {
        val tree = sourceTree(state, detect) ?: return emptyList()
        return PascalLibrarySources.rootsFor(tree, state.targetOs, state.targetCpu)
    }

    /** The source tree in use: the configured one when set, otherwise whichever conventional location exists. */
    fun sourceTree(state: PascalToolchainState, detect: Boolean): Path? {
        fun pathOf(text: String): Path? = text.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Path.of(it) }.getOrNull() }

        pathOf(state.fpcSourceDirectory)?.let(PascalLibrarySources::resolveTree)?.let { return it }
        if (!detect) return null
        return PascalLibrarySources.detect(pathOf(state.fpcExecutablePath))?.let(PascalLibrarySources::resolveTree)
    }

    override fun conditionalConfiguration(
        os: String,
        cpu: String,
        mode: PascalMode,
        strict: Boolean,
        defines: Collection<String>,
    ): PascalConditionalConfiguration = PascalPredefinedSymbols.forTarget(os, cpu, mode, strict, defines)

    /** Every `-dX`, with or without a value (`-dX:=1` defines `X`). */
    override fun definesIn(extraArguments: String): Set<String> = extraArguments.split(Regex("\\s+"))
        .filter { it.startsWith("-d") && it.length > 2 }
        .map { it.substring(2).substringBefore(":=").substringBefore('=') }
        .toSet()

    /**
     * `System` always, `ObjPas` in the `objfpc` and `delphi` modes (it redefines `Integer` as `LongInt`
     * and brings the Delphi-style string routines).
     */
    override fun implicitUnitNames(mode: PascalMode): List<String> =
        if (mode == PascalMode.OBJFPC || mode == PascalMode.DELPHI) listOf("System", "ObjPas") else listOf("System")
}
