package com.activemind.intellij.pascal.diagram

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.generate.PascalMemberGeneration
import com.activemind.intellij.pascal.generate.PascalNewMemberKind
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.diagram.DiagramBuilder
import com.intellij.diagram.DiagramNode
import com.intellij.diagram.actions.DiagramNodeIntentionAction
import com.intellij.icons.AllIcons
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.psi.PsiElement
import javax.swing.Icon

/**
 * Writing Pascal from the canvas: the other half of a two-way tool.
 *
 * All three actions share one shape, and `isUndoable = false` is the load-bearing part of it.
 * `DiagramAction.isUndoable` returns **true** by default, and `actionPerformed` then wraps the action
 * in `WriteCommandAction.writeCommandAction(project)` *and* runs the preparation step inside a
 * `ReadAction`. Both are wrong here: a modal dialog must not be shown under a read action, and the
 * write command has to open *after* the dialog closes so that one `Ctrl+Z` undoes exactly the
 * generation and not the act of being asked. So the platform is told not to wrap, and
 * [PascalMemberGeneration] opens the command itself.
 *
 * The same `isUndoable = false` applies to the collapse actions for a different reason: those change
 * nothing at all, and a presentation toggle has no business taking a write lock or an undo slot.
 */
internal abstract class PascalDiagramWriteAction(
    text: String,
    description: String,
    icon: Icon,
) : DiagramNodeIntentionAction<PsiElement>(text, description, icon) {

    final override fun isUndoable(event: AnActionEvent): Boolean = false

    final override fun isAvailable(node: DiagramNode<PsiElement>?): Boolean =
        PascalMemberGeneration.classOf(node?.identifyingElement) != null
}

/** Add a field to the class under the pointer. */
internal class PascalDiagramNewFieldAction : PascalDiagramWriteAction(
    PascalBundle.message("diagram.action.newField.text"),
    PascalBundle.message("diagram.action.newField.description"),
    AllIcons.Nodes.Field,
) {
    override fun perform(node: DiagramNode<PsiElement>?, builder: DiagramBuilder?) {
        val classType = PascalMemberGeneration.classOf(node?.identifyingElement) ?: return
        val project = builder?.project ?: return
        PascalMemberGeneration.addMember(project, classType, PascalNewMemberKind.FIELD)
            ?.let { refresh(builder) }
    }
}

/** Add a property with its accessors — the 1.12.0 generation, reached from the canvas. */
internal class PascalDiagramNewPropertyAction : PascalDiagramWriteAction(
    PascalBundle.message("diagram.action.newProperty.text"),
    PascalBundle.message("diagram.action.newProperty.description"),
    AllIcons.Nodes.Property,
) {
    override fun perform(node: DiagramNode<PsiElement>?, builder: DiagramBuilder?) {
        val classType = PascalMemberGeneration.classOf(node?.identifyingElement) ?: return
        val project = builder?.project ?: return
        PascalMemberGeneration.addMember(project, classType, PascalNewMemberKind.PROPERTY_WITH_ACCESSORS)
            ?.let { refresh(builder) }
    }
}

/** Create a class deriving from this one, and put it on the canvas. */
internal class PascalDiagramNewDerivedClassAction : PascalDiagramWriteAction(
    PascalBundle.message("diagram.action.newDerivedClass.text"),
    PascalBundle.message("diagram.action.newDerivedClass.description"),
    AllIcons.Nodes.Class,
) {
    override fun perform(node: DiagramNode<PsiElement>?, builder: DiagramBuilder?) {
        val classType = PascalMemberGeneration.classOf(node?.identifyingElement) ?: return
        val parent = PascalMemberGeneration.declarationOf(classType) ?: return
        val project = builder?.project ?: return

        val created: PascalTypeDecl = PascalMemberGeneration.newDerivedClass(project, parent) ?: return

        // The new class is why the user opened this menu, so it goes on the canvas rather than waiting
        // for the next refresh to find it.
        (builder.dataModel as? PascalDiagramDataModel)?.addElement(created)
        refresh(builder)
    }
}

/** Override ancestor methods of the class under the pointer. */
internal class PascalDiagramOverrideMethodsAction : PascalDiagramWriteAction(
    PascalBundle.message("diagram.action.overrideMethods.text"),
    PascalBundle.message("diagram.action.overrideMethods.description"),
    AllIcons.General.OverridingMethod,
) {
    override fun perform(node: DiagramNode<PsiElement>?, builder: DiagramBuilder?) {
        val classType = PascalMemberGeneration.classOf(node?.identifyingElement) ?: return
        val project = builder?.project ?: return
        PascalMemberGeneration.overrideMethods(project, classType)
            ?.let { refresh(builder) }
    }
}

/**
 * After writing code: reload the model, and recompute what the nodes contain.
 *
 * `withDataReload` alone is not enough. A new field changes a node's **contents**, and the contents —
 * and therefore the node's size — are recomputed only when asked, which is the same trap that made
 * 1.14.0's collapse actions look dead. The layout is left alone: a new member should not rearrange the
 * diagram the reader is looking at.
 */
private fun refresh(builder: DiagramBuilder) {
    builder.queryUpdate()
        .withDataReload()
        .withPresentationUpdate()
        .withAllNodeSizeUpdate()
        .run()
}
