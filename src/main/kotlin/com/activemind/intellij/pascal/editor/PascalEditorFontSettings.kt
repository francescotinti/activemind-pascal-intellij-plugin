package com.activemind.intellij.pascal.editor

import com.intellij.openapi.components.PersistentStateComponent
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.State
import com.intellij.openapi.components.Storage
import com.intellij.openapi.components.service

/** Persisted editor-font preferences (CLAUDE.md §4.3). */
class PascalEditorFontState {
    var useFixedFont: Boolean = true

    /** Empty means "the first installed font of the preference order". */
    var fontFamily: String = ""
}

/**
 * Application-level, not per project: which font someone wants to read Pascal in does not change from
 * one project to the next, and asking again for every project would be a worse default than any font.
 */
@Service(Service.Level.APP)
@State(name = "PascalEditorFont", storages = [Storage("pascal-editor.xml")])
class PascalEditorFontSettings : PersistentStateComponent<PascalEditorFontState> {

    private var state = PascalEditorFontState()

    override fun getState(): PascalEditorFontState = state

    override fun loadState(state: PascalEditorFontState) {
        this.state = state
    }

    var useFixedFont: Boolean
        get() = state.useFixedFont
        set(value) { state.useFixedFont = value }

    var fontFamily: String
        get() = state.fontFamily
        set(value) { state.fontFamily = value }

    companion object {
        fun getInstance(): PascalEditorFontSettings = service()
    }
}
