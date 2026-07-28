package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalIcons
import com.activemind.intellij.pascal.toolchain.PascalExecutables
import com.activemind.intellij.pascal.run.PascalRunConfiguration
import com.activemind.intellij.pascal.run.PascalRunConfigurationType
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.RunManager
import com.intellij.ide.wizard.AbstractNewProjectWizardStep
import com.intellij.ide.wizard.NewProjectWizardStep
import com.intellij.ide.wizard.language.LanguageGeneratorNewProjectWizard
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Panel
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import java.nio.file.Path
import javax.swing.Icon

private val LOG = logger<PascalNewProjectWizard>()

/**
 * File | New | Project | Object Pascal (CLAUDE.md §15.2, §15.6).
 *
 * A Free Pascal build needs three directories agreed with each other — sources, compiled units,
 * executable. Setting them one at a time in a settings dialog, after the fact, is how they end up
 * inconsistent; the wizard creates them together and writes them into the project's configuration in
 * the same step.
 */
class PascalNewProjectWizard : LanguageGeneratorNewProjectWizard {

    override val name: String = "Object Pascal"

    override val icon: Icon = PascalIcons.FILE

    override fun createStep(parent: NewProjectWizardStep): NewProjectWizardStep = Step(parent)

    private class Step(parent: NewProjectWizardStep) : AbstractNewProjectWizardStep(parent) {

        private val sourceDirectoryProperty = propertyGraph.property("src")
        private val unitOutputProperty = propertyGraph.property("out/units")
        private val executableOutputProperty = propertyGraph.property("out/bin")
        private val createMainProgramProperty = propertyGraph.property(true)

        override fun setupUI(builder: Panel) {
            with(builder) {
                row(PascalBundle.message("wizard.sourceDirectory")) {
                    textField().bindText(sourceDirectoryProperty).align(AlignX.FILL)
                }
                row(PascalBundle.message("wizard.unitOutput")) {
                    textField().bindText(unitOutputProperty).align(AlignX.FILL)
                }
                row(PascalBundle.message("wizard.executableOutput")) {
                    textField().bindText(executableOutputProperty).align(AlignX.FILL)
                }
                row {
                    checkBox(PascalBundle.message("wizard.createMainProgram"))
                        .bindSelected(createMainProgramProperty)
                }
                row {
                    comment(PascalBundle.message("wizard.comment"))
                }
            }
        }

        /**
         * Thin on purpose: everything worth testing lives in [PascalProjectScaffold], which needs no
         * wizard, no project and no UI to exercise.
         */
        override fun setupProject(project: Project) {
            val root = Path.of(context.projectFileDirectory)
            val layout = PascalProjectLayout(
                sourceDirectory = sourceDirectoryProperty.get().trim().ifEmpty { "src" },
                unitOutputDirectory = unitOutputProperty.get().trim().ifEmpty { "out/units" },
                executableOutputDirectory = executableOutputProperty.get().trim().ifEmpty { "out/bin" },
                createMainProgram = createMainProgramProperty.get(),
            )
            val name = context.projectName

            val main = try {
                PascalProjectScaffold.create(root, name, layout)
            } catch (e: Exception) {
                LOG.warn("could not lay out the Pascal project in $root", e)
                null
            }

            // Requested, not created: at this point the project is still being assembled and the
            // workspace model cannot yet hold a module. See PascalPendingFile.moduleRequest.
            PascalPendingFile.getInstance(project).moduleRequest =
                root to root.resolve(layout.sourceDirectory)

            val settings = PascalToolchainSettings.getInstance(project)
            PascalProjectScaffold.configure(settings.state, root, name, layout)

            // Only when nothing was configured: a compiler someone chose outranks one that was found.
            if (settings.fpcExecutablePath.isEmpty()) {
                PascalExecutables.findOnPath("fpc")?.let { settings.fpcExecutablePath = it.toString() }
            }

            main?.let { createRunConfiguration(project, it) }
            refreshAndOpen(project, root, main)
        }

        /**
         * Leaves a run configuration ready, so a new project can be run without first learning where
         * Edit Configurations is — which is what "create a project" ought to mean.
         *
         * Only when there is none: re-running the wizard over an existing project must not add a second.
         */
        private fun createRunConfiguration(project: Project, main: Path) {
            val runManager = RunManager.getInstance(project)
            val name = main.fileName.toString().substringBeforeLast('.')
            if (runManager.allSettings.any { it.name == name }) return

            val factory = PascalRunConfigurationType().configurationFactories.single()
            val settings = runManager.createConfiguration(name, factory)
            (settings.configuration as PascalRunConfiguration).mainSourcePath = main.toString()
            runManager.addConfiguration(settings)
            runManager.selectedConfiguration = settings
        }

        /**
         * Makes the new files visible and hands the entry point to [PascalGeneratedFileOpener].
         *
         * `setupProject` runs while the project is still being created: its window, and therefore its
         * editor manager, does not exist yet, and asking to open a file there fails with "lateinit
         * property mainSplitters has not been initialized". Refreshing the VFS is fine at this point;
         * showing something to the user is not, so that part waits for the project to be open.
         */
        private fun refreshAndOpen(project: Project, root: Path, main: Path?) {
            WriteAction.runAndWait<RuntimeException> {
                LocalFileSystem.getInstance().refreshAndFindFileByNioFile(root)?.let {
                    VfsUtil.markDirtyAndRefresh(false, true, true, it)
                }
            }
            PascalPendingFile.getInstance(project).path = main
        }
    }
}
