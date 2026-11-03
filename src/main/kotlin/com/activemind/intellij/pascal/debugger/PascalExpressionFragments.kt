package com.activemind.intellij.pascal.debugger

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.SmartPointerManager

/**
 * The code fragment behind Evaluate, watches and breakpoint conditions (1.43.0).
 *
 * A plain `PascalFile` over a light virtual file — no subclass, no `PsiCodeFragment`, no grammar change: a
 * bare expression already parses through `fragmentFile` — with the context element stored as copyable user
 * data (`PascalFile.FRAGMENT_CONTEXT`). The event system must be on: with it off the file has no virtual file,
 * `PsiDocumentManager.getDocument` is null and the platform's `createDocument` asserts. With it on the light
 * file is registered with the PSI manager, the document maps back to this very instance and a committed
 * edit re-parses it in place, so the user data survives the user's typing (measured in the bytecode of
 * 262.8665.337 and pinned by `PascalDebuggerEditorsProviderTest`).
 */
object PascalExpressionFragments {

    const val NAME = "fragment.pas"

    fun create(project: Project, text: String, context: PsiElement?): PascalFile {
        val file = PsiFileFactory.getInstance(project).createFileFromText(NAME, PascalLanguage, text, true, false) as PascalFile
        // Before anything touches the tree: the parse reads this flag to take the expression root.
        file.putCopyableUserData(PascalFile.DEBUGGER_FRAGMENT, true)
        if (context != null && context.isValid) {
            file.putCopyableUserData(PascalFile.FRAGMENT_CONTEXT, SmartPointerManager.getInstance(project).createSmartPsiElementPointer(context))
        }
        return file
    }
}
