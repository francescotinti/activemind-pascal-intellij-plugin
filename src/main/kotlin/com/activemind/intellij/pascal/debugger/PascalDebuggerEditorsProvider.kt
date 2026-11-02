package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.lang.PascalFileType
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.EditorFactory
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.xdebugger.XExpression
import com.intellij.xdebugger.XSourcePosition
import com.intellij.xdebugger.evaluation.EvaluationMode
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProvider

/**
 * The editor for conditions, watches and Evaluate (1.37.0).
 *
 * A plain document with Pascal highlighting: completion inside it needs a code fragment resolved against
 * the frame's scope, which is a later slice. The `XExpression` overload is the current one; the `String`
 * overload is deprecated on 2026.2 and left to its default.
 */
class PascalDebuggerEditorsProvider : XDebuggerEditorsProvider() {

    override fun getFileType(): FileType = PascalFileType

    override fun createDocument(
        project: Project,
        expression: XExpression,
        sourcePosition: XSourcePosition?,
        mode: EvaluationMode,
    ): Document = EditorFactory.getInstance().createDocument(expression.expression)
}
