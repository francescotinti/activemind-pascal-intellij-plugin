package com.activemind.intellij.pascal.run

import com.intellij.execution.configurations.RunConfiguration
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent

/**
 * Run-configuration editor, in UI DSL v2 as §4.3 and §24.5 require.
 *
 * Fields are bound through the DSL rather than copied by hand in `resetEditorFrom`/`applyEditorTo`, so a
 * field cannot be added to the model and silently forgotten in one direction.
 */
class PascalRunSettingsEditor : SettingsEditor<PascalRunConfiguration>() {

    private var mainSource: String = ""
    private var programArguments: String = ""
    private var workingDirectory: String = ""
    private var buildBeforeRun: Boolean = true
    private var buildWithPasBuild: Boolean = false
    private var pasBuildDebugProfile: String = ""

    override fun resetEditorFrom(configuration: PascalRunConfiguration) {
        mainSource = configuration.mainSourcePath
        programArguments = configuration.programArguments
        workingDirectory = configuration.workingDirectory
        buildBeforeRun = configuration.buildBeforeRun
        buildWithPasBuild = configuration.buildWithPasBuild
        pasBuildDebugProfile = configuration.pasBuildDebugProfile
        panel.reset()
    }

    override fun applyEditorTo(configuration: PascalRunConfiguration) {
        panel.apply()
        configuration.mainSourcePath = mainSource.trim()
        configuration.programArguments = programArguments
        configuration.workingDirectory = workingDirectory
        configuration.buildBeforeRun = buildBeforeRun
        configuration.buildWithPasBuild = buildWithPasBuild
        configuration.pasBuildDebugProfile = pasBuildDebugProfile.trim()
    }

    /**
     * Built once and kept, so [resetEditorFrom] and [applyEditorTo] can drive the DSL's own binding
     * instead of copying each field by hand in both directions — where one direction always ends up
     * forgotten.
     *
     * The browse button comes from the DSL rather than a hand-made `TextFieldWithBrowseButton`: the
     * listener-based API for the latter is deprecated, and §0.6 rules deprecated APIs out.
     */
    private val panel by lazy {
        panel {
            row("Main source:") {
                textFieldWithBrowseButton(
                    FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                        .withTitle("Select Main Program Source"),
                ).bindText(::mainSource).align(AlignX.FILL)
            }
            row("Program arguments:") { textField().bindText(::programArguments).align(AlignX.FILL) }
            row("Working directory:") { textField().bindText(::workingDirectory).align(AlignX.FILL) }
            row { checkBox("Build before run").bindSelected(::buildBeforeRun) }
            row { checkBox("Build with PasBuild (the imported project.xml) instead of calling fpc").bindSelected(::buildWithPasBuild) }
            row("PasBuild profile for Debug:") { textField().bindText(::pasBuildDebugProfile) }
                .comment("Added to the imported profiles when debugging; it must pass -g to the compiler.")
        }
    }

    override fun createEditor(): JComponent = panel
}
