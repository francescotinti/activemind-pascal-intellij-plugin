package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.diagram.DiagramAction
import com.intellij.diagram.DiagramBuilder
import com.intellij.diagram.DiagramNode
import com.intellij.diagram.actions.DiagramNodeIntentionAction
import com.intellij.diagram.util.DiagramUpdateService
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.AnActionEvent
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.psi.PsiElement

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
        DiagramUpdateService.getInstance().updateNodePresentations(builder)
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
        DiagramUpdateService.getInstance().updateNodePresentations(builder)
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
        DiagramUpdateService.getInstance().updateNodePresentations(builder)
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
