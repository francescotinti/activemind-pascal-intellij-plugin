package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.lang.PascalFileType
import com.intellij.openapi.fileTypes.FileType
import com.intellij.openapi.project.Project
import com.intellij.openapi.vfs.VirtualFile
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFile
import com.intellij.psi.PsiManager
import com.intellij.xdebugger.evaluation.XDebuggerEditorsProviderBase

/**
 * The editor for conditions, watches and Evaluate (1.37.0; a code fragment since 1.43.0).
 *
 * The platform builds the document from a PSI file — `createExpressionCodeFragment` — and resolves the
 * context of the position it is given through `getContextElement`. The fragment is a `PascalFile` whose
 * names resolve and complete as if written at the frame's line (`PascalExpressionFragments`); the context
 * is the same leaf the evaluator and the breakpoint handler resolve from (`PascalFrameContexts.anchorAt`),
 * so the editor, the rewrite and GDB agree on the scope. The base class's default `getContextElement` goes
 * through a deprecated `XDebuggerUtil.findContextElement`, which is one more reason to override it.
 */
class PascalDebuggerEditorsProvider : XDebuggerEditorsProviderBase() {

    override fun getFileType(): FileType = PascalFileType

    override fun createExpressionCodeFragment(project: Project, text: String, context: PsiElement?, isPhysical: Boolean): PsiFile =
        PascalExpressionFragments.create(project, text, context)

    override fun getContextElement(virtualFile: VirtualFile, offset: Int, project: Project): PsiElement? {
        val psiFile = PsiManager.getInstance(project).findFile(virtualFile) ?: return super.getContextElement(virtualFile, offset, project)
        val document = PsiDocumentManager.getInstance(project).getDocument(psiFile) ?: return super.getContextElement(virtualFile, offset, project)
        if (offset < 0 || offset > document.textLength) return null
        return PascalFrameContexts.anchorAt(psiFile, document, document.getLineNumber(offset))
    }
}
