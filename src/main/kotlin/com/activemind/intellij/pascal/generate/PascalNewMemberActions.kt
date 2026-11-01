package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFile
import com.intellij.openapi.actionSystem.ActionUpdateThread
import com.intellij.openapi.actionSystem.AnAction
import com.intellij.openapi.actionSystem.AnActionEvent
import com.intellij.openapi.actionSystem.CommonDataKeys
import com.intellij.openapi.actionSystem.PlatformCoreDataKeys
import com.intellij.openapi.project.DumbAware

/**
 * The class the user is acting on, from whichever entry point fired.
 *
 * The dual of [PascalAccessorSelection], which collects *fields*. The two entry points supply
 * different contexts and neither supplies the other's: the Structure View gives `PSI_ELEMENT_ARRAY`
 * and no `PSI_FILE`, the editor gives a file and a caret and no array.
 */
internal object PascalClassSelection {

    fun classFrom(event: AnActionEvent): PascalClassType? =
        fromStructureView(event) ?: fromEditor(event)

    private fun fromStructureView(event: AnActionEvent): PascalClassType? =
        event.getData(PlatformCoreDataKeys.PSI_ELEMENT_ARRAY)
            ?.asSequence()
            ?.mapNotNull { PascalMemberGeneration.classOf(it) }
            ?.firstOrNull()

    /**
     * `Alt+Insert`: the class the caret is inside.
     *
     * Only the enclosing class, never "the first class in the file": adding a member to a class the
     * caret is nowhere near is a surprise, and the Structure View is there for choosing one explicitly.
     */
    private fun fromEditor(event: AnActionEvent): PascalClassType? {
        val file = event.getData(CommonDataKeys.PSI_FILE) as? PascalFile ?: return null
        val editor = event.getData(CommonDataKeys.EDITOR) ?: return null
        val atCaret = file.findElementAt(editor.caretModel.offset) ?: return null
        // `classOf`, not "the enclosing classType": the class's own **name** is a child of the type
        // declaration and not of the `class … end` node, so requiring a `PascalClassType` ancestor
        // found nothing with the caret on `TFattura` — which is exactly where a reader puts it before
        // pressing Alt+Insert.
        return PascalMemberGeneration.classOf(atCaret)
    }
}

/**
 * Add a field or a property from the Structure View and from `Alt+Insert`.
 *
 * Joins the `Pascal.GenerateAccessors` group that 1.12.0 registered in `StructureViewPopupMenu` and
 * `GenerateGroup`, so the three write operations sit together where accessors already are.
 */
abstract class PascalNewMemberActionBase(
    private val kind: PascalNewMemberKind,
) : AnAction(), DumbAware {

    // Nothing in `update` queries an index or resolves anything: safe off the EDT and during indexing.
    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(event: AnActionEvent) {
        event.presentation.isEnabledAndVisible =
            event.project != null && PascalClassSelection.classFrom(event) != null
    }

    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val classType = PascalClassSelection.classFrom(event) ?: return
        PascalMemberGeneration.addMember(project, classType, kind)
    }
}

class PascalNewFieldAction : PascalNewMemberActionBase(PascalNewMemberKind.FIELD)

class PascalNewPropertyAction : PascalNewMemberActionBase(PascalNewMemberKind.PROPERTY_WITH_ACCESSORS)

/** Create a class deriving from the selected one, in a unit of its own. */
class PascalNewDerivedClassAction : AnAction(), DumbAware {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    override fun update(event: AnActionEvent) {
        event.presentation.isEnabledAndVisible = event.project != null && parentOf(event) != null
    }

    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val parent = parentOf(event) ?: return
        PascalMemberGeneration.newDerivedClass(project, parent)
    }

    private fun parentOf(event: AnActionEvent) =
        PascalClassSelection.classFrom(event)?.let { PascalMemberGeneration.declarationOf(it) }
}

/** Override virtual methods of the selected class's ancestors. */
class PascalOverrideMethodsAction : AnAction(), DumbAware {

    override fun getActionUpdateThread(): ActionUpdateThread = ActionUpdateThread.BGT

    // Only "is there a class here": the ancestor walk resolves across units and belongs in
    // `actionPerformed`, not in an update that runs on every menu open.
    override fun update(event: AnActionEvent) {
        event.presentation.isEnabledAndVisible =
            event.project != null && PascalClassSelection.classFrom(event) != null
    }

    override fun actionPerformed(event: AnActionEvent) {
        val project = event.project ?: return
        val classType = PascalClassSelection.classFrom(event) ?: return
        PascalMemberGeneration.overrideMethods(project, classType)
    }
}
