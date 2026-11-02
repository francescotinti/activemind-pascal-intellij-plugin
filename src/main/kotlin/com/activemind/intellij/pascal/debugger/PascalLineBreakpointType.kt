package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalFileType
import com.intellij.openapi.fileEditor.FileDocumentManager
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.xdebugger.breakpoints.XBreakpointProperties
import com.intellij.xdebugger.breakpoints.XLineBreakpoint
import com.intellij.xdebugger.breakpoints.XLineBreakpointType
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider

/**
 * Line breakpoints in Pascal files (1.37.0).
 *
 * The gutter accepts a breakpoint on any non-blank line of a Pascal file that is not a `//` comment. Finer
 * than that is GDB's decision: a line without code is moved to the next one that has some, and the handler
 * tells the user where it landed. Trying to be cleverer here with the PSI would disagree with the compiler
 * on exactly the lines where it matters (a `begin`, a declaration with an initialiser).
 */
class PascalLineBreakpointType : XLineBreakpointType<XBreakpointProperties<*>>(ID, PascalBundle.message("debug.breakpoint.title")) {

    override fun canPutAt(file: VirtualFile, line: Int, project: Project): Boolean {
        if (file.fileType != PascalFileType) return false
        val document = FileDocumentManager.getInstance().getDocument(file) ?: return false
        if (line < 0 || line >= document.lineCount) return false
        val text = document.getText(TextRange(document.getLineStartOffset(line), document.getLineEndOffset(line))).trim()
        return text.isNotEmpty() && !text.startsWith("//")
    }

    override fun createBreakpointProperties(file: VirtualFile, line: Int): XBreakpointProperties<*>? = null

    /** The two-argument overload: the no-argument one is scheduled for removal (the verifier said so, 1.37.0). */
    override fun getEditorsProvider(
        breakpoint: XLineBreakpoint<XBreakpointProperties<*>>,
        project: Project,
    ): XDebuggerEditorsProvider = PascalDebuggerEditorsProvider()

    companion object {
        const val ID = "pascal-line"
    }
}
