package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.codeInsight.AutoPopupController
import com.intellij.codeInsight.editorActions.TypedHandlerDelegate
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile

/**
 * Shows the parameters as soon as the call is opened (CLAUDE.md §13.3).
 *
 * A dot deliberately does NOT schedule a member popup here. It was investigated as the cause of a
 * report that member completion "only worked in the declaring unit" and disproved: the end-to-end
 * auto-popup test passes with and without the call, because the platform already opens the popup after
 * a dot. The only overload that would have expressed it is deprecated, so adding it would have traded a
 * clean verifier verdict for a line that changes nothing.
 *
 * `PascalParameterInfoHandler` has always been able to answer; nothing asked it. Parameter Info appears
 * by itself only when a language schedules it, and typing `(` is the moment it is wanted — that is the
 * point at which the author has committed to a call and has to supply the arguments.
 *
 * Scheduling only: the popup still obeys *Editor | General | Code Completion | Show parameter name
 * hints*, so a user who has turned it off keeps it off, and Ctrl+P works regardless.
 */
class PascalTypedHandler : TypedHandlerDelegate() {

    override fun checkAutoPopup(
        charTyped: Char,
        project: Project,
        editor: Editor,
        file: PsiFile,
    ): Result {
        if (charTyped == '(' && file is PascalFile) {
            AutoPopupController.getInstance(project).autoPopupParameterInfo(editor, null)
        }
        return Result.CONTINUE
    }
}
