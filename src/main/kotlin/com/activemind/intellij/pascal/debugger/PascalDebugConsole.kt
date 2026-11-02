package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.run.PascalConsoleFilter
import com.intellij.execution.filters.TextConsoleBuilderFactory
import com.intellij.execution.process.ProcessHandler
import com.intellij.execution.ui.ConsoleView
import com.intellij.openapi.project.Project
import java.nio.file.Path

/**
 * The debug tab's console, attached to the program's own process handler (1.40.1).
 *
 * On 2026.2 `XDebugProcess.createConsole()` creates a `ConsoleView` and nobody attaches it to the process
 * handler — read in the bytecode: the only callers of `attachToProcess` in the debugger's jars are the
 * "Attach to Process" dialog. So the pty holder emitted every `WriteLn` line and the console listened to
 * nothing (owner's report, first day of 1.40.0). Attaching here is what makes the console show the
 * program's output and send what is typed to its `ReadLn`; the fpc message filter makes a runtime error's
 * `file(line,col)` clickable, as in Run.
 */
object PascalDebugConsole {

    fun create(project: Project, handler: ProcessHandler, workingDirectory: Path?): ConsoleView {
        val console = TextConsoleBuilderFactory.getInstance().createBuilder(project).console
        console.addMessageFilter(PascalConsoleFilter(project, workingDirectory))
        console.attachToProcess(handler)
        return console
    }
}
