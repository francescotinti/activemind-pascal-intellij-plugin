package com.activemind.intellij.pascal.editor

import com.activemind.intellij.pascal.lang.PascalFileType
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.editor.event.EditorFactoryEvent
import com.intellij.openapi.editor.event.EditorFactoryListener
import com.intellij.openapi.editor.ex.EditorEx
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.startup.ProjectActivity

/**
 * Shows Pascal files in a fixed font, leaving every other editor alone.
 *
 * The editor font is a **global** setting in this platform — there is no per-language font — so this
 * works the way the platform's own diff and console views do: the editor is given a *bound delegate* of
 * the current colour scheme, which inherits every colour, size and attribute from it and overrides only
 * the font family. Nothing about the user's scheme is modified, and turning the option off restores the
 * ordinary appearance on the next editor.
 *
 * On by default, because it was asked for as a default; a checkbox in Settings | Tools | Free Pascal
 * turns it off.
 */
class PascalEditorFontApplier : ProjectActivity {

    override suspend fun execute(project: Project) {
        EditorFactory.getInstance().addEditorFactoryListener(
            object : EditorFactoryListener {
                override fun editorCreated(event: EditorFactoryEvent) = applyTo(event.editor)
            },
            // Disposed with the project, so no listener outlives the window that installed it.
            PascalEditorFontDisposable.getInstance(project),
        )
    }

    internal fun applyTo(editor: Editor) {
        if (editor !is EditorEx || !isPascal(editor)) return

        val settings = PascalEditorFontSettings.getInstance()
        if (!settings.useFixedFont) return

        val family = PascalEditorFont.resolve(settings.fontFamily) ?: return

        // A delegate rather than the scheme itself: editing the scheme would change the font everywhere.
        val scheme = editor.createBoundColorSchemeDelegate(null)
        scheme.editorFontName = family
        editor.colorsScheme = scheme
    }

    private fun isPascal(editor: Editor): Boolean {
        val file = FileDocumentManager.getInstance().getFile(editor.document) ?: return false
        return file.fileType == PascalFileType
    }
}
