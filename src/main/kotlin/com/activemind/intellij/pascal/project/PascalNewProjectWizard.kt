package com.activemind.intellij.pascal.project

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalIcons
import com.activemind.intellij.pascal.pasbuild.PasBuildExecutable
import com.activemind.intellij.pascal.pasbuild.PasBuildRunConfiguration
import com.activemind.intellij.pascal.pasbuild.PasBuildRunConfigurationType
import com.activemind.intellij.pascal.pasbuild.PasBuildSettings
import com.activemind.intellij.pascal.run.PascalRunConfiguration
import com.activemind.intellij.pascal.run.PascalRunConfigurationType
import com.activemind.intellij.pascal.toolchain.PascalCompilerKind
import com.activemind.intellij.pascal.toolchain.PascalExecutables
import com.activemind.intellij.pascal.toolchain.PascalMode
import com.activemind.intellij.pascal.toolchain.PascalToolProbes
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.RunManager
import com.intellij.ide.wizard.AbstractNewProjectWizardStep
import com.intellij.ide.wizard.NewProjectWizardStep
import com.intellij.ide.wizard.language.LanguageGeneratorNewProjectWizard
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.application.ModalityState
import com.intellij.openapi.application.WriteAction
import com.intellij.openapi.diagnostic.logger
import com.intellij.openapi.fileChooser.FileChooserDescriptorFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.ui.ComboBox
import com.intellij.openapi.vfs.LocalFileSystem
import com.intellij.openapi.vfs.VfsUtil
import com.intellij.ui.components.JBCheckBox
import com.intellij.ui.dsl.builder.AlignX
import com.intellij.ui.dsl.builder.Cell
import com.intellij.ui.dsl.builder.Panel
import com.intellij.ui.dsl.builder.bindItem
import com.intellij.ui.dsl.builder.bindSelected
import com.intellij.ui.dsl.builder.bindText
import com.intellij.ui.dsl.builder.selected
import com.intellij.ui.layout.ComponentPredicate
import com.intellij.ui.layout.and
import com.intellij.ui.layout.not
import java.nio.file.Path
import javax.swing.Icon
import javax.swing.JLabel

private val LOG = logger<PascalNewProjectWizard>()

/**
 * File | New | Project | Object Pascal (CLAUDE.md §15.2, §15.6).
 *
 * The page asks what a project cannot be used without — which compiler, where it is, whether PasBuild
 * builds it, what it starts with — and, for a plain Free Pascal or Blaise build, the three directories that
 * have to agree with each other: sources, compiled units, executable. Setting those one at a time in a
 * settings dialog, after the fact, is how they end up inconsistent; the wizard writes them together.
 *
 * The page only collects a [PascalProjectRequest]. What it means is decided by [PascalNewProject].
 */
class PascalNewProjectWizard : LanguageGeneratorNewProjectWizard {

    override val name: String = "Object Pascal"

    override val icon: Icon = PascalIcons.FILE

    override fun createStep(parent: NewProjectWizardStep): NewProjectWizardStep = Step(parent)

    private class Step(parent: NewProjectWizardStep) : AbstractNewProjectWizardStep(parent) {

        private val compilerProperty = propertyGraph.property(PascalCompilerKind.FPC)
        // What an empty setting would resolve to anyway, shown so that it can be seen and changed.
        private val fpcExecutableProperty = propertyGraph.property(PascalExecutables.findOnPath("fpc")?.toString().orEmpty())
        private val blaiseExecutableProperty = propertyGraph.property("")
        private val modeProperty = propertyGraph.property(PascalMode.OBJFPC)
        private val fpcSourcesProperty = propertyGraph.property("")
        private val kindProperty = propertyGraph.property(PascalProjectKind.PROGRAM)
        private val pasBuildProperty = propertyGraph.property(false)
        private val pasBuildExecutableProperty = propertyGraph.property("")
        private val sourceDirectoryProperty = propertyGraph.property("src")
        private val unitOutputProperty = propertyGraph.property("out/units")
        private val executableOutputProperty = propertyGraph.property("out/bin")

        private val compilerStatus = JLabel(" ")
        private val pasBuildStatus = JLabel(" ")

