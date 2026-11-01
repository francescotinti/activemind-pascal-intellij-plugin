package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.resolve.PascalUnitResolver
import com.intellij.lang.Language
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.refactoring.move.MoveCallback
import com.intellij.refactoring.move.MoveHandlerDelegate
import com.intellij.refactoring.util.CommonRefactoringUtil
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent

/**
 * F6 and *Refactor | Move…* on a unit-level declaration: the platform's `MoveHandler` asks each
 * delegate in turn, and this one answers for a routine, type, constant or variable at section level.
 *
 * `canMove(PsiElement[], PsiElement, PsiReference)` is the overload the platform calls; the two-argument
 * one is deprecated and left alone. `tryToMove` handles the editor path end to end — the chooser, then
 * the processor — so the platform never has to pick a target container for us.
 */
class PascalMoveToUnitHandler : MoveHandlerDelegate() {

    override fun supportsLanguage(language: Language): Boolean = language == PascalLanguage

    override fun canMove(elements: Array<out PsiElement>, targetContainer: PsiElement?, reference: PsiReference?): Boolean =
        elements.size == 1 && PascalMoveDeclaration.target(elements[0]) != null &&
            (targetContainer == null || targetContainer is PascalFile)

    override fun isValidTarget(targetElement: PsiElement?, sources: Array<out PsiElement>): Boolean = targetElement is PascalFile

    override fun getActionName(elements: Array<out PsiElement>): String = PascalBundle.message("refactoring.moveToUnit.actionName")

    override fun tryToMove(element: PsiElement, project: Project, dataContext: DataContext?, reference: PsiReference?, editor: Editor?): Boolean {
        val declaration = PascalMoveDeclaration.target(element) ?: return false
        move(project, declaration, null, editor)
        return true
    }

    override fun doMove(project: Project, elements: Array<out PsiElement>, targetContainer: PsiElement?, callback: MoveCallback?) {
        val declaration = elements.singleOrNull()?.let { PascalMoveDeclaration.target(it) } ?: return
        move(project, declaration, targetContainer as? PascalFile, null)
        callback?.refactoringCompleted()
    }

    private fun move(project: Project, declaration: PascalNamedElement, preselected: PascalFile?, editor: Editor?) {
        val source = declaration.containingFile as? PascalFile ?: return
        val candidates = unitsOf(project).filter { it.second != source }
        if (candidates.isEmpty()) {
            if (editor != null) CommonRefactoringUtil.showErrorHint(project, editor, PascalBundle.message("refactoring.moveToUnit.refuse.noTargets"), PascalBundle.message("refactoring.moveToUnit.title"), null)
            return
        }
        val dialog = PascalMoveToUnitDialog(project, declaration.name.orEmpty(), candidates, preselected)
        if (!dialog.showAndGet()) return
        val target = dialog.chosen() ?: return

        val processor = PascalMoveToUnitProcessor(project, declaration, target)
        processor.previewRequested = dialog.previewRequested
        processor.run()
    }

    /** Every unit of the project with its file, by declared name. */
    private fun unitsOf(project: Project): List<Pair<String, PascalFile>> {
        val scope = GlobalSearchScope.projectScope(project)
        return PascalUnitResolver.availableUnitNames(project, scope)
            .mapNotNull { key -> PascalUnitResolver.findUnit(project, key, scope)?.let { file -> (PascalMoveToUnit.unitNameOf(file) ?: key) to file } }
            .distinctBy { it.second }
            .sortedBy { it.first.lowercase() }
    }
}

/** Which unit the declaration goes to. */
class PascalMoveToUnitDialog(
    project: Project,
    declarationName: String,
    private val candidates: List<Pair<String, PascalFile>>,
    preselected: PascalFile?,
) : DialogWrapper(project) {

    var previewRequested: Boolean = false
        private set

    private val combo = ComboBox(candidates.map { it.first }.toTypedArray()).apply {
        preselected?.let { file -> candidates.indexOfFirst { it.second == file }.takeIf { it >= 0 }?.let { selectedIndex = it } }
    }

    init {
        title = PascalBundle.message("refactoring.moveToUnit.dialogTitle", declarationName)
        setOKButtonText(PascalBundle.message("refactoring.moveToUnit.confirm"))
        init()
    }

    fun chosen(): PascalFile? = candidates.getOrNull(combo.selectedIndex)?.second

    override fun createCenterPanel(): JComponent = panel {
        row(PascalBundle.message("refactoring.moveToUnit.target")) { cell(combo).align(AlignX.FILL) }
    }

    override fun getPreferredFocusedComponent(): JComponent = combo

    override fun createActions() = arrayOf(okAction, previewAction, cancelAction)

    private val previewAction = object : javax.swing.AbstractAction(PascalBundle.message("refactoring.moveToUnit.previewButton")) {
        override fun actionPerformed(e: java.awt.event.ActionEvent) {
            previewRequested = true
            doOKAction()
        }
    }
}
