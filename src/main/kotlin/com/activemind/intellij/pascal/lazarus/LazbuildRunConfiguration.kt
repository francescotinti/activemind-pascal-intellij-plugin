package com.activemind.intellij.pascal.lazarus

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalIcons
import com.intellij.execution.Executor
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationType
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.NlsActions
import com.intellij.util.EnvironmentUtil
import java.io.File
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.swing.Icon

/** Persisted fields of a lazbuild run configuration (CLAUDE.md §16.5). */
class LazbuildRunConfigurationOptions : RunConfigurationOptions() {
    var lazbuildPath: String? by string("")
    var projectFilePath: String? by string("")
    var buildMode: String? by string("")
    var buildAll: Boolean by property(false)
    var targetOs: String? by string("")
    var targetCpu: String? by string("")
    var widgetSet: String? by string("")
    var extraArguments: String? by string("")
}

class LazbuildRunConfigurationType : ConfigurationType {
    override fun getDisplayName(): String = PascalBundle.message("lazbuild.configuration.name")
    override fun getConfigurationTypeDescription(): String = PascalBundle.message("lazbuild.configuration.description")
    override fun getIcon(): Icon = PascalIcons.FILE
    override fun getId(): String = "LAZBUILD_RUN_CONFIGURATION"
    override fun getConfigurationFactories(): Array<ConfigurationFactory> =
        arrayOf(LazbuildRunConfigurationFactory(this))
}

class LazbuildRunConfigurationFactory(type: ConfigurationType) : ConfigurationFactory(type) {
    override fun getId(): String = "LazbuildRunConfigurationFactory"

    @Suppress("DialogTitleCapitalization")
    override fun getName(): @NlsActions.ActionText String = PascalBundle.message("lazbuild.configuration.name")

    override fun createTemplateConfiguration(project: Project): RunConfiguration =
        LazbuildRunConfiguration(project, this, PascalBundle.message("lazbuild.configuration.name"))

    override fun getOptionsClass(): Class<out RunConfigurationOptions> =
        LazbuildRunConfigurationOptions::class.java
}

/**
 * Build a Lazarus project with `lazbuild` (CLAUDE.md §16.5).
 *
 * A separate configuration type from the fpc one, because it is a different tool answering a different
 * question: lazbuild reads the `.lpi` and decides the flags itself, including package dependencies the
 * plugin does not model. Folding it into the fpc configuration would mean pretending the two share
 * settings they do not.
 *
 * This builds; it does not run the result. Lazarus projects are frequently GUI applications whose entry
 * point and widget set the plugin has no opinion about, and inventing an executable path to launch would
 * be guessing. Once the build has produced a binary, an fpc run configuration can run it.
 */
class LazbuildRunConfiguration(
    project: Project,
    factory: ConfigurationFactory,
    name: String,
) : RunConfigurationBase<LazbuildRunConfigurationOptions>(project, factory, name) {

    public override fun getOptions(): LazbuildRunConfigurationOptions =
        super.getOptions() as LazbuildRunConfigurationOptions

    var lazbuildPath: String
        get() = options.lazbuildPath.orEmpty()
        set(value) { options.lazbuildPath = value }

    var projectFilePath: String
        get() = options.projectFilePath.orEmpty()
        set(value) { options.projectFilePath = value }

    var buildMode: String
        get() = options.buildMode.orEmpty()
        set(value) { options.buildMode = value }

    var buildAll: Boolean
        get() = options.buildAll
        set(value) { options.buildAll = value }

    var targetOs: String
        get() = options.targetOs.orEmpty()
        set(value) { options.targetOs = value }

    var targetCpu: String
        get() = options.targetCpu.orEmpty()
        set(value) { options.targetCpu = value }

    var widgetSet: String
        get() = options.widgetSet.orEmpty()
        set(value) { options.widgetSet = value }

    var extraArguments: String
        get() = options.extraArguments.orEmpty()
        set(value) { options.extraArguments = value }

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> = LazbuildRunSettingsEditor()

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState =
        LazbuildCommandLineState(this, environment)

    /**
     * The lazbuild to use: what was configured, or whatever is on `PATH`.
     *
     * Falling back to `PATH` means an installed Lazarus usually needs no configuration at all, and the
     * fallback is resolved here rather than at build time so [checkConfiguration] can report its absence
     * before anyone presses Run.
     */
    fun resolveLazbuild(): Path? {
        val configured = lazbuildPath.trim()
        if (configured.isNotEmpty()) {
            return runCatching { Path.of(configured) }.getOrNull()?.takeIf { Files.isExecutable(it) }
        }
        return findOnPath(LAZBUILD)
    }

    /**
     * `lazbuild` on `PATH`, if it is there.
     *
     * Reads the environment through the platform's [EnvironmentUtil] rather than `System.getenv`: on
     * macOS a GUI-launched IDE inherits a stripped environment, and the platform's copy is the one that
     * reflects the user's login shell.
     */
    private fun findOnPath(name: String): Path? {
        val path = EnvironmentUtil.getValue("PATH") ?: return null
        val candidates = if (System.getProperty("os.name").startsWith("Windows")) {
            listOf("$name.exe", "$name.bat", name)
        } else {
            listOf(name)
        }
        return path.split(File.pathSeparatorChar)
            .asSequence()
            .filter { it.isNotBlank() }
            .flatMap { directory -> candidates.map { runCatching { Path.of(directory, it) }.getOrNull() } }
            .filterNotNull()
            .firstOrNull { Files.isExecutable(it) }
    }

    override fun checkConfiguration() {
        val projectFile = projectFilePath.trim()
        if (projectFile.isEmpty()) {
            throw RuntimeConfigurationError(PascalBundle.message("lazbuild.error.noProjectFile"))
        }
        val path = try {
            Path.of(projectFile)
        } catch (_: InvalidPathException) {
            throw RuntimeConfigurationError(PascalBundle.message("lazbuild.error.invalidProjectFile", projectFile))
        }
        if (!Files.isRegularFile(path)) {
            throw RuntimeConfigurationError(PascalBundle.message("lazbuild.error.projectFileMissing", projectFile))
        }
        if (path.fileName.toString().substringAfterLast('.').lowercase() !in PROJECT_EXTENSIONS) {
            throw RuntimeConfigurationError(PascalBundle.message("lazbuild.error.notALazarusProject", projectFile))
        }
        if (resolveLazbuild() == null) {
            throw RuntimeConfigurationError(PascalBundle.message("lazbuild.error.noLazbuild"))
        }
    }

    private companion object {
        const val LAZBUILD = "lazbuild"
        val PROJECT_EXTENSIONS = setOf("lpi", "lpk")
    }
}
