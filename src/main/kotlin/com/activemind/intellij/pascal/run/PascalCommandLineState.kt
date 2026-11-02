package com.activemind.intellij.pascal.run

import com.intellij.execution.configurations.CommandLineState
import com.intellij.execution.configurations.GeneralCommandLine
import com.intellij.execution.process.KillableProcessHandler
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.runners.ExecutionEnvironment

/**
 * Compiles with fpc, then runs the produced executable (CLAUDE.md §15.7).
 *
 * The build itself — saving, compiling under a modal progress so the EDT never waits for the compiler,
 * locating the executable — lives in [PascalProgramBuild], shared with the debugger since 1.37.0. What is
 * left here is the Run half: the process handler for the program.
 *
 * Only the executable gets a process handler. The compiler's output is captured and reported as a
 * failure with its diagnostics, so a failed build leaves no process running.
 */
class PascalCommandLineState(
    private val configuration: PascalRunConfiguration,
    environment: ExecutionEnvironment,
) : CommandLineState(environment) {

    /** Widened from `protected` so the build/run sequence can be driven from a test. */
    public override fun startProcess(): ProcessHandler {
        val program = PascalProgramBuild.build(configuration, debugInfo = false)

        val runCommandLine = GeneralCommandLine(program.executable.toString())
            .withParameters(PascalProgramBuild.splitArguments(program.programArguments))
            .withWorkingDirectory(program.workingDirectory)
            .withParentEnvironmentType(GeneralCommandLine.ParentEnvironmentType.CONSOLE)

        // Killable so Stop actually terminates it, and the whole tree with it, leaving no orphan (§15.9).
        return KillableProcessHandler(runCommandLine).also { it.setShouldKillProcessSoftly(false) }
    }

    override fun createConsole(executor: com.intellij.execution.Executor) =
        super.createConsole(executor)?.also { console ->
            console.addMessageFilter(
                PascalConsoleFilter(
                    configuration.project,
                    PascalProgramBuild.workingDirectoryFor(configuration),
                )
            )
        }
}
