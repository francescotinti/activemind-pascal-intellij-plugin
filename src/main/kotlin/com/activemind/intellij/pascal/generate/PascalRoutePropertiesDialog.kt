package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent

/**
 * Asks whether the properties that still touch the field should go through the new accessors.
 *
 * Shown **only when there is something to rewrite**, which is the one deviation from "a checkbox in the
 * Getters and Setters dialog": that action has had no dialog since 1.12.0 and generates instantly.
 * Making every generation modal to carry a question that usually has no subject would be a worse
 * feature. When the question has a subject, it is asked.
 *
 * The box is ticked by default because asking for accessors on a field that already has a property
 * means wanting the property to use them — but it is a box, not an assumption, since this is the only
 * operation in the plugin that rewrites existing code.
 */
internal class PascalRoutePropertiesDialog(
    project: Project,
    private val rewrites: List<PascalPropertyRewrite>,
) : DialogWrapper(project) {

    private var route: Boolean = true

    init {
        title = PascalBundle.message("generate.route.title")
        setOKButtonText(PascalBundle.message("generate.route.confirm"))
        init()
    }

    /** Whether the caller should add the rewrite edits to its plan. */
    fun shouldRoute(): Boolean = route

    override fun createCenterPanel(): JComponent = panel {
        row {
            checkBox(PascalBundle.message("generate.route.checkbox"))
                .applyToComponent {
                    isSelected = true
                    addActionListener { route = isSelected }
                }
        }
        row {
            cell(
                JBScrollPane(
                    JBTextArea(minOf(rewrites.size + 1, 10), 56).apply {
                        isEditable = false
                        text = rewrites.joinToString("\n") { it.describe() }
                        caretPosition = 0
                    },
                ),
            ).align(AlignX.FILL)
        }
        row {
            // Named, not hidden in a tooltip: it is the one consequence a reader cannot see from the diff.
            comment(PascalBundle.message("generate.route.warning"))
        }
    }
}
