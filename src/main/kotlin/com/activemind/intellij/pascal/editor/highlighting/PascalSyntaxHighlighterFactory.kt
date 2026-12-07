package com.activemind.intellij.pascal.editor.highlighting

import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.project.PascalDefinesSettings
import com.intellij.openapi.fileTypes.SyntaxHighlighter
import com.intellij.openapi.fileTypes.SyntaxHighlighterFactory
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile

class PascalSyntaxHighlighterFactory : SyntaxHighlighterFactory() {
    override fun getSyntaxHighlighter(project: Project?, virtualFile: VirtualFile?): SyntaxHighlighter =
        PascalSyntaxHighlighter(
            // A multi-line string must be one string to the colours too (ADR-0005). No project: Free Pascal.
            project?.takeIf { !it.isDisposed }?.let { PascalDefinesSettings.getInstance(it).dialect() }
                ?: PascalDialect.FREE_PASCAL,
        )
}
