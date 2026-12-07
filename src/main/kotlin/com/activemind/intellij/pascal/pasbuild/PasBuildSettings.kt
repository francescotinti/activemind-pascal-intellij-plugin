package com.activemind.intellij.pascal.pasbuild

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project
import com.intellij.util.xmlb.XmlSerializerUtil

/**
 * What the project knows about PasBuild: where the tool is, which `project.xml` was imported with which
 * profiles, and — the part that makes a reload safe — **what that import contributed** (ADR-0004).
 *
 * The contribution is recorded so that the next import removes exactly it and nothing the user
 * configured by hand: a define typed in Settings, a source folder marked in Project Structure.
 */
class PasBuildState {
    /** Empty means "look on the PATH". */
    var pasbuildExecutablePath: String = ""

    /** The root `project.xml` of the last import; empty when nothing was imported. */
    var projectFilePath: String = ""
    var activeProfiles: MutableList<String> = mutableListOf()

    /** A fingerprint of every file of the reactor at import time: a different one means "reload is due". */
    var importedFingerprint: String = ""

    var contributedSourceRoots: MutableList<String> = mutableListOf()
    var contributedTestRoots: MutableList<String> = mutableListOf()
    var contributedExcludedRoots: MutableList<String> = mutableListOf()
    var contributedDefines: MutableList<String> = mutableListOf()
    var contributedUnitPaths: MutableList<String> = mutableListOf()
    var contributedMainSourcePath: String = ""

    /**
     * Directories outside the project that `pasbuild resolve` named as sources the project compiles
     * against. Read by `PascalLibraryRoots`, which indexes them as a library of their own.
     */
    var contributedLibraryRoots: MutableList<String> = mutableListOf()

    /** Where PasBuild puts the executable of the application Run starts; empty in a reactor of libraries. */
    var executablePath: String = ""
}

@Service(Service.Level.PROJECT)
@State(name = "PascalPasBuild", storages = [Storage("pascal.xml")])
class PasBuildSettings : PersistentStateComponent<PasBuildState> {

    private var state = PasBuildState()

    override fun getState(): PasBuildState = state

    override fun loadState(state: PasBuildState) {
        XmlSerializerUtil.copyBean(state, this.state)
    }

    val isImported: Boolean get() = state.projectFilePath.isNotEmpty()

    companion object {
        fun getInstance(project: Project): PasBuildSettings = project.service()
    }
}
