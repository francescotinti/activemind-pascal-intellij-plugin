package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.diagram.DiagramAction
import com.intellij.diagram.DiagramBuilder
import com.intellij.diagram.DiagramNode
import com.intellij.diagram.actions.DiagramNodeIntentionAction
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.AnActionEvent
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.PsiElement

/**
 * Redraws a diagram whose node **contents** changed.
 *
 * `DiagramUpdateService.updateNodePresentations` was the first attempt and it does nothing visible: it
 * refreshes a node's text and icons, not which items the node contains. Changing what a node shows
 * changes its **size**, and the size is recomputed only on request — which is why 1.14.0's collapse
 * actions appeared to be dead when clicked.
 *
 * The platform's own `UmlCategorySwitcher` does exactly this after toggling a category, which is the
 * same operation: `withPresentationUpdate()` plus a node-size update. [relayout] is asked for only by
 * collapse-all and expand-all — once every node has shrunk, the old spacing is mostly empty space, and
 * compacting it is the point. A single folded class is left where it is, because having the whole
 * diagram jump to fold one box is worse than the gap.
 */
private fun redraw(builder: DiagramBuilder, node: DiagramNode<PsiElement>?, relayout: Boolean) {
    builder.queryUpdate()
        .withPresentationUpdate()
        .let { if (node != null) it.withNodeSizeUpdate(node) else it.withAllNodeSizeUpdate() }
        .withRelayoutIf(relayout)
        .run()
}

/**
 * Hiding the inside of a class, so the diagram is about the hierarchy again.
 *
 * A fully expanded diagram shows every field, property and method of every class, which stops being
 * readable at about the fourth node — and the question a class diagram is opened for is usually "what
 * is here and how does it fit together", not "what does each class contain". These three actions make
 * that switchable: one class at a time from the node itself, or all of them from the toolbar.
 *
 * None of them edits anything. Collapsing is presentation state on the data model, so it costs one
 * `updateNodePresentations` and never a relayout: the diagram does not jump around when a class is
 * folded.
 *
 * The platform's `Uml.CollapseNodes` is a different thing and deliberately not used — it collapses a
 * *container* node into one box, which is for providers whose nodes nest (a package holding classes).
 * Pascal classes do not nest, and `canCollapse` is correspondingly false.
 */
internal class PascalToggleClassBodyAction : DiagramNodeIntentionAction<PsiElement>(
    PascalBundle.message("diagram.action.toggleBody.text"),
    PascalBundle.message("diagram.action.toggleBody.description"),
    AllIcons.Actions.Collapseall,
) {

    /**
     * Nothing is edited, so the platform must not open a write command.
     *
     * `DiagramAction.isUndoable` returns true by default and `actionPerformed` wraps accordingly: 1.14.0
     * shipped these three taking a write lock and an undo slot to hide some rows. Folding a class is not
     * a change to the code and has no business on the editor's undo stack.
     */
    override fun isUndoable(event: AnActionEvent): Boolean = false

    override fun isAvailable(node: DiagramNode<PsiElement>?): Boolean =
        node?.identifyingElement is PascalTypeDecl

    /**
     * The model comes from the builder, and is never cached on the action.
     *
     * One action instance serves every diagram the provider opens, so holding a model here would make
     * collapsing a class in one diagram collapse it in another.
     */
    override fun perform(node: DiagramNode<PsiElement>?, builder: DiagramBuilder?) {
        val model = builder?.dataModel as? PascalDiagramDataModel ?: return
        val element = node?.identifyingElement ?: return
        model.setCollapsed(element, !model.isCollapsed(element))
        redraw(builder, node, relayout = false)
    }
}

/** Collapse every class on the canvas, including ones a later refresh adds. */
internal class PascalCollapseAllClassesAction : DiagramAction(
    { PascalBundle.message("diagram.action.collapseAll.text") },
    { PascalBundle.message("diagram.action.collapseAll.description") },
    AllIcons.Actions.Collapseall,
) {

    override fun perform(event: AnActionEvent) {
        val builder = getBuilder(event) ?: return
        val model = builder.dataModel as? PascalDiagramDataModel ?: return
        model.collapseAll()
        redraw(builder, node = null, relayout = true)
    }

    override fun update(event: AnActionEvent) {
        super.update(event)
        event.presentation.isEnabledAndVisible = modelOf(event)?.isEverythingCollapsed == false
    }

    /** Presentation only: see the note on [PascalToggleClassBodyAction.isUndoable]. */
    override fun isUndoable(event: AnActionEvent): Boolean = false

    override fun getActionName(): String = PascalBundle.message("diagram.action.collapseAll.text")
}

/** Show the members again, on every class. */
internal class PascalExpandAllClassesAction : DiagramAction(
    { PascalBundle.message("diagram.action.expandAll.text") },
    { PascalBundle.message("diagram.action.expandAll.description") },
    AllIcons.Actions.Expandall,
) {

    override fun perform(event: AnActionEvent) {
        val builder = getBuilder(event) ?: return
        val model = builder.dataModel as? PascalDiagramDataModel ?: return
        model.expandAll()
        redraw(builder, node = null, relayout = true)
    }

    override fun update(event: AnActionEvent) {
        super.update(event)
        event.presentation.isEnabledAndVisible = modelOf(event) != null
    }

    /** Presentation only: see the note on [PascalToggleClassBodyAction.isUndoable]. */
    override fun isUndoable(event: AnActionEvent): Boolean = false

    override fun getActionName(): String = PascalBundle.message("diagram.action.expandAll.text")
}

/** Shared by the two toolbar actions: the Pascal data model behind this event, or null. */
private fun modelOf(event: AnActionEvent): PascalDiagramDataModel? =
    DiagramAction.getDataModel(event) as? PascalDiagramDataModel
