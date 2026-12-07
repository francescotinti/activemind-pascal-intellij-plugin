package com.activemind.intellij.pascal.run

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.pasbuild.PasBuildProgramBuilder
import com.activemind.intellij.pascal.lang.PascalIcons
import com.activemind.intellij.pascal.toolchain.PascalMode
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.Executor
import com.intellij.execution.configurations.ConfigurationFactory
import com.intellij.execution.configurations.ConfigurationType
import com.intellij.execution.configurations.RunConfiguration
import com.intellij.execution.configurations.RunConfigurationBase
import com.intellij.execution.configurations.RunConfigurationOptions
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RuntimeConfigurationError
import com.intellij.execution.configurations.RuntimeConfigurationWarning
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.openapi.options.SettingsEditor
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.NlsActions
import java.nio.file.Files
import java.nio.file.InvalidPathException
import java.nio.file.Path
import javax.swing.Icon

/** Persisted fields of a Pascal run configuration (CLAUDE.md §15.7). */
class PascalRunConfigurationOptions : RunConfigurationOptions() {
    var mainSourcePath: String? by string("")
    var programArguments: String? by string("")
    var workingDirectory: String? by string("")
    var buildBeforeRun: Boolean by property(true)

    /** Build through `pasbuild compile` on the imported `project.xml` instead of calling fpc (ADR-0004). */
    var buildWithPasBuild: Boolean by property(false)

    /** The PasBuild profile a Debug build adds; it is the project's profile that carries `-g`. */
    var pasBuildDebugProfile: String? by string(PascalRunConfiguration.DEFAULT_DEBUG_PROFILE)
}

class PascalRunConfigurationType : ConfigurationType {
    override fun getDisplayName(): String = PascalBundle.message("run.configuration.name")
    override fun getConfigurationTypeDescription(): String = PascalBundle.message("run.configuration.name")
    override fun getIcon(): Icon = PascalIcons.FILE
    override fun getId(): String = "PASCAL_RUN_CONFIGURATION"
    override fun getConfigurationFactories(): Array<ConfigurationFactory> =
        arrayOf(PascalRunConfigurationFactory(this))
}

class PascalRunConfigurationFactory(type: ConfigurationType) : ConfigurationFactory(type) {
    override fun getId(): String = "PascalRunConfigurationFactory"

    @Suppress("DialogTitleCapitalization")
    override fun getName(): @NlsActions.ActionText String = PascalBundle.message("run.configuration.name")

    override fun createTemplateConfiguration(project: Project): RunConfiguration =
        PascalRunConfiguration(project, this, PascalBundle.message("run.configuration.name"))

    override fun getOptionsClass(): Class<out RunConfigurationOptions> =
        PascalRunConfigurationOptions::class.java
}

/**
 * Compile a Pascal program with fpc and run the result (CLAUDE.md §15.7).
 *
 * Validation happens in [checkConfiguration] so the user is told what is missing before anything runs;
 * the state object then assumes its inputs are present.
 */
class PascalRunConfiguration(
    project: Project,
    factory: ConfigurationFactory,
    name: String,
) : RunConfigurationBase<PascalRunConfigurationOptions>(project, factory, name) {

    public override fun getOptions(): PascalRunConfigurationOptions =
        super.getOptions() as PascalRunConfigurationOptions

    var mainSourcePath: String
        get() = options.mainSourcePath.orEmpty()
        set(value) { options.mainSourcePath = value }

    var programArguments: String
        get() = options.programArguments.orEmpty()
        set(value) { options.programArguments = value }

    var workingDirectory: String
        get() = options.workingDirectory.orEmpty()
        set(value) { options.workingDirectory = value }

    var buildBeforeRun: Boolean
        get() = options.buildBeforeRun
        set(value) { options.buildBeforeRun = value }

    var buildWithPasBuild: Boolean
        get() = options.buildWithPasBuild
        set(value) { options.buildWithPasBuild = value }

    var pasBuildDebugProfile: String
        get() = options.pasBuildDebugProfile.orEmpty()
        set(value) { options.pasBuildDebugProfile = value }

    override fun getConfigurationEditor(): SettingsEditor<out RunConfiguration> =
        PascalRunSettingsEditor()

    override fun getState(executor: Executor, environment: ExecutionEnvironment): RunProfileState =
        PascalCommandLineState(this, environment)

    /**
     * Reports what is missing rather than failing mid-build.
     *
     * A main source is required and must exist; the compiler comes from the project's toolchain
     * settings, so an unset compiler is reported here too — that is a far better moment to learn of it
     * than after pressing Run.
     */
    override fun checkConfiguration() {
        val main = mainSourcePath.trim()
        if (main.isEmpty()) {
            throw RuntimeConfigurationError(PascalBundle.message("run.error.noMainSource"))
        }
        val mainPath = try {
            Path.of(main)
        } catch (_: InvalidPathException) {
            throw RuntimeConfigurationError(PascalBundle.message("run.error.invalidMainSource", main))
        }
        if (!Files.isRegularFile(mainPath)) {
            throw RuntimeConfigurationError(PascalBundle.message("run.error.mainSourceMissing", main))
        }
        if (buildWithPasBuild) {
            // PasBuild finds the compiler itself; what must be there is PasBuild and an imported project.
            PasBuildProgramBuilder.problemOf(this)?.let { throw RuntimeConfigurationError(it) }
            return
        }
        val toolchain = PascalToolchainSettings.getInstance(project)
        if (toolchain.driver.executableOf(toolchain.state).isEmpty()) {
            throw RuntimeConfigurationError(PascalBundle.message("run.error.noCompiler", toolchain.driver.kind.displayName))
        }
        // A setting the compiler has no word for is said here, not left to pass unnoticed.
        toolchain.driver.settingsWithoutEffect(toolchain.state).firstOrNull()?.let { throw RuntimeConfigurationWarning(it) }
    }

    /** The mode is a project-wide decision, not a per-configuration one, until a case for it appears. */
    val mode: PascalMode get() = PascalToolchainSettings.getInstance(project).mode

    companion object {
        const val DEFAULT_DEBUG_PROFILE = "debug"
    }
}
