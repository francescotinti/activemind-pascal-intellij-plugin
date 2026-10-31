package com.activemind.intellij.pascal.diagram

import com.intellij.diagram.DiagramBuilder
import com.intellij.diagram.DiagramNode
import com.intellij.diagram.extras.DiagramExtras
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.DataSink
import com.intellij.openapi.actionSystem.PlatformCoreDataKeys
import com.intellij.psi.PsiElement

/**
 * The two actions that make a large diagram readable.
 *
 * `getExtraActions` lands in the diagram's **context menu**, not on its toolbar — the toolbar has its
 * own hook, `getToolbarActionsProvider()`. I described these as toolbar buttons in 1.14.0 and that was
 * simply wrong; they are where a right-click finds them.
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

    /**
     * Publishes the selected classes so the diagram's own right-click menu can host the same
     * **Generate** submenu as the Structure View.
     *
     * Without this the write actions were reachable only through `Uml.NodeIntentions`, which borrows
     * its shortcut from `ShowIntentionActions` — `Alt+Enter` on a selected node. It worked, and nobody
     * would ever find it: the first thing anyone does on a diagram node is right-click. Shipping a
     * feature behind an undiscoverable shortcut is shipping half of it.
     *
     * `PSI_ELEMENT_ARRAY` is the key because it is what the Structure View supplies and therefore what
     * `PascalClassSelection` already reads — so one set of actions serves three surfaces instead of
     * three sets drifting apart. Nothing in the Diagrams plugin publishes it; this is the hook
     * (`UmlFileEditorImpl` consumes it) that lets a provider add to the editor's data context.
     *
     * `lazy` rather than `set`: the value is only computed if some action actually asks, which is the
     * convention the platform's own components follow.
     */
    override fun uiDataSnapshot(
        sink: DataSink,
        nodes: List<DiagramNode<PsiElement>>,
        builder: DiagramBuilder,
    ) {
        super.uiDataSnapshot(sink, nodes, builder)
        sink.lazy(PlatformCoreDataKeys.PSI_ELEMENT_ARRAY) {
            nodes.map { it.identifyingElement }.toTypedArray()
        }
    }
}
