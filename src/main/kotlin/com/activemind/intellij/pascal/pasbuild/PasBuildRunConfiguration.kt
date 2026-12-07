package com.activemind.intellij.pascal.pasbuild

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.activemind.intellij.pascal.lang.PascalIcons
import com.intellij.execution.ExecutionException
import com.intellij.execution.Executor
import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationType
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.process.KillableProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.process.ProcessTerminatedListener
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.NlsActions
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.swing.Icon

/** Persisted fields of a PasBuild run configuration. */
class PasBuildRunConfigurationOptions : RunConfigurationOptions() {
    var projectFilePath: String? by string("")
    var goals: String? by string(PasBuildRunConfiguration.DEFAULT_GOALS)
    var profiles: String? by string("")
    var moduleName: String? by string("")
    var pasbuildPath: String? by string("")
    var offline: Boolean by property(false)
    var verbose: Boolean by property(false)
    var extraArguments: String? by string("")
}

class PasBuildRunConfigurationType : ConfigurationType {
    override fun getDisplayName(): String = PascalBundle.message("pasbuild.configuration.name")
    override fun getConfigurationTypeDescription(): String = PascalBundle.message("pasbuild.configuration.description")
    override fun getIcon(): Icon = PascalIcons.FILE
    override fun getId(): String = ID
    override fun getConfigurationFactories(): Array<ConfigurationFactory> = arrayOf(PasBuildRunConfigurationFactory(this))

    companion object {
        const val ID = "PASBUILD_RUN_CONFIGURATION"
    }
}

class PasBuildRunConfigurationFactory(type: ConfigurationType) : ConfigurationFactory(type) {
    override fun getId(): String = "PasBuildRunConfigurationFactory"

    @Suppress("DialogTitleCapitalization")
    override fun getName(): @NlsActions.ActionText String = PascalBundle.message("pasbuild.configuration.name")

    override fun createTemplateConfiguration(project: Project): RunConfiguration =
        PasBuildRunConfiguration(project, this, PascalBundle.message("pasbuild.configuration.name"))

    override fun getOptionsClass(): Class<out RunConfigurationOptions> = PasBuildRunConfigurationOptions::class.java
}

/**
 * Run PasBuild goals on a `project.xml` (ADR-0004): `compile`, `test`, `package`, `clean`…
 *
 * A configuration type of its own, as lazbuild's is: PasBuild reads the project file and decides the
 * compiler's flags itself. It runs the tool and shows its output; running or debugging the program
 * PasBuild built is the Free Pascal configuration's job.
 */
class PasBuildRunConfiguration(
    project: Project,
    factory: ConfigurationFactory,
    name: String,
) : RunConfigurationBase<PasBuildRunConfigurationOptions>(project, factory, name) {

    public override fun getOptions(): PasBuildRunConfigurationOptions = super.getOptions() as PasBuildRunConfigurationOptions

    var projectFilePath: String
        get() = options.projectFilePath.orEmpty()
        set(value) { options.projectFilePath = value }
    var goals: String
        get() = options.goals.orEmpty()
        set(value) { options.goals = value }
    var profiles: String
        get() = options.profiles.orEmpty()
        set(value) { options.profiles = value }
    var moduleName: String
        get() = options.moduleName.orEmpty()
        set(value) { options.moduleName = value }
    var pasbuildPath: String
        get() = options.pasbuildPath.orEmpty()
        set(value) { options.pasbuildPath = value }
    var offline: Boolean
        get() = options.offline
        set(value) { options.offline = value }
    var verbose: Boolean
        get() = options.verbose
        set(value) { options.verbose = value }
    var extraArguments: String
        get() = options.extraArguments.orEmpty()
        set(value) { options.extraArguments = value }

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = PasBuildRunSettingsEditor()

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState =
        PasBuildCommandLineState(this, environment)

    /** The configuration's own path, else the project's setting, else the `PATH`. */
    fun resolvePasBuild(): Path? =
        PasBuildExecutable.resolve(
            pasbuildPath.trim().ifEmpty { PasBuildSettings.getInstance(project).state.pasbuildExecutablePath },
        )

    fun goalList(): List<String> = PasBuildCommandLineBuilder.splitArguments(goals.replace(',', ' '))

    fun profileList(): List<String> = PasBuildCommandLineBuilder.splitArguments(profiles.replace(',', ' '))

    /** The request this configuration stands for; `null` while it is not valid. */
    fun request(): PasBuildRequest? {
        val pasbuild = resolvePasBuild() ?: return null
        val projectFile = runCatching { Path.of(projectFilePath.trim()) }.getOrNull() ?: return null
        return PasBuildRequest(
            pasbuild = pasbuild,
            projectFile = projectFile,
            goals = goalList(),
            profiles = profileList(),
            module = moduleName,
            compiler = PasBuildCompilerChoice.executableFor(PascalToolchainSettings.getInstance(project).state),
            offline = offline,
            verbose = verbose,
            extraArguments = extraArguments,
        )
    }

    override fun checkConfiguration() {
        val projectFile = projectFilePath.trim()
        if (projectFile.isEmpty()) throw RuntimeConfigurationError(PascalBundle.message("pasbuild.error.noProjectFile"))
        val path = try {
            Path.of(projectFile)
        } catch (_: InvalidPathException) {
            throw RuntimeConfigurationError(PascalBundle.message("pasbuild.error.projectFileMissing", projectFile))
        }
        if (!Files.isRegularFile(path)) {
            throw RuntimeConfigurationError(PascalBundle.message("pasbuild.error.projectFileMissing", projectFile))
        }
        val goals = goalList()
        if (goals.isEmpty()) throw RuntimeConfigurationError(PascalBundle.message("pasbuild.error.noGoal"))
        goals.firstOrNull { it !in PasBuildCommandLineBuilder.GOALS }?.let {
            throw RuntimeConfigurationError(
                PascalBundle.message("pasbuild.error.unknownGoal", it, PasBuildCommandLineBuilder.GOALS.joinToString()),
            )
        }
        if (resolvePasBuild() == null) throw RuntimeConfigurationError(PascalBundle.message("pasbuild.error.noPasBuild"))
    }

    companion object {
        const val DEFAULT_GOALS = "compile"
    }
}

/**
 * Runs `pasbuild` and shows its output. PasBuild is the process, so Stop kills it and the compiler it
 * spawned. Unsaved editors are saved first: PasBuild reads from disk (§4.4).
 */
class PasBuildCommandLineState(
    private val configuration: PasBuildRunConfiguration,
    environment: ExecutionEnvironment,
) : CommandLineState(environment) {

    init {
        val projectFile = runCatching { Path.of(configuration.projectFilePath) }.getOrNull()
        val pasbuild = PasBuildSettings.getInstance(configuration.project).state
        val roots = (pasbuild.contributedSourceRoots + pasbuild.contributedTestRoots)
            .mapNotNull { runCatching { Path.of(it) }.getOrNull() }
        addConsoleFilters(PasBuildConsoleFilter(configuration.project, projectFile?.parent, roots))
    }

    override fun startProcess(): ProcessHandler {
        val request = configuration.request()
            ?: throw ExecutionException(PascalBundle.message("pasbuild.error.noPasBuild"))
        ApplicationManager.getApplication().invokeAndWait { FileDocumentManager.getInstance().saveAllDocuments() }

        val handler = KillableProcessHandler(PasBuildCommandLineBuilder.commandLineFor(request))
        handler.setShouldKillProcessSoftly(false)
        ProcessTerminatedListener.attach(handler, configuration.project)
        return handler
    }
}