        override fun setupUI(builder: Panel) {
            with(builder) {
                lateinit var compiler: Cell<ComboBox<PascalCompilerKind>>
                lateinit var kind: Cell<ComboBox<PascalProjectKind>>
                lateinit var pasBuild: Cell<JBCheckBox>

                row(PascalBundle.message("wizard.compiler")) {
                    compiler = comboBox(PascalCompilerKind.entries.toList()).bindItem(compilerProperty)
                }
                val freePascal = Selected(compiler.component) { it == PascalCompilerKind.FPC }
                row(PascalBundle.message("settings.toolchain.executable")) {
                    textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                            .withTitle(PascalBundle.message("settings.toolchain.executable")),
                    ).bindText(fpcExecutableProperty).align(AlignX.FILL)
                }.visibleIf(freePascal)
                row(PascalBundle.message("settings.toolchain.blaise")) {
                    textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                            .withTitle(PascalBundle.message("settings.toolchain.blaise")),
                    ).bindText(blaiseExecutableProperty).align(AlignX.FILL)
                        .comment(PascalBundle.message("wizard.blaise.comment"))
                }.visibleIf(freePascal.not())
                row(PascalBundle.message("settings.toolchain.mode")) {
                    comboBox(PascalMode.entries.toList()).bindItem(modeProperty)
                }.visibleIf(freePascal)
                row(PascalBundle.message("settings.toolchain.sources")) {
                    textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFolderDescriptor()
                            .withTitle(PascalBundle.message("settings.toolchain.sources")),
                    ).bindText(fpcSourcesProperty).align(AlignX.FILL)
                        .comment(PascalBundle.message("wizard.fpcSources.comment"))
                }.visibleIf(freePascal)

                row(PascalBundle.message("wizard.kind")) {
                    kind = comboBox(PascalProjectKind.entries.toList()).bindItem(kindProperty)
                }
                val modules = Selected(kind.component) { it == PascalProjectKind.MODULES }
                row {
                    pasBuild = checkBox(PascalBundle.message("wizard.pasBuildLayout"))
                        .bindSelected(pasBuildProperty)
                        .comment(PascalBundle.message("wizard.pasBuildLayout.comment"))
                }
                // A project of modules is PasBuild's own notion: its executable is asked for either way.
                val withPasBuild = OneOf(pasBuild.selected, modules)
                row(PascalBundle.message("settings.toolchain.pasbuild")) {
                    textFieldWithBrowseButton(
                        FileChooserDescriptorFactory.createSingleFileNoJarsDescriptor()
                            .withTitle(PascalBundle.message("settings.toolchain.pasbuild")),
                    ).bindText(pasBuildExecutableProperty).align(AlignX.FILL)
                        .comment(PascalBundle.message("wizard.pasBuildExecutable.comment"))
                }.visibleIf(withPasBuild)

                // PasBuild's convention fixes the three directories: they are not a choice in that layout.
                val ownDirectories = pasBuild.selected.not() and modules.not()
                row(PascalBundle.message("wizard.sourceDirectory")) {
                    textField().bindText(sourceDirectoryProperty).align(AlignX.FILL)
                }.enabledIf(ownDirectories)
                row(PascalBundle.message("wizard.unitOutput")) {
                    textField().bindText(unitOutputProperty).align(AlignX.FILL)
                }.enabledIf(ownDirectories)
                row(PascalBundle.message("wizard.executableOutput")) {
                    textField().bindText(executableOutputProperty).align(AlignX.FILL)
                }.enabledIf(ownDirectories)

