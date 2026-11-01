package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.codeInsight.intention.PsiElementBaseIntentionAction
import com.intellij.codeInsight.intention.preview.IntentionPreviewInfo
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.refactoring.util.CommonRefactoringUtil

/**
 * *Move to interface section* / *Move to implementation section*, as intentions on a declaration.
 *
 * An intention rather than a refactoring handler because that is where a reader looks for "make this
 * public" — `Alt+Enter` on the thing — and because an intention gets a preview. `startInWriteAction`
 * is false so that the usage search runs outside the write lock; the edits are then applied in a
 * command of their own. That choice costs the default preview, which [generatePreview] provides.
 */
abstract class PascalMoveDeclarationIntention(
    private val direction: PascalMoveDirection,
) : PsiElementBaseIntentionAction() {

    override fun getFamilyName(): String = PascalBundle.message("refactoring.moveDeclaration.family")

    override fun getText(): String = when (direction) {
        PascalMoveDirection.TO_INTERFACE -> PascalBundle.message("refactoring.moveDeclaration.toInterface")
        PascalMoveDirection.TO_IMPLEMENTATION -> PascalBundle.message("refactoring.moveDeclaration.toImplementation")
    }

    override fun startInWriteAction(): Boolean = false

    // Structural only: a target at section level, on the right side. Everything that resolves or
    // searches waits for invoke, because this runs on every highlighting pass.
    override fun isAvailable(project: Project, editor: Editor?, element: PsiElement): Boolean {
        if (element.containingFile !is PascalFile) return false
        val target = PascalMoveDeclaration.target(element) ?: return false
        return PascalMoveDeclaration.directionOf(target) == direction
    }

    override fun invoke(project: Project, editor: Editor?, element: PsiElement) {
        val file = element.containingFile as? PascalFile ?: return
        val target = PascalMoveDeclaration.target(element) ?: return

        when (val plan = PascalMoveDeclaration.plan(file, target, checkUsages = true)) {
            is PascalMoveDeclarationPlan.Refused ->
                if (editor != null) CommonRefactoringUtil.showErrorHint(project, editor, plan.reason, text, null)

            is PascalMoveDeclarationPlan.Ready -> PascalTextEdits.apply(project, file, plan.edits, text)
        }
    }

    /**
     * The preview, written out: the default one is empty for an action that does not start in a write
     * action, because such an action may show a dialog. This one shows none, so it plans on the copy
     * the platform hands over and applies the edits to it. The usage search is skipped on the copy — it
     * would search the real project for a copy's element — so a refusal on that ground shows a diff the
     * real invocation then declines; the other refusals are checked and show nothing.
     */
    override fun generatePreview(project: Project, editor: Editor, file: PsiFile): IntentionPreviewInfo {
        val element = file.findElementAt(editor.caretModel.offset) ?: return IntentionPreviewInfo.EMPTY
        val target = PascalMoveDeclaration.target(element) ?: return IntentionPreviewInfo.EMPTY
        val plan = PascalMoveDeclaration.plan(file, target, checkUsages = false) as? PascalMoveDeclarationPlan.Ready
            ?: return IntentionPreviewInfo.EMPTY
        val document = file.fileDocument
        PascalTextEdits.applyTo(document, plan.edits)
        PsiDocumentManager.getInstance(project).commitDocument(document)
        return IntentionPreviewInfo.DIFF
    }
}

class PascalMoveToInterfaceIntention : PascalMoveDeclarationIntention(PascalMoveDirection.TO_INTERFACE)

class PascalMoveToImplementationIntention : PascalMoveDeclarationIntention(PascalMoveDirection.TO_IMPLEMENTATION)
