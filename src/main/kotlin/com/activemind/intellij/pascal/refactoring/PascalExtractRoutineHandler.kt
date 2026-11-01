package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.openapi.actionSystem.DataContext
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.refactoring.RefactoringActionHandler
import com.intellij.refactoring.util.CommonRefactoringUtil
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * *Refactor | Extract | Routine…* (`Ctrl+Alt+M`).
 *
 * The platform's `ExtractMethodAction` dispatches to `RefactoringSupportProvider.getExtractMethodHandler()`;
 * there is no language-neutral extract-method machinery behind it (verified on the 2026.2 jars: the
 * handler and processor are Java's, the platform offers only duplicate finders and a dialog base). So the
 * handler is the whole feature: analyse the selection, ask for a name, apply the plan in one command.
 * Single-file, so no usage preview; the dialog shows the heading the name produces.
 */
class PascalExtractRoutineHandler : RefactoringActionHandler {

    override fun invoke(project: Project, editor: Editor?, file: PsiFile?, dataContext: DataContext?) {
        if (editor == null || file !is PascalFile) return
        val selection = editor.selectionModel
        val range = if (selection.hasSelection()) TextRange(selection.selectionStart, selection.selectionEnd)
        else TextRange(editor.caretModel.offset, editor.caretModel.offset)

        val analysis = when (val result = PascalExtractRoutine.analyze(file, range)) {
            is PascalExtractAnalysis.Refused -> {
                CommonRefactoringUtil.showErrorHint(project, editor, result.reason, title(), null)
                return
            }
            is PascalExtractAnalysis.Ready -> result
        }

        val dialog = PascalExtractRoutineDialog(project, analysis)
        if (!dialog.showAndGet()) return
        when (val plan = PascalExtractRoutine.plan(analysis, dialog.routineName())) {
            is PascalExtractPlan.Refused -> CommonRefactoringUtil.showErrorHint(project, editor, plan.reason, title(), null)
            is PascalExtractPlan.Ready -> apply(project, file, plan)
        }
    }

    override fun invoke(project: Project, elements: Array<out PsiElement>, dataContext: DataContext?) {
        // Driven by a selection in the editor; a bare element list has no statements to extract.
    }

    companion object {
        fun apply(project: Project, file: PsiFile, plan: PascalExtractPlan.Ready) =
            PascalTextEdits.apply(project, file, plan.edits, title())

        private fun title() = PascalBundle.message("refactoring.extractRoutine.title")
    }
}

/** The name of the new routine, with the heading it produces and the parameters the analysis decided. */
class PascalExtractRoutineDialog(
    project: Project,
    private val analysis: PascalExtractAnalysis.Ready,
) : DialogWrapper(project) {

    private val nameField = JBTextField("Extracted", 30)
    private val signature = javax.swing.JLabel()

    init {
        title = PascalBundle.message("refactoring.extractRoutine.dialogTitle")
        setOKButtonText(PascalBundle.message("refactoring.extractRoutine.confirm"))
        nameField.document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(e: DocumentEvent) = refresh()
            override fun removeUpdate(e: DocumentEvent) = refresh()
            override fun changedUpdate(e: DocumentEvent) = refresh()
        })
        init()
        refresh()
    }

    fun routineName(): String = nameField.text.trim()

    override fun createCenterPanel(): JComponent = panel {
        row(PascalBundle.message("refactoring.extractRoutine.name")) { cell(nameField).align(AlignX.FILL) }
        row(PascalBundle.message("refactoring.extractRoutine.signature")) { cell(signature) }
    }

    override fun getPreferredFocusedComponent(): JComponent = nameField

    override fun doValidate(): ValidationInfo? =
        (PascalExtractRoutine.plan(analysis, routineName()) as? PascalExtractPlan.Refused)
            ?.let { ValidationInfo(it.reason, nameField) }

    private fun refresh() {
        signature.text = PascalExtractRoutineText.heading(analysis, routineName().ifBlank { "Extracted" }, analysis.owner)
    }
}