                row {
                    button(PascalBundle.message("wizard.test")) { testTools() }
                }
                row { cell(compilerStatus).align(AlignX.FILL) }
                row { cell(pasBuildStatus).align(AlignX.FILL) }
                row {
                    comment(PascalBundle.message("wizard.comment"))
                }
            }
        }

        private fun request(): PascalProjectRequest {
            val compiler = compilerProperty.get()
            return PascalProjectRequest(
                compiler = compiler,
                compilerExecutable = (if (compiler == PascalCompilerKind.FPC) fpcExecutableProperty else blaiseExecutableProperty).get().trim(),
                mode = modeProperty.get(),
                fpcSourceDirectory = fpcSourcesProperty.get().trim(),
                kind = kindProperty.get(),
                pasBuild = pasBuildProperty.get(),
                pasBuildExecutable = pasBuildExecutableProperty.get().trim(),
                layout = PascalProjectLayout(
                    sourceDirectory = sourceDirectoryProperty.get().trim().ifEmpty { "src" },
                    unitOutputDirectory = unitOutputProperty.get().trim().ifEmpty { "out/units" },
                    executableOutputDirectory = executableOutputProperty.get().trim().ifEmpty { "out/bin" },
                    createMainProgram = kindProperty.get() == PascalProjectKind.PROGRAM,
                ),
            )
        }

        /**
         * Runs the tools the page names and says what answered, before the project exists.
         *
         * External processes with timeouts, so never on the EDT (§4.4): a pooled thread, and the answer comes
         * back in the modality of the wizard's own dialog — a plain `invokeLater` would wait for it to close.
         */
        private fun testTools() {
            val request = request()
            val modality = ModalityState.stateForComponent(compilerStatus)
            compilerStatus.text = PascalBundle.message("wizard.test.running")
            pasBuildStatus.text = " "
            ApplicationManager.getApplication().executeOnPooledThread {
                val compiler = PascalToolProbes.describeCompiler(request.compiler, request.compilerExecutable)
                val pasBuild = if (request.usesPasBuild) PascalToolProbes.describePasBuild(request.pasBuildExecutable) else " "
                ApplicationManager.getApplication().invokeLater({
                    compilerStatus.text = compiler
                    pasBuildStatus.text = pasBuild
                }, modality)
            }
        }

        /**
         * Thin on purpose: everything worth testing lives in [PascalNewProject], which needs no wizard, no
         * project and no UI to exercise.
         *
         * Only the filesystem and the settings are touched here (0-bis 3). The module, the import of a
         * PasBuild `project.xml` and the reparse a compiler choice asks for (0-bis 14) are requested through
         * [PascalPendingFile] and performed by [PascalGeneratedFileOpener] once the project is open: at this
         * point the workspace model cannot yet hold a module. No process runs.
         */
        override fun setupProject(project: Project) {
            val root = Path.of(context.projectFileDirectory)
            val name = context.projectName
            val request = request()

            val files = try {
                PascalNewProject.create(root, name, request)
            } catch (e: Exception) {
                LOG.warn("could not lay out the Pascal project in $root", e)
                PascalNewProjectFiles(null, null, root.resolve(request.layout.sourceDirectory), null)
            }

            val toolchain = PascalToolchainSettings.getInstance(project)
            val pasBuildSettings = PasBuildSettings.getInstance(project)
            PascalNewProject.configure(
                toolchain.state, pasBuildSettings.state, root, name, request,
                fpcOnPath = PascalExecutables.findOnPath("fpc")?.toString(),
            )

            val pending = PascalPendingFile.getInstance(project)
            pending.moduleRequest = root to files.sourceRoot
            pending.pasBuildProjectFile = files.pasBuildProjectFile
            pending.configurationChanged = true

            // Without the tool the program's configuration still runs, with the compiler directly.
            val pasBuildAvailable = PasBuildExecutable.resolve(pasBuildSettings.state.pasbuildExecutablePath) != null
            createRunConfigurations(project, PascalNewProject.runPlans(name, files, request, pasBuildAvailable))
            refreshAndOpen(project, root, files.open)
        }

        /**
         * Leaves the run configurations ready, so a new project can be run without first learning where
         * Edit Configurations is — which is what "create a project" ought to mean. The first is selected.
         *
         * Only what is not there: re-running the wizard over an existing project must not add a second.
         */
        private fun createRunConfigurations(project: Project, plans: List<PascalRunPlan>) {
            val runManager = RunManager.getInstance(project)
            var selected = false
            plans.forEach { plan ->
                if (runManager.allSettings.any { it.name == plan.name }) return@forEach
                val settings = when (plan) {
                    is PascalRunPlan.Program ->
                        runManager.createConfiguration(plan.name, PascalRunConfigurationType().configurationFactories.single()).also {
                            val configuration = it.configuration as PascalRunConfiguration
                            configuration.mainSourcePath = plan.mainSource.toString()
                            configuration.buildWithPasBuild = plan.buildWithPasBuild
                        }
                    is PascalRunPlan.Goals ->
                        runManager.createConfiguration(plan.name, PasBuildRunConfigurationType().configurationFactories.single()).also {
                            val configuration = it.configuration as PasBuildRunConfiguration
                            configuration.projectFilePath = plan.projectFile.toString()
                            configuration.goals = plan.goals
                        }
                }
                runManager.addConfiguration(settings)
                if (!selected) {
                    runManager.selectedConfiguration = settings
                    selected = true
                }
            }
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

/** True while the combo box shows an item [test] accepts. */
private class Selected<T>(private val combo: ComboBox<T>, private val test: (T?) -> Boolean) : ComponentPredicate() {
    override fun invoke(): Boolean = test(combo.item)
    override fun addListener(listener: (Boolean) -> Unit) {
        combo.addActionListener { listener(invoke()) }
    }
}

/** True while either of two predicates is. */
private class OneOf(private val first: ComponentPredicate, private val second: ComponentPredicate) : ComponentPredicate() {
    override fun invoke(): Boolean = first() || second()
    override fun addListener(listener: (Boolean) -> Unit) {
        first.addListener { listener(invoke()) }
        second.addListener { listener(invoke()) }
    }
}
