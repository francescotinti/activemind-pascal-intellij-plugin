package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent

/** PasBuild run-configuration editor, in UI DSL v2 (§4.3). */
class PasBuildRunSettingsEditor : SettingsEditor<PasBuildRunConfiguration>() {

    private var projectFilePath: String = ""
    private var goals: String = ""
    private var profiles: String = ""
    private var moduleName: String = ""
    private var pasbuildPath: String = ""
    private var offline: Boolean = false
    private var verbose: Boolean = false
    private var extraArguments: String = ""

    override fun resetEditorFrom(configuration: PasBuildRunConfiguration) {
        projectFilePath = configuration.projectFilePath
        goals = configuration.goals
        profiles = configuration.profiles
        moduleName = configuration.moduleName
        pasbuildPath = configuration.pasbuildPath
        offline = configuration.offline
        verbose = configuration.verbose
        extraArguments = configuration.extraArguments
        panel.reset()
    }

    override fun applyEditorTo(configuration: PasBuildRunConfiguration) {
        panel.apply()
        configuration.projectFilePath = projectFilePath.trim()
        configuration.goals = goals.trim()
        configuration.profiles = profiles.trim()
        configuration.moduleName = moduleName.trim()
        configuration.pasbuildPath = pasbuildPath.trim()
        configuration.offline = offline
        configuration.verbose = verbose
        configuration.extraArguments = extraArguments
    }

    private val panel by lazy {
        panel {
            row(PascalBundle.message("pasbuild.editor.projectFile")) {
                textFieldWithBrowseButton(
                    FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                        .withTitle(PascalBundle.message("pasbuild.editor.projectFile.title")),
                ).bindText(::projectFilePath).align(AlignX.FILL)
            }
            row(PascalBundle.message("pasbuild.editor.goals")) {
                textField().bindText(::goals).align(AlignX.FILL)
            }.comment(PasBuildCommandLineBuilder.GOALS.joinToString())
            row(PascalBundle.message("pasbuild.editor.profiles")) { textField().bindText(::profiles).align(AlignX.FILL) }
            row(PascalBundle.message("pasbuild.editor.module")) { textField().bindText(::moduleName).align(AlignX.FILL) }
            row(PascalBundle.message("pasbuild.editor.executable")) {
                textFieldWithBrowseButton(
                    FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                        .withTitle(PascalBundle.message("pasbuild.editor.executable.title")),
                ).bindText(::pasbuildPath).align(AlignX.FILL)
            }.comment(PascalBundle.message("pasbuild.editor.executable.comment"))
            row(PascalBundle.message("pasbuild.editor.extraArguments")) {
                textField().bindText(::extraArguments).align(AlignX.FILL)
            }
            row { checkBox(PascalBundle.message("pasbuild.editor.verbose")).bindSelected(::verbose) }
            row { checkBox(PascalBundle.message("pasbuild.editor.offline")).bindSelected(::offline) }
        }
    }

    override fun createEditor(): JComponent = panel
}
