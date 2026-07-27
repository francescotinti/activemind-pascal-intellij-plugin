package com.activemind.intellij.pascal.toolchain

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.editor.PascalEditorFont
import com.activemind.intellij.pascal.editor.PascalEditorFontSettings
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindSelected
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

    private val fontSettings = PascalEditorFontSettings.getInstance()

    private var executablePath: String = settings.fpcExecutablePath
    private var sourceDirectory: String = settings.fpcSourceDirectory
    private var mode: PascalMode = settings.mode
    private var useFixedFont: Boolean = fontSettings.useFixedFont
    private var fontFamily: String = fontSettings.fontFamily

    /**
     * The field itself, because "Test toolchain" must test what the user is looking at.
     *
     * A bound property is only written back when the panel is applied, so probing `executablePath`
     * reports on the last *saved* path — the empty string on a fresh install, which is precisely when
     * someone presses this button.
     */
    private var executableField: TextFieldWithBrowseButton? = null

    override fun createPanel() = panel {
        row(PascalBundle.message("settings.toolchain.executable")) {
            textFieldWithBrowseButton(
                FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                    .withTitle(PascalBundle.message("settings.toolchain.executable")),
            ).bindText(::executablePath).align(AlignX.FILL)
                .applyToComponent { executableField = this }
        }
        row(PascalBundle.message("settings.toolchain.mode")) {
            comboBox(PascalMode.entries.toList()).bindItem(
                { mode },
                { mode = it ?: PascalMode.OBJFPC },
            )
        }
        row(PascalBundle.message("settings.toolchain.sources")) {
            textFieldWithBrowseButton(
                FileChooserDescriptorFactory.createSingleFolderDescriptor()
                    .withTitle(PascalBundle.message("settings.toolchain.sources")),
            ).bindText(::sourceDirectory).align(AlignX.FILL)
        }.comment(sourcesComment())

        row {
            button(PascalBundle.message("settings.toolchain.test")) { probeInBackground() }
        }
        row { cell(status).align(AlignX.FILL) }

        // The platform has no per-language font, so this is the plugin's own override rather than an
        // editor setting; it lives here so everything Pascal-specific is on one page.
        group(PascalBundle.message("settings.editor.group")) {
            row {
                checkBox(PascalBundle.message("settings.editor.useFixedFont"))
                    .bindSelected(::useFixedFont)
            }
            row(PascalBundle.message("settings.editor.fontFamily")) {
                textField().bindText(::fontFamily).align(AlignX.FILL)
            }.comment(
                PascalBundle.message(
                    "settings.editor.fontComment",
                    PascalEditorFont.PREFERRED.take(3).joinToString(", "),
                )
            )
        }
    }

    /**
     * Tells the user what detection found, so an empty field is informative rather than mysterious.
     *
     * Computed once when the panel is built: this reads the filesystem, and doing it on every repaint
     * would put I/O on the EDT for a line of explanatory text.
     */
    private fun sourcesComment(): String {
        val detected = com.activemind.intellij.pascal.project.PascalLibraryRoots
            .getInstance(project)
            .sourceDirectory()
        val state = if (detected != null) {
            PascalBundle.message("settings.toolchain.sources.detected", detected.toString())
        } else {
            PascalBundle.message("settings.toolchain.sources.missing")
        }
        return PascalBundle.message("settings.toolchain.sources.comment") + " " + state
    }

    override fun apply() {
        super.apply()
        settings.fpcExecutablePath = executablePath
        settings.fpcSourceDirectory = sourceDirectory
        settings.mode = mode
        // The sources decide what is indexed, so a change to them has to reach the platform now rather
        // than at the next project open.
        com.activemind.intellij.pascal.project.PascalLibraryRoots.getInstance(project).refresh()
        fontSettings.useFixedFont = useFixedFont
        fontSettings.fontFamily = fontFamily.trim()
    }

    override fun reset() {
        executablePath = settings.fpcExecutablePath
        sourceDirectory = settings.fpcSourceDirectory
        mode = settings.mode
        useFixedFont = fontSettings.useFixedFont
        fontFamily = fontSettings.fontFamily
        super.reset()
    }

    /**
     * Probes the compiler off the EDT.
     *
     * Three external processes with timeouts: doing this on the EDT would freeze the settings dialog, and
     * since the 2026.1 cycle waiting on a process there also logs an error (§0-bis point 3).
     */
    private fun probeInBackground() {
        val candidate = candidatePath()
        if (candidate.isEmpty()) {
            status.text = statusForCandidate()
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

    /** What the button will probe: the field's own text, falling back to the bound value in tests. */
    internal fun candidatePath(): String = (executableField?.text ?: executablePath).trim()

    /**
     * The status line for a candidate that cannot even be probed.
     *
     * An empty path is not a broken compiler. Saying so with an empty reason produced a message that
     * trailed off after the colon and told the user nothing about what to do.
     */
    internal fun statusForCandidate(): String =
        if (candidatePath().isEmpty()) {
            PascalBundle.message("settings.toolchain.noPath")
        } else {
            PascalBundle.message("settings.toolchain.invalid", "")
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
