package com.activemind.intellij.pascal.diagram

import com.intellij.diagram.extras.DiagramExtras
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.psi.PsiElement

/**
 * The two toolbar buttons that make a large diagram readable.
 *
 * `getExtraActions` is the only hook used. Everything else `DiagramExtras` offers — a custom layouter,
 * a drag-and-drop provider, an edge editor — is left at the platform's default, because the platform's
 * default is better than anything written here would be.
 *
 * `isExpandCollapseActionsImplemented()` stays false on purpose: that flag enables the platform's
 * `Uml.CollapseNodes`, which folds a *container* node into one box. Pascal classes do not contain each
 * other, so those actions would appear and do nothing. Hiding a class's members is a different
 * operation and has its own actions.
 */
internal class PascalDiagramExtras : DiagramExtras<PsiElement>() {

    override fun getExtraActions(): List<AnAction> = listOf(
        PascalCollapseAllClassesAction(),
        PascalExpandAllClassesAction(),
    )
}
