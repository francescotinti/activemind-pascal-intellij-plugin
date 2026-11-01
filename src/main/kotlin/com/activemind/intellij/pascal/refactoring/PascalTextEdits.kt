package com.activemind.intellij.pascal.refactoring

import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile

/** One change to a document: an insertion when [length] is zero, a replacement otherwise. */
data class PascalTextEdit(val offset: Int, val text: String, val length: Int = 0)

/**
 * Applies a set of edits computed against the **original** text, in one command.
 *
 * The same discipline as `generate/PascalAccessorWriter`, which it generalises for the refactorings:
 * every offset was computed before anything changed, so the edits are applied bottom-up and never
 * overlap — a planner that produced overlapping edits has a bug, and the writer does not paper over
 * it. One `WriteCommandAction` means one undo.
 *
 * `file.fileDocument`, never `PsiDocumentManager.getDocument(file)`: the latter is null for the
 * non-physical copy the platform builds for an intention preview (`PascalImplementRoutineFix`).
 */
object PascalTextEdits {

    fun applyTo(document: Document, edits: List<PascalTextEdit>) {
        edits.sortedByDescending { it.offset }.forEach { edit ->
            if (edit.length > 0) {
                document.replaceString(edit.offset, edit.offset + edit.length, edit.text)
            } else {
                document.insertString(edit.offset, edit.text)
            }
        }
    }

    fun apply(project: Project, file: PsiFile, edits: List<PascalTextEdit>, title: String) {
        if (edits.isEmpty()) return
        val document = file.fileDocument
        WriteCommandAction.runWriteCommandAction(
            project,
            title,
            null,
            {
                applyTo(document, edits)
                PsiDocumentManager.getInstance(project).commitDocument(document)
            },
            file,
        )
    }
}
