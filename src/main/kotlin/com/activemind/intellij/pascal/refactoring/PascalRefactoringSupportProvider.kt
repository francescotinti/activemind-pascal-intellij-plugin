package com.activemind.intellij.pascal.refactoring

import com.intellij.lang.refactoring.RefactoringSupportProvider
import com.intellij.psi.PsiElement
import com.intellij.refactoring.RefactoringActionHandler

/** Registers the Pascal refactorings the platform should offer. */
class PascalRefactoringSupportProvider : RefactoringSupportProvider() {

    override fun getIntroduceVariableHandler(): RefactoringActionHandler = PascalIntroduceVariableHandler()

    /** Rename is already supported through the named-element PSI, so it needs no extra opt-in here. */
    override fun isMemberInplaceRenameAvailable(element: PsiElement, context: PsiElement?): Boolean = true

    /** Safe Delete: the platform asks here before offering it; the rules are in [PascalSafeDeleteSupport]. */
    override fun isSafeDeleteAvailable(element: PsiElement): Boolean = PascalSafeDeleteSupport.isAvailable(element)
}
