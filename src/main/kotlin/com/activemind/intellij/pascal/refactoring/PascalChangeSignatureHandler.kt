package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalRoutineHeading
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.refactoring.changeSignature.ChangeSignatureHandler
import com.intellij.refactoring.util.CommonRefactoringUtil

/**
 * Ctrl+F6 and *Refactor | Change Signature…* for Object Pascal.
 *
 * Only the interface is the platform's: the dialog and the processor are the plugin's own, because the
 * platform's `ChangeSignatureDialogBase` models Java (delegates, "any single variable") and its usage
 * processor is a global extension point. The target is a routine under the caret — its heading, its
 * body, or a call to it — and the change goes to the root of the override chain, which the dialog names.
 */
class PascalChangeSignatureHandler : ChangeSignatureHandler {

    override fun findTargetMember(element: PsiElement): PsiElement? = routineOf(element)

    override fun findTargetMember(file: PsiFile, editor: Editor): PsiElement? {
        val offset = editor.caretModel.offset
        (file.findReferenceAt(offset)?.resolve() as? PascalRoutineDecl)?.let { return it }
        return file.findElementAt(offset)?.let { routineOf(it) }
    }

    override fun getTargetNotFoundMessage(): String = PascalBundle.message("refactoring.changeSignature.refuse.notFound")

    override fun invoke(project: Project, editor: Editor?, file: PsiFile?, dataContext: DataContext?) {
        if (editor == null || file == null) return
        val target = findTargetMember(file, editor) as? PascalRoutineDecl
        if (target == null) {
            CommonRefactoringUtil.showErrorHint(project, editor, targetNotFoundMessage, PascalBundle.message("refactoring.changeSignature.title"), null)
            return
        }
        invokeOn(project, editor, target)
    }

    override fun invoke(project: Project, elements: Array<out PsiElement>, dataContext: DataContext?) {
        val target = elements.firstOrNull()?.let { routineOf(it) } ?: return
        invokeOn(project, null, target)
    }

    private fun invokeOn(project: Project, editor: Editor?, target: PascalRoutineDecl) {
        val root = PascalChangeSignature.rootOf(target)
        PascalChangeSignature.refusal(root)?.let { reason ->
            if (editor != null) CommonRefactoringUtil.showErrorHint(project, editor, reason, PascalBundle.message("refactoring.changeSignature.title"), null)
            return
        }
        val dialog = PascalChangeSignatureDialog(project, root)
        if (!dialog.showAndGet()) return

        val processor = PascalChangeSignatureProcessor(project, root, dialog.model(), dialog.includeOverrides())
        processor.previewRequested = dialog.previewRequested
        processor.run()
    }

    /** The routine [element] belongs to: the one whose heading holds it, else the one whose body does. */
    private fun routineOf(element: PsiElement): PascalRoutineDecl? {
        if (element is PascalRoutineDecl) return element
        PsiTreeUtil.getParentOfType(element, PascalRoutineHeading::class.java, false)?.let { heading ->
            return heading.parent as? PascalRoutineDecl
        }
        return PsiTreeUtil.getParentOfType(element, PascalRoutineDecl::class.java, false)
    }
}
