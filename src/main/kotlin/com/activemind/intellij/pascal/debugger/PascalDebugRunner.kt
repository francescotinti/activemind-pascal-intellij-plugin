package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.debugger.gdb.GdbExecutable
import com.activemind.intellij.pascal.debugger.gdb.PascalStepPolicy
import com.activemind.intellij.pascal.run.PascalProgramBuild
import com.activemind.intellij.pascal.run.PascalRunConfiguration
import com.activemind.intellij.pascal.toolchain.PascalToolchainSettings
import com.intellij.execution.ExecutionException
import com.intellij.execution.configurations.RunProfile
import com.intellij.execution.configurations.RunProfileState
import com.intellij.execution.configurations.RunnerSettings
import com.intellij.execution.executors.DefaultDebugExecutor
import com.intellij.execution.runners.ExecutionEnvironment
import com.intellij.execution.runners.GenericProgramRunner
import com.intellij.execution.ui.RunContentDescriptor
import com.intellij.xdebugger.XDebugProcess
import com.intellij.xdebugger.XDebugProcessStarter
import com.intellij.xdebugger.XDebugSession
import com.intellij.xdebugger.XDebuggerManager

/**
 * The Debug executor on the "Free Pascal" run configuration (1.37.0; SPEC §19).
 *
 * Builds with debug information, starts GDB, then hands the platform a session. The run profile state is
 * deliberately not executed: that would run the program on its own, outside the debugger. The session is
 * started through `newSessionBuilder` — `startSession(environment, starter)` is deprecated on 2026.2, as
 * `javap` shows in its `Deprecated` attribute (`docs/VERIFICATION.md`).
 */
class PascalDebugRunner : GenericProgramRunner<RunnerSettings>() {

    override fun getRunnerId(): String = RUNNER_ID

    override fun canRun(executorId: String, profile: RunProfile): Boolean =
        executorId == DefaultDebugExecutor.EXECUTOR_ID && profile is PascalRunConfiguration

    @Throws(ExecutionException::class)
    override fun doExecute(state: RunProfileState, environment: ExecutionEnvironment): RunContentDescriptor? {
        val configuration = environment.runProfile as PascalRunConfiguration
        val project = environment.project

        refusalOf(configuration)?.let { throw ExecutionException(it) }

        val gdb = GdbExecutable.resolve(PascalToolchainSettings.getInstance(project).state)
            ?: throw ExecutionException(PascalBundle.message("debug.error.noGdb"))

        val program = PascalProgramBuild.build(configuration, debugInfo = true)
        val launch = PascalDebugLauncher.launch(project, gdb, program)
        val stepPolicy = PascalStepPolicy(PascalDebugLauncher.projectRoots(project, configuration, program))

        val starter = object : XDebugProcessStarter() {
            override fun start(session: XDebugSession): XDebugProcess = PascalDebugProcess(session, launch, stepPolicy)
        }
        return XDebuggerManager.getInstance(project)
            .newSessionBuilder(starter)
            .environment(environment)
            .startSession()
            .runContentDescriptor
    }

    companion object {
        const val RUNNER_ID = "PascalDebugRunner"

        /**
         * Why this configuration cannot be debugged, or null when it can. Said when Debug is pressed and
         * before anything is built: a session GDB cannot read would start, stop nowhere and explain nothing.
         */
        fun refusalOf(configuration: PascalRunConfiguration): String? {
            val driver = PascalToolchainSettings.getInstance(configuration.project).driver
            return if (driver.debuggableWithGdb) null else PascalBundle.message("debug.error.compilerNotDebuggable", driver.kind.displayName)
        }
    }
}
