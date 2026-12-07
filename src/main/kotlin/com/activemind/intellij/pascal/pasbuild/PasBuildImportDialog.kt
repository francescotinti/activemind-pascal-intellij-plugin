package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.DocumentAdapter
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.components.JBLabel
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.components.JBTextField
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent
import javax.swing.event.DocumentEvent

/** One PasBuild root file and the reactor read from it. */
data class PasBuildCandidate(val file: VirtualFile, val reactor: PasBuildReactor)

/**
 * Choose the project file and the profiles, and see what the import will do before it does it.
 *
 * The dialog decides nothing: [planFor] is the caller's function from a candidate and a list of profiles
 * to a plan, the same one the action applies, so what is shown is what happens.
 */
class PasBuildImportDialog(
    project: Project,
    private val candidates: List<PasBuildCandidate>,
    initialProfiles: List<String>,
    /** Whether a `pasbuild` executable was found: without one the tool cannot be asked, and that is said. */
    private val canAskPasBuild: Boolean,
    private val planFor: (PasBuildCandidate, List<String>) -> PasBuildImportPlan,
) : DialogWrapper(project) {

    private var selected: PasBuildCandidate = candidates.first()

    private val profilesField = JBTextField(initialProfiles.joinToString(","))
    private val declaredProfiles = JBLabel()
    private val askPasBuildBox = JBCheckBox(PascalBundle.message("pasbuild.import.askPasBuild"), canAskPasBuild).apply {
        isEnabled = canAskPasBuild
    }
    private val summary = JBTextArea(16, 84).apply {
        isEditable = false
        lineWrap = false
    }

    init {
        title = PascalBundle.message("pasbuild.import.title")
        setOKButtonText(PascalBundle.message("pasbuild.import.confirm"))
        profilesField.document.addDocumentListener(object : DocumentAdapter() {
            override fun textChanged(event: DocumentEvent) = refresh()
        })
        init()
        refresh()
    }

    val candidate: PasBuildCandidate get() = selected

    /** The plan as it stands — the estimate from the project files. Recomputed on every change, never cached. */
    fun plan(): PasBuildImportPlan = planFor(selected, profiles())

    /** Whether Import should run `pasbuild resolve` first; the dialog says so beside the box. */
    val askPasBuild: Boolean get() = canAskPasBuild && askPasBuildBox.isSelected

    fun profiles(): List<String> =
        profilesField.text.split(',', ' ', ';').map(String::trim).filter(String::isNotEmpty)

    override fun createCenterPanel(): JComponent = panel {
        if (candidates.size > 1) {
            row(PascalBundle.message("pasbuild.import.chooseFile")) {
                comboBox(candidates.map { it.file.path })
                    .align(AlignX.FILL)
                    .applyToComponent {
                        addActionListener {
                            selected = candidates[selectedIndex]
                            refresh()
                        }
                    }
            }
        }
        row(PascalBundle.message("pasbuild.import.profiles")) {
            cell(profilesField).align(AlignX.FILL)
        }
        row("") { cell(declaredProfiles) }
        row {
            cell(askPasBuildBox).comment(
                PascalBundle.message(
                    if (canAskPasBuild) "pasbuild.import.askPasBuild.comment" else "pasbuild.import.askPasBuild.unavailable",
                ),
            )
        }
        row {
            cell(JBScrollPane(summary)).align(AlignX.FILL)
        }
    }

    private fun refresh() {
        val declared = selected.reactor.modules.flatMap { it.project.profiles }.map { it.id }.distinct()
        declaredProfiles.text = PascalBundle.message(
            "pasbuild.import.profiles.comment",
            declared.joinToString().ifEmpty { PascalBundle.message("pasbuild.import.profiles.none") },
        )
        val plan = plan()
        summary.text = if (plan.isEmpty) {
            PascalBundle.message("pasbuild.import.nothingToDo") +
                plan.warnings.joinToString("\n", prefix = if (plan.warnings.isEmpty()) "" else "\n\n")
        } else {
            PasBuildImportSummary.render(plan)
        }
        summary.caretPosition = 0
        isOKActionEnabled = !plan.isEmpty
    }
}
