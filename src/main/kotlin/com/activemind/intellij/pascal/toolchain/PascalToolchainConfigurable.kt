package com.activemind.intellij.pascal.toolchain

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import java.nio.file.Path
import javax.swing.JLabel

/**
 * Settings | Tools | Free Pascal (CLAUDE.md §15.4).
 *
 * UI DSL v2 throughout, as §4.3 and §24.5 require. "Test toolchain" runs the compiler, so it runs in a
 * background task with a progress indicator and reports through a label rather than a modal dialog:
 * §15.4 asks for non-modal messages and asynchronous validation for external processes.
 */
class PascalToolchainConfigurable(private val project: Project) :
    BoundConfigurable(PascalBundle.message("settings.toolchain.title")) {

    private val settings = PascalToolchainSettings.getInstance(project)
    private val status = JLabel(" ")

    private var executablePath: String = settings.fpcExecutablePath
    private var mode: PascalMode = settings.mode

    override fun createPanel() = panel {
        row(PascalBundle.message("settings.toolchain.executable")) {
            textFieldWithBrowseButton(
                FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                    .withTitle(PascalBundle.message("settings.toolchain.executable")),
            ).bindText(::executablePath).align(AlignX.FILL)
        }
        row(PascalBundle.message("settings.toolchain.mode")) {
            comboBox(PascalMode.entries.toList()).bindItem(
                { mode },
                { mode = it ?: PascalMode.OBJFPC },
            )
        }
        row {
            button(PascalBundle.message("settings.toolchain.test")) { probeInBackground() }
        }
        row { cell(status).align(AlignX.FILL) }
    }

    override fun apply() {
        super.apply()
        settings.fpcExecutablePath = executablePath
        settings.mode = mode
    }

    override fun reset() {
        executablePath = settings.fpcExecutablePath
        mode = settings.mode
        super.reset()
    }

    /**
     * Probes the compiler off the EDT.
     *
     * Three external processes with timeouts: doing this on the EDT would freeze the settings dialog, and
     * since the 2026.1 cycle waiting on a process there also logs an error (§0-bis point 3).
     */
    private fun probeInBackground() {
        val candidate = executablePath.trim()
        if (candidate.isEmpty()) {
            status.text = PascalBundle.message("settings.toolchain.invalid", "")
            return
        }
        object : Task.Backgroundable(project, PascalBundle.message("settings.toolchain.test"), true) {
            private var result: PascalToolchainProbe? = null

            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                result = PascalToolchainDetector.probe(Path.of(candidate))
            }

            override fun onSuccess() {
                status.text = describe(result)
            }
        }.queue()
    }

    private fun describe(result: PascalToolchainProbe?): String = when (result) {
        is PascalToolchainProbe.Valid ->
            if (result.isSupported) {
                PascalBundle.message("settings.toolchain.detected", result.version, result.cpu, result.os)
            } else {
                PascalBundle.message(
                    "settings.toolchain.unsupported",
                    result.version,
                    PascalToolchainProbe.MINIMUM_VERSION,
                )
            }

        is PascalToolchainProbe.Invalid ->
            PascalBundle.message("settings.toolchain.invalid", result.reason)

        null -> " "
    }
}
