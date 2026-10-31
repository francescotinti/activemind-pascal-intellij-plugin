package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager

/**
 * Applies a [PascalAccessorPlan] to a file.
 *
 * Separate from the action so the tests drive the same writer that ships. A test that reimplemented
 * the apply step would pass while the real one inserted in the wrong order — and insertion order is
 * precisely what is easy to get wrong here.
 */
internal object PascalAccessorWriter {

    fun apply(project: Project, file: PascalFile, plan: PascalAccessorPlan) {
        if (plan.isEmpty) return

        // `file.fileDocument`, not `PsiDocumentManager.getDocument(file)`, for the reason recorded in
        // PascalImplementRoutineFix: the latter returns null for the non-physical copy the platform
        // builds to render a preview.
        val document = file.fileDocument

        // One command, so one undo puts the file back.
        //
        // Applied bottom-up because every offset was computed against the original text: inserting
        // into the class first would shift the implementation offset by exactly the length of what
        // was inserted, and the bodies would land inside the previous routine.
        WriteCommandAction.runWriteCommandAction(
            project,
            PascalBundle.message("generate.accessors.title"),
            null,
            {
                plan.edits.sortedByDescending { it.offset }.forEach { edit ->
                    document.insertString(edit.offset, edit.text)
                }
                PsiDocumentManager.getInstance(project).commitDocument(document)
            },
            file,
        )
    }
}
