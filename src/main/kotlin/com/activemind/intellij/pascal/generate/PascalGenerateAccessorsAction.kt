package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFieldDecl
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.DefaultActionGroup
import com.intellij.openapi.actionSystem.PlatformCoreDataKeys
import com.intellij.openapi.editor.Editor
import com.intellij.openapi.project.DumbAware
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.TextRange
import com.intellij.psi.util.PsiTreeUtil

/**
 * The fields the user is acting on, collected from whichever entry point fired.
 *
 * The two entry points hand over genuinely different contexts, and neither provides what the other
 * does. The Structure View supplies `PSI_ELEMENT_ARRAY` and **no** `PSI_FILE`; the editor supplies a
 * file and a caret and no element array. Keeping both here means the planner never learns which menu
 * was used.
 */
internal object PascalAccessorSelection {

    fun fieldsFrom(event: AnActionEvent): List<PascalFieldDecl> {
        fromStructureView(event).takeIf { it.isNotEmpty() }?.let { return it }
        return fromEditor(event)
    }

    /**
     * Structure View selection.
     *
     * The array already holds raw PSI: the platform's own walk unwraps the tree node through
     * `StructureViewTreeElement.getValue()`, which for this plugin returns the `PascalFieldDecl`
     * itself. Filtering is not optional, though — selecting a visibility heading yields a
     * `PascalVisibilitySection`, because that is what the group node's value is.
     */
    private fun fromStructureView(event: AnActionEvent): List<PascalFieldDecl> =
        event.getData(PlatformCoreDataKeys.PSI_ELEMENT_ARRAY)
            ?.filterIsInstance<PascalFieldDecl>()
            .orEmpty()

    /** `Alt+Insert`: the field under the caret, or every field the selection touches. */
    private fun fromEditor(event: AnActionEvent): List<PascalFieldDecl> {
        val file = event.getData(CommonDataKeys.PSI_FILE) as? PascalFile ?: return emptyList()
        val editor = event.getData(CommonDataKeys.EDITOR) ?: return emptyList()
        val range = selectedRange(editor)

        return PsiTreeUtil.findChildrenOfType(file, PascalFieldDecl::class.java)
            .filter { it.textRange.intersects(range) }
    }

    private fun selectedRange(editor: Editor): TextRange {
        val selection = editor.selectionModel
        return if (selection.hasSelection()) {
            TextRange(selection.selectionStart, selection.selectionEnd)
        } else {
            // An empty range at the caret still intersects the declaration it sits inside.
            TextRange(editor.caretModel.offset, editor.caretModel.offset)
        }
    }
}

/**
 * Generate accessors for the selected fields (CLAUDE.md §14.4 "Generate property/accessors").
 *
 * The action is deliberately thin: it collects a selection, asks [PascalGenerateAccessors] what to do,
 * and applies the answer. Everything that could be wrong about the generated code is decided in the
 * planner, where it can be tested without a tool window.
 */
abstract class PascalGenerateAccessorsActionBase(
    private val kind: PascalAccessorKind,
) : AnAction(), DumbAware {

    // Nothing here queries an index or resolves a reference, so the work is safe off the EDT and safe
    // during indexing.
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(event: AnActionEvent) {
        event.presentation.isEnabledAndVisible = isApplicable(event)
    }

    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val fields = PascalAccessorSelection.fieldsFrom(event).filter { PascalGenerateAccessors.isEligible(it) }
        val file = fields.firstOrNull()?.containingFile as? PascalFile ?: return

        val plan = PascalGenerateAccessors.plan(fields, kind)

        if (plan.isEmpty) {
            val message = plan.skipped.takeIf { it.isNotEmpty() }?.joinToString("<br>")
                ?: PascalBundle.message("generate.accessors.nothingToDo")
            notify(project, message)
            return
        }

        // Properties that still touch the field would leave the new accessors as dead code. Asked only
        // when the question has a subject, so the common case stays instant, and folded into the SAME
        // plan when accepted — one command, one undo, one decision.
        val routing = PascalGenerateAccessors.routingCandidates(fields, kind)
        val finalPlan = if (routing.isEmpty()) {
            plan
        } else {
            val dialog = PascalRoutePropertiesDialog(project, routing)
            // Cancel means cancel: the OK button says Generate, so nothing is written either way.
            if (!dialog.showAndGet()) return
            if (dialog.shouldRoute()) plan.copy(edits = plan.edits + routing.map { it.edit }) else plan
        }

        PascalAccessorWriter.apply(project, file, finalPlan)

        if (plan.skipped.isNotEmpty()) notify(project, plan.skipped.joinToString("<br>"))
    }

    private fun isApplicable(event: AnActionEvent): Boolean {
        if (event.project == null) return false
        return PascalAccessorSelection.fieldsFrom(event).any(PascalGenerateAccessors::isEligible)
    }

    private fun notify(project: Project, message: String) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Object Pascal")
            .createNotification(PascalBundle.message("generate.accessors.title"), message, NotificationType.INFORMATION)
            .notify(project)
    }
}

class PascalGenerateGettersAction :
    PascalGenerateAccessorsActionBase(PascalAccessorKind.GETTERS)

class PascalGenerateSettersAction :
    PascalGenerateAccessorsActionBase(PascalAccessorKind.SETTERS)

class PascalGenerateGettersSettersAction :
    PascalGenerateAccessorsActionBase(PascalAccessorKind.GETTERS_AND_SETTERS)

class PascalGenerateGettersSettersPropertiesAction :
    PascalGenerateAccessorsActionBase(PascalAccessorKind.GETTERS_SETTERS_PROPERTIES)

/**
 * The "Generate" submenu.
 *
 * It hides itself rather than greying out, because it appears in menus shared with every other
 * language: a Pascal-only entry on a Java file would be noise.
 * `ActionGroup.hideIfNoVisibleChildren` no longer exists on 2026.2, so visibility is decided here.
 *
 * Shown when **either** family applies: the accessor items need a selected field, while the new-member
 * items need only a class. Testing for a field alone — which is what this did until the write actions
 * joined the group — hid "New Field" exactly when it was most wanted, on a class with no fields yet.
 *
 * The action id stays `Pascal.GenerateAccessors` although the group now does more than accessors.
 * An action id is what a user's custom keymap refers to, and renaming it to read better here would
 * silently drop their shortcut.
 */
class PascalGenerateAccessorsGroup : DefaultActionGroup(), DumbAware {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(event: AnActionEvent) {
        val hasField = PascalAccessorSelection.fieldsFrom(event).any(PascalGenerateAccessors::isEligible)
        val hasClass = PascalClassSelection.classFrom(event) != null
        event.presentation.isEnabledAndVisible = event.project != null && (hasField || hasClass)
    }
}
