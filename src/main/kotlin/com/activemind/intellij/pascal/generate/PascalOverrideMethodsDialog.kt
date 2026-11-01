package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.CheckBoxList
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent

/**
 * Which ancestor methods to override, with the declarations shown before they are written.
 *
 * A checkbox list rather than the platform's `MemberChooser`: that class is `@ApiStatus.Internal` at
 * class level, which §0-bis rule 5 forbids outright. `CheckBoxList` is public and does the one thing
 * needed here.
 *
 * Items are listed in the order the planner found them — nearest ancestor first, declaration order
 * within it, `TObject`'s built-in virtuals last — and each is labelled with the ancestor that declares
 * it, because `Destroy` from `TObject` and `Execute` from `TThread` are different decisions. The
 * preview is the same text the plan will insert into the class, so what is shown is what is written.
 */
internal class PascalOverrideMethodsDialog(
    project: Project,
    className: String,
    private val candidates: PascalOverrideCandidates,
) : DialogWrapper(project) {

    private val list = CheckBoxList<PascalOverridable>()

    private val preview = JBTextArea(8, 64).apply {
        isEditable = false
        lineWrap = false
    }

    init {
        title = PascalBundle.message("generate.override.dialogTitle", className)
        setOKButtonText(PascalBundle.message("generate.override.confirm"))
        candidates.items.forEach { item ->
            list.addItem(item, labelOf(item), false)
        }
        list.setCheckBoxListListener { _, _ -> refresh() }
        init()
        refresh()
    }

    /** The checked items, in list order. Recomputed, never cached. */
    fun selected(): List<PascalOverridable> =
        (0 until list.itemsCount).mapNotNull { index ->
            list.getItemAt(index)?.takeIf { list.isItemSelected(index) }
        }

    override fun createCenterPanel(): JComponent = panel {
        row {
            cell(JBScrollPane(list)).align(AlignX.FILL)
        }
        row {
            link(PascalBundle.message("generate.override.selectAll")) { selectAll(true) }
            link(PascalBundle.message("generate.override.selectNone")) { selectAll(false) }
        }
        candidates.notes.forEach { note ->
            row { comment(note) }
        }
        row(PascalBundle.message("generate.override.preview")) {}
        row {
            cell(JBScrollPane(preview)).align(AlignX.FILL)
        }
    }

    private fun selectAll(value: Boolean) {
        candidates.items.forEach { list.setItemSelected(it, value) }
        refresh()
    }

    private fun refresh() {
        val chosen = selected()
        preview.text = chosen.joinToString("\n") { PascalOverrideText.declaration(it, overload = false).trim() }
        preview.caretPosition = 0
        isOKActionEnabled = chosen.isNotEmpty()
    }

    /** `TBase: procedure Foo(A: Integer)`, with the source named when it is the built-in table. */
    private fun labelOf(item: PascalOverridable): String = buildString {
        append(item.ownerName)
        if (item.wellKnown) append(" (built-in)")
        append(": ").append(item.headingText)
        if (item.isAbstract) append("  [abstract]")
    }
}
