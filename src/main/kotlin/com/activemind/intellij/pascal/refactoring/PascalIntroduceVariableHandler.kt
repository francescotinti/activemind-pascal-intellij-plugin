package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.lang.refactoring.RefactoringSupportProvider
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.refactoring.RefactoringActionHandler
import com.intellij.refactoring.util.CommonRefactoringUtil

/**
 * Introduce Variable, wired into Refactor | Extract (CLAUDE.md §14.4).
 *
 * The decision lives in [PascalIntroduceVariable]; this only turns it into an edit. When the plan refuses,
 * the reason is shown to the user rather than swallowed: a refactoring that quietly does nothing is the
 * most annoying kind.
 */
class PascalIntroduceVariableHandler : RefactoringActionHandler {

    override fun invoke(project: Project, editor: Editor?, file: PsiFile?, dataContext: DataContext?) {
        if (editor == null || file == null) return

        val selection = editor.selectionModel
        val range = if (selection.hasSelection()) {
            TextRange(selection.selectionStart, selection.selectionEnd)
        } else {
            TextRange(editor.caretModel.offset, editor.caretModel.offset)
        }

        when (val plan = PascalIntroduceVariable.plan(file, range)) {
            is PascalIntroduceVariablePlan.Refused ->
                CommonRefactoringUtil.showErrorHint(
                    project,
                    editor,
                    plan.reason,
                    PascalBundle.message("refactoring.introduceVariable.title"),
                    null,
                )

            is PascalIntroduceVariablePlan.Ready -> apply(project, file, plan)
        }
    }

    override fun invoke(project: Project, elements: Array<out PsiElement>, dataContext: DataContext?) {
        // Introduce Variable is driven by a selection in the editor; there is nothing sensible to do with
        // a bare element list, and pretending otherwise would produce an edit the user did not aim at.
    }

    /**
     * Applies the plan as a single undoable command.
     *
     * The expression is replaced **before** the declaration is inserted, so the recorded declaration offset
     * is still valid: inserting first would shift every offset after it, including the one being replaced.
     */
    fun apply(project: Project, file: PsiFile, plan: PascalIntroduceVariablePlan.Ready) {
        val documentManager = PsiDocumentManager.getInstance(project)
        val document = documentManager.getDocument(file) ?: return
        val expressionRange = plan.expression.textRange

        WriteCommandAction.runWriteCommandAction(
            project,
            PascalBundle.message("refactoring.introduceVariable.title"),
            null,
            {
                document.replaceString(expressionRange.startOffset, expressionRange.endOffset, plan.name)
                document.insertString(plan.declarationOffset, plan.declarationText)
                documentManager.commitDocument(document)
            },
            file,
        )
    }
}

/** Registers the Pascal refactorings the platform should offer. */
class PascalRefactoringSupportProvider : RefactoringSupportProvider() {

    override fun getIntroduceVariableHandler(): RefactoringActionHandler = PascalIntroduceVariableHandler()

    /** Rename is already supported through the named-element PSI, so it needs no extra opt-in here. */
    override fun isMemberInplaceRenameAvailable(element: PsiElement, context: PsiElement?): Boolean = true

    /** Safe Delete: the platform asks here before offering it; the rules are in [PascalSafeDeleteSupport]. */
    override fun isSafeDeleteAvailable(element: PsiElement): Boolean = PascalSafeDeleteSupport.isAvailable(element)
}
