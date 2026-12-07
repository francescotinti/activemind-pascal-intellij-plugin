package com.activemind.intellij.pascal.toolchain

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.util.xmlb.XmlSerializerUtil

/** Free Pascal build mode (CLAUDE.md §3.1). The flag spellings are verified against fpc 3.2.3. */
enum class PascalMode(val flag: String, val displayName: String) {
    OBJFPC("-Mobjfpc", "objfpc"),
    DELPHI("-Mdelphi", "delphi"),
    ;

    companion object {
        fun byName(name: String?): PascalMode =
            entries.firstOrNull { it.name.equals(name, ignoreCase = true) } ?: OBJFPC
    }
}

/**
 * Serialized shape of the toolchain configuration.
 *
 * A plain class with mutable properties and no-arg construction, because that is what the platform's
 * XML serializer needs. Nothing sensitive belongs here (§15.2): no passwords, no tokens, and no
 * detected values that would go stale — the version and target are probed, never persisted.
 */
class PascalToolchainState {
    /**
     * A [PascalCompilerKind] by name (ADR-0004). The `fpc*` fields below keep their names — they are in
     * every existing `.idea/pascal.xml` — and belong to Free Pascal whichever compiler is chosen here.
     */
    var compilerKind: String = PascalCompilerKind.FPC.name

    var fpcExecutablePath: String = ""

    /** The `blaise` executable; its RTL and standard library are found from the `blaise.cfg` beside it. */
    var blaiseExecutablePath: String = ""

    /** Empty means "find it": see [PascalLibrarySources.detect]. Stored so a user can override it. */
    var fpcSourceDirectory: String = ""

    /** Empty means "the gdb on PATH" (`GdbExecutable.resolve`). Stored so a user can point at another build. */
    var gdbExecutablePath: String = ""
    var mode: String = PascalMode.OBJFPC.name
    var mainSourcePath: String = ""
    var outputUnitDirectory: String = ""
    var outputExecutableDirectory: String = ""
    var unitPaths: MutableList<String> = mutableListOf()
    var includePaths: MutableList<String> = mutableListOf()
    var libraryPaths: MutableList<String> = mutableListOf()
    var defines: MutableList<String> = mutableListOf()
    var extraArguments: String = ""
    var targetOs: String = ""
    var targetCpu: String = ""
}

/**
 * Per-project Free Pascal configuration, stored in `.idea/pascal.xml` (CLAUDE.md §15.2).
 *
 * A project service rather than an application one: two projects may legitimately build with different
 * compilers, and a per-application setting would silently apply one project's toolchain to another.
 */
@Service(Service.Level.PROJECT)
@State(name = "PascalToolchain", storages = [Storage("pascal.xml")])
class PascalToolchainSettings : PersistentStateComponent<PascalToolchainState> {

    private var state = PascalToolchainState()

    override fun getState(): PascalToolchainState = state

    override fun loadState(state: PascalToolchainState) {
        XmlSerializerUtil.copyBean(state, this.state)
    }

    var fpcExecutablePath: String
        get() = state.fpcExecutablePath
        set(value) { state.fpcExecutablePath = value.trim() }

    var compilerKind: PascalCompilerKind
        get() = PascalCompilerKind.byName(state.compilerKind)
        set(value) { state.compilerKind = value.name }

    /** The compiler the project builds with, as the thing that answers for it. */
    val driver: PascalCompilerDriver get() = PascalCompilerDriver.of(state)

    var mode: PascalMode
        get() = PascalMode.byName(state.mode)
        set(value) { state.mode = value.name }

    var mainSourcePath: String
        get() = state.mainSourcePath
        set(value) { state.mainSourcePath = value.trim() }

    var fpcSourceDirectory: String
        get() = state.fpcSourceDirectory
        set(value) { state.fpcSourceDirectory = value.trim() }

    var gdbExecutablePath: String
        get() = state.gdbExecutablePath
        set(value) { state.gdbExecutablePath = value.trim() }

    companion object {
        fun getInstance(project: Project): PascalToolchainSettings = project.service()
    }
}
