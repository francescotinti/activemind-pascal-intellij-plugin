package com.activemind.intellij.pascal.toolchain

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.pasbuild.PasBuildExecutable
import com.activemind.intellij.pascal.pasbuild.PasBuildProbe
import com.activemind.intellij.pascal.pasbuild.PasBuildProbeResult
import com.activemind.intellij.pascal.pasbuild.PasBuildSettings
import com.activemind.intellij.pascal.editor.PascalEditorFont
import com.activemind.intellij.pascal.editor.PascalEditorFontSettings
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.ui.TextFieldWithBrowseButton
import com.intellij.openapi.options.BoundConfigurable
import com.intellij.openapi.progress.ProgressIndicator
import com.intellij.openapi.progress.Task
import com.intellij.openapi.project.Project
import com.activemind.intellij.pascal.directives.PascalPredefinedSymbols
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
    private val pasbuildStatus = JLabel(" ")
    private val blaiseStatus = JLabel(" ")

    /** Like [executableField]: the button tests the Blaise path in front of the user. */
    private var blaiseField: TextFieldWithBrowseButton? = null

    /** Like [executableField]: the button tests the PasBuild path in front of the user. */
    private var pasbuildField: TextFieldWithBrowseButton? = null

    private val fontSettings = PascalEditorFontSettings.getInstance()

    private var executablePath: String = settings.fpcExecutablePath
    private var sourceDirectory: String = settings.fpcSourceDirectory
    internal var compilerKind: PascalCompilerKind = settings.compilerKind
    internal var blaisePath: String = settings.state.blaiseExecutablePath
    internal var gdbPath: String = settings.gdbExecutablePath
    private val pasbuildSettings = PasBuildSettings.getInstance(project)
    internal var pasbuildPath: String = pasbuildSettings.state.pasbuildExecutablePath
    private var mode: PascalMode = settings.mode
    internal var defines: String = settings.state.defines.joinToString(" ")
    internal var targetOs: String = settings.state.targetOs
    internal var targetCpu: String = settings.state.targetCpu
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
        row(PascalBundle.message("settings.toolchain.compiler")) {
            comboBox(PascalCompilerKind.entries.toList()).bindItem(
                { compilerKind },
                { compilerKind = it ?: PascalCompilerKind.FPC },
            )
        }.comment(PascalBundle.message("settings.toolchain.compiler.comment"))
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
        row(PascalBundle.message("settings.toolchain.blaise")) {
            textFieldWithBrowseButton(
                FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                    .withTitle(PascalBundle.message("settings.toolchain.blaise")),
            ).bindText(::blaisePath).align(AlignX.FILL)
                .applyToComponent { blaiseField = this }
        }.comment(PascalBundle.message("settings.toolchain.blaise.comment"))
        row(PascalBundle.message("settings.toolchain.gdb")) {
            textFieldWithBrowseButton(
                FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                    .withTitle(PascalBundle.message("settings.toolchain.gdb")),
            ).bindText(::gdbPath).align(AlignX.FILL)
        }.comment(gdbComment())
        row(PascalBundle.message("settings.toolchain.pasbuild")) {
            textFieldWithBrowseButton(
                FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                    .withTitle(PascalBundle.message("settings.toolchain.pasbuild")),
            ).bindText(::pasbuildPath).align(AlignX.FILL)
                .applyToComponent { pasbuildField = this }
        }.comment(pasbuildComment())

        // The target and the defines decide which RTL directories are indexed and which `{$IFDEF}` branches
        // are live — in the editor and, from 1.28.0, in the indices. An empty target means the host, shown
        // as its own item ("Host (linux)") rather than through a renderer: both `SimpleListCellRenderer.create`
        // factories are scheduled for removal, and the verifier says so.
        val hostOs = PascalBundle.message("settings.toolchain.target.host", PascalLibrarySources.hostOs())
        row(PascalBundle.message("settings.toolchain.targetOs")) {
            comboBox(listOf(hostOs) + PascalPredefinedSymbols.OPERATING_SYSTEMS)
                .bindItem({ targetOs.ifEmpty { hostOs } }, { targetOs = if (it == null || it == hostOs) "" else it })
        }
        val hostCpu = PascalBundle.message("settings.toolchain.target.host", PascalLibrarySources.hostCpu())
        row(PascalBundle.message("settings.toolchain.targetCpu")) {
            comboBox(listOf(hostCpu) + PascalPredefinedSymbols.CPUS)
                .bindItem({ targetCpu.ifEmpty { hostCpu } }, { targetCpu = if (it == null || it == hostCpu) "" else it })
        }
        row(PascalBundle.message("settings.toolchain.defines")) {
            textField().bindText(::defines).align(AlignX.FILL)
        }.comment(PascalBundle.message("settings.toolchain.defines.comment"))

        row {
            button(PascalBundle.message("settings.toolchain.test")) { probeInBackground() }
        }
        row { cell(status).align(AlignX.FILL) }
        row { cell(blaiseStatus).align(AlignX.FILL) }
        row { cell(pasbuildStatus).align(AlignX.FILL) }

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

    /** Same idea for gdb: an empty field says what "empty" will resolve to. Computed once, it reads PATH. */
    private fun gdbComment(): String {
        val detected = PascalExecutables.findOnPath("gdb")
        val state = if (detected != null) {
            PascalBundle.message("settings.toolchain.gdb.detected", detected.toString())
        } else {
            PascalBundle.message("settings.toolchain.gdb.missing")
        }
        return PascalBundle.message("settings.toolchain.gdb.comment", state)
    }

    /** PasBuild is optional (ADR-0004): the comment says what an empty field resolves to, not that it is missing. */
    private fun pasbuildComment(): String {
        val detected = PascalExecutables.findOnPath(PasBuildExecutable.NAME)
        val state = if (detected != null) {
            PascalBundle.message("settings.toolchain.gdb.detected", detected.toString())
        } else {
            PascalBundle.message("settings.toolchain.pasbuild.missing")
        }
        return PascalBundle.message("settings.toolchain.pasbuild.comment", state)
    }

    override fun apply() {
        super.apply()
        val state = settings.state
        val configurationChanged = settings.mode != mode ||
            state.targetOs != targetOs.trim() || state.targetCpu != targetCpu.trim() ||
            state.defines != parseDefines(defines) ||
            // Another compiler defines other symbols and imports other units (ADR-0004, 0-bis 14).
            settings.compilerKind != compilerKind
        settings.compilerKind = compilerKind
        state.blaiseExecutablePath = blaisePath.trim()
        settings.fpcExecutablePath = executablePath
        settings.fpcSourceDirectory = sourceDirectory
        settings.gdbExecutablePath = gdbPath
        pasbuildSettings.state.pasbuildExecutablePath = pasbuildPath.trim()
        settings.mode = mode
        state.targetOs = targetOs.trim()
        state.targetCpu = targetCpu.trim()
        state.defines = parseDefines(defines)
        // The sources and the target decide what is indexed, so a change to them has to reach the platform
        // now rather than at the next project open.
        com.activemind.intellij.pascal.project.PascalLibraryRoots.getInstance(project).refresh()
        if (configurationChanged) {
            com.activemind.intellij.pascal.project.PascalDefinesSettings.getInstance(project).configurationChanged()
        }
        fontSettings.useFixedFont = useFixedFont
        fontSettings.fontFamily = fontFamily.trim()
    }

    override fun reset() {
        executablePath = settings.fpcExecutablePath
        sourceDirectory = settings.fpcSourceDirectory
        compilerKind = settings.compilerKind
        blaisePath = settings.state.blaiseExecutablePath
        gdbPath = settings.gdbExecutablePath
        pasbuildPath = pasbuildSettings.state.pasbuildExecutablePath
        mode = settings.mode
        defines = settings.state.defines.joinToString(" ")
        targetOs = settings.state.targetOs
        targetCpu = settings.state.targetCpu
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
        if (candidate.isEmpty()) status.text = statusForCandidate()
        val pasbuildCandidate = pasbuildCandidatePath()
        val blaiseCandidate = blaiseCandidatePath()

        object : Task.Backgroundable(project, PascalBundle.message("settings.toolchain.test"), true) {
            private var result: PascalToolchainProbe? = null
            private var pasbuild: PasBuildProbeResult? = null
            private var blaise: BlaiseProbeResult? = null

            override fun run(indicator: ProgressIndicator) {
                indicator.isIndeterminate = true
                if (candidate.isNotEmpty()) result = PascalToolchainDetector.probe(Path.of(candidate))
                // Optional (ADR-0004): no PasBuild anywhere is not something to report on this button.
                pasbuild = pasbuildToProbe(pasbuildCandidate)?.let(PasBuildProbe::probe)
                // Only a path somebody typed: Blaise is not looked for on the machine.
                blaise = blaiseCandidate.takeIf { it.isNotEmpty() }
                    ?.let { runCatching { Path.of(it) }.getOrNull() }
                    ?.let(BlaiseProbe::probe)
            }

            override fun onSuccess() {
                if (candidate.isNotEmpty()) status.text = describe(result)
                pasbuildStatus.text = pasbuild?.let(PasBuildProbe::describe) ?: " "
                blaiseStatus.text = blaise?.let(BlaiseProbe::describe) ?: " "
            }
        }.queue()
    }

    /** What the button will probe for Blaise: the field's own text, like [candidatePath]. */
    internal fun blaiseCandidatePath(): String = (blaiseField?.text ?: blaisePath).trim()

    /** What the button will probe for PasBuild: the field's own text, like [candidatePath]. */
    internal fun pasbuildCandidatePath(): String = (pasbuildField?.text ?: pasbuildPath).trim()

    /**
     * A typed path is probed as typed — so that a wrong one is *said* to be wrong — and an empty field
     * means whatever is on the PATH, or nothing to probe.
     */
    internal fun pasbuildToProbe(candidate: String): Path? =
        if (candidate.isEmpty()) {
            PascalExecutables.findOnPath(PasBuildExecutable.NAME)
        } else {
            runCatching { Path.of(candidate) }.getOrNull()
        }

    /** `DEBUG, USE_X FOO` — spaces, commas and semicolons all separate, because users write all three. */
    internal fun parseDefines(text: String): MutableList<String> =
        text.split(Regex("[\\s,;]+")).map(String::trim).filter(String::isNotEmpty).distinct().toMutableList()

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
