package com.activemind.intellij.pascal.refactoring

import com.intellij.lang.refactoring.RefactoringSupportProvider
import com.intellij.psi.PsiElement
import com.intellij.refactoring.RefactoringActionHandler
import com.intellij.refactoring.changeSignature.ChangeSignatureHandler

/** Registers the Pascal refactorings the platform should offer. */
class PascalRefactoringSupportProvider : RefactoringSupportProvider() {

    override fun getIntroduceVariableHandler(): RefactoringActionHandler = PascalIntroduceVariableHandler()

    /** Rename is already supported through the named-element PSI, so it needs no extra opt-in here. */
    override fun isMemberInplaceRenameAvailable(element: PsiElement, context: PsiElement?): Boolean = true

    /** Extract Routine (Ctrl+Alt+M): the platform's action dispatches here; everything behind it is ours. */
    override fun getExtractMethodHandler(): RefactoringActionHandler = PascalExtractRoutineHandler()

    /** Change Signature (Ctrl+F6): the handler is the platform's interface, the dialog and processor are ours. */
    override fun getChangeSignatureHandler(): ChangeSignatureHandler = PascalChangeSignatureHandler()

    /** Safe Delete: the platform asks here before offering it; the rules are in [PascalSafeDeleteSupport]. */
    override fun isSafeDeleteAvailable(element: PsiElement): Boolean = PascalSafeDeleteSupport.isAvailable(element)
}
