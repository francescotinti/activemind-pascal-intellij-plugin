package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * Name the new class, and the unit it will live in.
 *
 * The unit name follows the class name while the user has not overridden it — `TFatturaPro` suggests
 * `UFatturaPro`, the convention in the code this was designed against. Once typed into, it stops
 * following: a field that keeps overwriting what was typed is worse than no suggestion.
 */
internal class PascalNewClassDialog(
    project: Project,
    private val parentName: String,
) : DialogWrapper(project) {

    private var className: String = ""
    private val suggestion = PascalUnitNameSuggestion()

    private lateinit var unitField: JBTextField
    private val status = JBLabel(" ")

    init {
        title = PascalBundle.message("generate.newClass.dialogTitle", parentName)
        setOKButtonText(PascalBundle.message("generate.newClass.confirm"))
        init()
        refresh()
    }

    fun request(): PascalNewClassRequest =
        PascalNewClassRequest(className.trim(), suggestion.unitName.trim())

    override fun createCenterPanel(): JComponent = panel {
        row(PascalBundle.message("generate.newClass.className")) {
            textField()
                .align(AlignX.FILL)
                .applyToComponent {
                    onEveryKeystroke {
                        className = text
                        // `applying` is what keeps setText's own remove/insert events from being read
                        // as the user taking the field over — see PascalUnitNameSuggestion.
                        suggestion.classNameChanged(className)?.let { suggested ->
                            if (unitField.text != suggested) {
                                suggestion.applying { unitField.text = suggested }
                            }
                        }
                    }
                }
        }
        row(PascalBundle.message("generate.newClass.unitName")) {
            unitField = textField()
                .align(AlignX.FILL)
                .applyToComponent {
                    onEveryKeystroke { suggestion.unitNameChanged(text) }
                }
                .component
        }
        row { cell(status).align(AlignX.FILL) }
    }

    private fun JBTextField.onEveryKeystroke(apply: () -> Unit) {
        document.addDocumentListener(object : DocumentListener {
            override fun insertUpdate(event: DocumentEvent) = changed()
            override fun removeUpdate(event: DocumentEvent) = changed()
            override fun changedUpdate(event: DocumentEvent) = changed()
            private fun changed() {
                apply()
                refresh()
            }
        })
    }

    private fun refresh() {
        val name = className.trim()
        val unit = suggestion.unitName.trim()
        val ready = PascalIdentifiers.isValidIdentifier(name) && PascalIdentifiers.isValidIdentifier(unit)

        status.text = if (ready) {
            PascalBundle.message("generate.newClass.preview", unit, name, parentName)
        } else {
            PascalBundle.message("generate.newClass.previewPending")
        }
        isOKActionEnabled = ready
    }
}
