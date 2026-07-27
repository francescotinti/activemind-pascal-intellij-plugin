package com.activemind.intellij.pascal.lazarus

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.DialogWrapper
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.ui.components.JBScrollPane
import com.intellij.ui.components.JBTextArea
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.panel
import java.io.File
import javax.swing.JComponent

/** One readable Lazarus project file. */
data class LazarusCandidate(val file: VirtualFile, val project: LazarusProject)

/**
 * Choose what to import, and see what it will do first (CLAUDE.md §16.6, §24.5).
 *
 * One dialog rather than a sequence of prompts, because the choices interact: the build modes on offer
 * depend on the project file, and what the import would change depends on both. Showing the plan in the
 * same window is what makes §16.6's "never destructive" checkable by the person clicking Import instead
 * of merely promised by the implementation.
 */
class LazarusImportDialog(
    private val project: Project,
    private val candidates: List<LazarusCandidate>,
) : DialogWrapper(project) {

    private var selected: LazarusCandidate = candidates.first()
    private var buildMode: String = defaultModeOf(selected)

    private val summary = JBTextArea(14, 76).apply {
        isEditable = false
        lineWrap = false
    }

    private lateinit var modeComboBox: javax.swing.JComboBox<String>

    init {
        title = PascalBundle.message("lazarus.import.title")
        setOKButtonText(PascalBundle.message("lazarus.import.confirm"))
        init()
        refresh()
    }

    /** The plan as it stands, for the caller to apply. Recomputed on every change, never cached. */
    fun plan(): LazarusImportPlan = LazarusImport.plan(
        project = selected.project,
        baseDirectory = File(selected.file.parent.path),
        current = PascalToolchainSettings.getInstance(project).state,
        buildMode = buildMode.takeIf { it.isNotEmpty() },
    )

    override fun createCenterPanel(): JComponent = panel {
        if (candidates.size > 1) {
            row(PascalBundle.message("lazarus.import.chooseFile")) {
                comboBox(candidates.map { it.file.path })
                    .align(AlignX.FILL)
                    .applyToComponent {
                        addActionListener {
                            selected = candidates[selectedIndex]
                            repopulateModes()
                            refresh()
                        }
                    }
            }
        }
        row(PascalBundle.message("lazarus.import.chooseBuildMode")) {
            modeComboBox = comboBox(modeNamesOf(selected))
                .align(AlignX.FILL)
                .applyToComponent {
                    addActionListener {
                        buildMode = selectedItem as? String ?: ""
                        refresh()
                    }
                }
                .component
        }
        row {
            cell(JBScrollPane(summary)).align(AlignX.FILL)
        }
    }

    private fun repopulateModes() {
        modeComboBox.removeAllItems()
        modeNamesOf(selected).forEach(modeComboBox::addItem)
        buildMode = defaultModeOf(selected)
        modeComboBox.selectedItem = buildMode
    }

    private fun refresh() {
        val plan = plan()
        summary.text = if (plan.isEmpty) {
            PascalBundle.message("lazarus.import.nothingToDo") +
                plan.warnings.joinToString("\n", prefix = if (plan.warnings.isEmpty()) "" else "\n\n")
        } else {
            LazarusImportSummary.render(plan)
        }
        summary.caretPosition = 0
        isOKActionEnabled = !plan.isEmpty
    }

    private fun modeNamesOf(candidate: LazarusCandidate): List<String> =
        candidate.project.buildModes.map { it.name }.ifEmpty { listOf("") }

    private fun defaultModeOf(candidate: LazarusCandidate): String =
        candidate.project.defaultBuildMode?.name.orEmpty()
}
