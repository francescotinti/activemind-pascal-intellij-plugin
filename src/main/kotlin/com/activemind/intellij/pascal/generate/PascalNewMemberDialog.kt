package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.types.PascalVisibility
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent
import javax.swing.event.DocumentEvent
import javax.swing.event.DocumentListener

/**
 * Name and type for a new member, with the generated Pascal shown before it is written.
 *
 * The preview is the point, not decoration. For a property the user types `Importo` and four
 * declarations appear in three different sections plus two bodies — a derivation that is obvious once
 * seen and needs a paragraph to explain otherwise. Showing it is cheaper than documenting it, and it is
 * the same reasoning that put a plan summary in `LazarusImportDialog`.
 *
 * Gating follows the only mechanism this repo uses: `isOKActionEnabled` recomputed on every keystroke.
 * There is no `doValidate` anywhere in the plugin to imitate.
 */
internal class PascalNewMemberDialog(
    project: Project,
    private val className: String,
    private val kind: PascalNewMemberKind,
) : DialogWrapper(project) {

    private var memberName: String = ""
    private var typeText: String = ""
    private var visibility: PascalVisibility = PascalVisibility.PRIVATE

    private val preview = JBTextArea(7, 56).apply {
        isEditable = false
        lineWrap = false
    }

    init {
        title = when (kind) {
            PascalNewMemberKind.FIELD -> PascalBundle.message("generate.member.field.dialogTitle", className)
            PascalNewMemberKind.PROPERTY_WITH_ACCESSORS ->
                PascalBundle.message("generate.member.property.dialogTitle", className)
        }
        setOKButtonText(PascalBundle.message("generate.member.confirm"))
        init()
        refresh()
    }

    /** The request as it stands. Recomputed, never cached, like `LazarusImportDialog.plan()`. */
    fun request(): PascalNewMemberRequest =
        PascalNewMemberRequest(memberName.trim(), typeText.trim(), visibility)

    override fun createCenterPanel(): JComponent = panel {
        row(PascalBundle.message("generate.member.name")) {
            textField()
                .align(AlignX.FILL)
                .applyToComponent { onEveryKeystroke { memberName = text } }
        }
        row(PascalBundle.message("generate.member.type")) {
            textField()
                .align(AlignX.FILL)
                .applyToComponent { onEveryKeystroke { typeText = text } }
        }
        if (kind == PascalNewMemberKind.FIELD) {
            row(PascalBundle.message("generate.member.visibility")) {
                comboBox(VISIBILITIES.map { it.second })
                    .align(AlignX.FILL)
                    .applyToComponent {
                        addActionListener {
                            visibility = VISIBILITIES[selectedIndex].first
                            refresh()
                        }
                    }
            }
        }
        row {
            cell(preview).align(AlignX.FILL)
        }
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
        val name = memberName.trim()
        val type = typeText.trim()
        val ready = PascalIdentifiers.isValidIdentifier(name) && type.isNotEmpty()

        preview.text = if (!ready) {
            PascalBundle.message("generate.member.previewPending")
        } else {
            when (kind) {
                PascalNewMemberKind.FIELD ->
                    "${keywordFor(visibility)}\n${PascalAccessorText.fieldDecl(name, type)}"

                PascalNewMemberKind.PROPERTY_WITH_ACCESSORS -> listOf(
                    "private",
                    PascalAccessorText.fieldDecl("F$name", type),
                    "protected",
                    PascalAccessorText.getterDecl(name, type),
                    PascalAccessorText.setterDecl(name, type),
                    "public",
                    PascalAccessorText.propertyDecl(name, type),
                ).joinToString("\n")
            }
        }
        preview.caretPosition = 0
        isOKActionEnabled = ready
    }

    private fun keywordFor(value: PascalVisibility): String =
        VISIBILITIES.firstOrNull { it.first == value }?.second ?: "private"

    private companion object {
        /** Only the three a generator should offer: `published` and `automated` are RTTI concerns. */
        val VISIBILITIES = listOf(
            PascalVisibility.PRIVATE to "private",
            PascalVisibility.PROTECTED to "protected",
            PascalVisibility.PUBLIC to "public",
        )
    }
}
