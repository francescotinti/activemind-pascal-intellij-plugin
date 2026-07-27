package com.activemind.intellij.pascal.editor

import com.intellij.openapi.Disposable
import com.intellij.openapi.components.Service
import com.intellij.openapi.components.service
import com.intellij.openapi.project.Project

/**
 * Lifetime for the editor-factory listener: a project-level service is disposed with its project, so the
 * listener cannot outlive the window that installed it.
 */
@Service(Service.Level.PROJECT)
class PascalEditorFontDisposable : Disposable {
    override fun dispose() = Unit

    companion object {
        fun getInstance(project: Project): PascalEditorFontDisposable = project.service()
    }
}
