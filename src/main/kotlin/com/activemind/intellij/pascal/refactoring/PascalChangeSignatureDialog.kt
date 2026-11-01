package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.ui.ValidationInfo
import com.intellij.ui.ToolbarDecorator
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import com.intellij.ui.table.JBTable
import com.intellij.util.ui.ColumnInfo
import com.intellij.util.ui.ListTableModel
import java.awt.event.ActionEvent
import javax.swing.AbstractAction
import javax.swing.Action
import javax.swing.DefaultCellEditor
import javax.swing.JComponent
import javax.swing.table.TableCellEditor

/**
 * The new signature, as a table the user edits, with the heading it produces shown underneath.
 *
 * One row per parameter **name**: `A, B: Integer` arrives as two rows and leaves as one group again if
 * the two still match. A new row needs a default value for the heading or a value for the call sites,
 * and the dialog says which is missing before the processor would say the same as a conflict.
 */
class PascalChangeSignatureDialog(
    project: Project,
    private val root: PascalRoutineDecl,
) : DialogWrapper(project) {

    private val original = PascalChangeSignature.modelOf(root)
    private val signatureName = PascalRoutinePairs.ownerOf(root)?.let { "$it.${root.name}" } ?: root.name.orEmpty()

    /** Set when the user leaves through *Preview* rather than *Refactor*. */
    var previewRequested: Boolean = false
        private set

    private class Row(
        var name: String,
        var type: String,
        var modifier: PascalParameterModifier,
        var default: String,
        val originalIndex: Int?,
        var callSiteValue: String,
    ) {
        fun toModel() = PascalParameterModel(
            name.trim(), type.trim(), modifier,
            default.trim().takeIf { it.isNotEmpty() }, originalIndex,
            callSiteValue.trim().takeIf { it.isNotEmpty() },
        )
    }

    private val tableModel = ListTableModel<Row>(
        column(PascalBundle.message("refactoring.changeSignature.column.modifier"), { it.modifier.keyword.orEmpty() }, { row, value -> row.modifier = PascalParameterModifier.fromKeyword(value) }, modifierEditor()),
        column(PascalBundle.message("refactoring.changeSignature.column.name"), { it.name }, { row, value -> row.name = value }),
        column(PascalBundle.message("refactoring.changeSignature.column.type"), { it.type }, { row, value -> row.type = value }),
        column(PascalBundle.message("refactoring.changeSignature.column.default"), { it.default }, { row, value -> row.default = value }),
        column(PascalBundle.message("refactoring.changeSignature.column.value"), { it.callSiteValue }, { row, value -> row.callSiteValue = value }),
    ).also { model ->
        model.items = original.parameters.map { Row(it.name, it.typeText, it.modifier, it.defaultText.orEmpty(), it.originalIndex, "") }.toMutableList()
    }

    private val table = JBTable(tableModel).apply { setShowGrid(false) }
    private val overrides = JBCheckBox(PascalBundle.message("refactoring.changeSignature.overrides"), true)
    private val preview = JBTextArea(3, 70).apply { isEditable = false; lineWrap = true }

    init {
        title = PascalBundle.message("refactoring.changeSignature.dialogTitle", signatureName)
        setOKButtonText(PascalBundle.message("refactoring.changeSignature.confirm"))
        tableModel.addTableModelListener { refresh() }
        init()
        refresh()
    }

    fun model(): PascalSignatureModel = PascalSignatureModel(tableModel.items.map { it.toModel() }, original.resultTypeText)

    fun includeOverrides(): Boolean = overrides.isSelected

    override fun createCenterPanel(): JComponent {
        val decorator = ToolbarDecorator.createDecorator(table)
            .setAddAction {
                tableModel.addRow(Row("", "", PascalParameterModifier.NONE, "", null, ""))
                table.editCellAt(tableModel.rowCount - 1, 1)
                refresh()
            }
            .setRemoveAction {
                table.selectedRows.sortedDescending().forEach { tableModel.removeRow(it) }
                refresh()
            }
            .setMoveUpAction { moveSelected(-1) }
            .setMoveDownAction { moveSelected(1) }

        return panel {
            row { cell(decorator.createPanel()).align(AlignX.FILL) }
            original.resultTypeText?.let { result ->
                row(PascalBundle.message("refactoring.changeSignature.result")) { label(result) }
            }
            row { cell(overrides) }
            row(PascalBundle.message("refactoring.changeSignature.preview")) { cell(preview).align(AlignX.FILL) }
        }
    }

    override fun getPreferredFocusedComponent(): JComponent = table

    override fun doValidate(): ValidationInfo? {
        if (table.isEditing) table.cellEditor.stopCellEditing()
        val problems = PascalChangeSignature.validate(model().parameters, PascalChangeSignature.halvesOf(root), hasCallSites = false)
        return problems.firstOrNull()?.let { ValidationInfo(it, table) }
    }

    override fun createActions(): Array<Action> = arrayOf(okAction, previewAction, cancelAction)

    private val previewAction: Action = object : AbstractAction(PascalBundle.message("refactoring.changeSignature.previewButton")) {
        override fun actionPerformed(e: ActionEvent) {
            previewRequested = true
            doOKAction()
        }
    }

    override fun doOKAction() {
        if (table.isEditing) table.cellEditor.stopCellEditing()
        super.doOKAction()
    }

    private fun moveSelected(delta: Int) {
        val row = table.selectedRow
        val target = row + delta
        if (row < 0 || target < 0 || target >= tableModel.rowCount) return
        tableModel.exchangeRows(row, target)
        table.setRowSelectionInterval(target, target)
        refresh()
    }

    private fun refresh() {
        val parameters = model().parameters
        val heading = buildString {
            append(if (original.resultTypeText != null) "function " else "procedure ")
            append(signatureName)
            append(PascalChangeSignature.renderParameterList(parameters))
            original.resultTypeText?.let { append(": ").append(it) }
            append(';')
        }
        preview.text = heading
        preview.caretPosition = 0
    }

    private fun column(
        title: String,
        read: (Row) -> String,
        write: (Row, String) -> Unit,
        editor: TableCellEditor? = null,
    ): ColumnInfo<Row, String> = object : ColumnInfo<Row, String>(title) {
        override fun valueOf(item: Row): String = read(item)
        override fun setValue(item: Row, value: String) { write(item, value); refresh() }
        override fun isCellEditable(item: Row): Boolean = true
        override fun getEditor(item: Row): TableCellEditor? = editor
    }

    private fun modifierEditor(): TableCellEditor =
        DefaultCellEditor(ComboBox(PascalParameterModifier.entries.map { it.keyword.orEmpty() }.toTypedArray()))
}
