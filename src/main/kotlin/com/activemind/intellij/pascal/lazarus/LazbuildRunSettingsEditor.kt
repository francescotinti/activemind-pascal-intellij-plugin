package com.activemind.intellij.pascal.lazarus

import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.options.SettingsEditor
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.panel
import javax.swing.JComponent

/**
 * lazbuild run-configuration editor, in UI DSL v2 (§4.3, §24.5).
 *
 * The lazbuild field may be left empty, in which case the one on `PATH` is used — which is why its label
 * says so rather than leaving the reader to discover it.
 */
class LazbuildRunSettingsEditor : SettingsEditor<LazbuildRunConfiguration>() {

    private var lazbuildPath: String = ""
    private var projectFilePath: String = ""
    private var buildMode: String = ""
    private var buildAll: Boolean = false
    private var targetOs: String = ""
    private var targetCpu: String = ""
    private var widgetSet: String = ""
    private var extraArguments: String = ""

    override fun resetEditorFrom(configuration: LazbuildRunConfiguration) {
        lazbuildPath = configuration.lazbuildPath
        projectFilePath = configuration.projectFilePath
        buildMode = configuration.buildMode
        buildAll = configuration.buildAll
        targetOs = configuration.targetOs
        targetCpu = configuration.targetCpu
        widgetSet = configuration.widgetSet
        extraArguments = configuration.extraArguments
        panel.reset()
    }

    override fun applyEditorTo(configuration: LazbuildRunConfiguration) {
        panel.apply()
        configuration.lazbuildPath = lazbuildPath.trim()
        configuration.projectFilePath = projectFilePath.trim()
        configuration.buildMode = buildMode.trim()
        configuration.buildAll = buildAll
        configuration.targetOs = targetOs.trim()
        configuration.targetCpu = targetCpu.trim()
        configuration.widgetSet = widgetSet.trim()
        configuration.extraArguments = extraArguments
    }

    private val panel by lazy {
        panel {
            row("Lazarus project (.lpi):") {
                textFieldWithBrowseButton(
                    FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                        .withTitle("Select Lazarus Project File"),
                ).bindText(::projectFilePath).align(AlignX.FILL)
            }
            row("lazbuild executable:") {
                textFieldWithBrowseButton(
                    FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                        .withTitle("Select lazbuild Executable"),
                ).bindText(::lazbuildPath).align(AlignX.FILL)
            }.comment("Leave empty to use the lazbuild found on PATH.")
            row("Build mode:") { textField().bindText(::buildMode).align(AlignX.FILL) }
            row("Target OS:") { textField().bindText(::targetOs) }
            row("Target CPU:") { textField().bindText(::targetCpu) }
            row("Widget set:") { textField().bindText(::widgetSet) }
            row("Extra arguments:") { textField().bindText(::extraArguments).align(AlignX.FILL) }
            row { checkBox("Rebuild everything (-B)").bindSelected(::buildAll) }
        }
    }

    override fun createEditor(): JComponent = panel
}
