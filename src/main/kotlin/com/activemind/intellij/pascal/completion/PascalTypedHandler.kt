package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.codeInsight.AutoPopupController
import com.intellij.codeInsight.completion.CompletionType
import com.intellij.codeInsight.editorActions.TypedHandlerDelegate
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiFile

/**
 * Two moments at which the author wants help without asking (CLAUDE.md §13.3):
 *
 * - `(` shows the parameters: the call has just been opened and the arguments are what comes next;
 * - `.` opens the member popup (1.34.0). The platform's own auto-popup (`CompletionAutoPopupHandler`) fires on
 *   identifier characters only; a dot is the language's job, as it is in Java. An earlier version of this file
 *   claimed the platform did it — the end-to-end test passed, but through another handler that a settings
 *   change can switch off, and in the user's IDE nothing appeared after `Stream.`. The condition
 *   (`PascalMemberDot`) keeps `3.`, `0..3`, `end.` and dots in comments or strings quiet.
 *
 * `scheduleAutoPopup(Editor, CompletionType, Condition)` is the current overload (verified with `javap`: only
 * `@RequiresEdt`); `autoPopupMemberLookup` is deprecated and is not used.
 *
 * Scheduling only: both popups still obey the user's *Code Completion* settings, and Ctrl+P / Ctrl+Space work
 * regardless.
 */
class PascalTypedHandler : TypedHandlerDelegate() {

    override fun checkAutoPopup(
        charTyped: Char,
        project: Project,
        editor: Editor,
        file: PsiFile,
    ): Result {
        if (file !is PascalFile) return Result.CONTINUE
        when (charTyped) {
            '(' -> AutoPopupController.getInstance(project).autoPopupParameterInfo(editor, null)
            '.' -> AutoPopupController.getInstance(project).scheduleAutoPopup(editor, CompletionType.BASIC) { psiFile ->
                PascalMemberDot.isMemberDot(psiFile, editor.caretModel.offset)
            }
        }
        return Result.CONTINUE
    }
}
