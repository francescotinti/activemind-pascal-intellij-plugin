package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalClassType
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.intellij.notification.NotificationGroupManager
import com.intellij.notification.NotificationType
import com.intellij.openapi.project.Project
import com.intellij.psi.util.PsiTreeUtil

/**
 * Dialog, plan, write — in one place, because it has three entry points.
 *
 * The diagram, the Structure View and `Alt+Insert` all ask for the same three things, and each of them
 * would otherwise carry its own copy of "show the dialog, then plan, then write, then say why not". Three
 * copies is three chances for one of them to forget the refusal message, which is the part a user needs
 * when nothing happens.
 *
 * The write command is opened here rather than by the platform. The diagram's own
 * `DiagramActionWithPreparation` would wrap `execute` in one — but it runs `prepare` inside a
 * `ReadAction`, and a modal dialog under a read action blocks the EDT while holding the lock. So the
 * dialog comes first, outside any lock, and the write command is ours.
 */
internal object PascalMemberGeneration {

    /** The class a member would be added to, from any element inside it. */
    fun classOf(element: Any?): PascalClassType? {
        val psi = element as? com.intellij.psi.PsiElement ?: return null
        val declaration = psi as? PascalTypeDecl ?: PsiTreeUtil.getParentOfType(psi, PascalTypeDecl::class.java)
        val fromDeclaration = declaration?.typeRef?.classType
        val enclosing = fromDeclaration ?: PsiTreeUtil.getParentOfType(psi, PascalClassType::class.java)
        return enclosing?.takeIf { it.helperSuffix == null && isPlainClass(it) }
    }

    /** The type declaration that owns [classType], which is what names it. */
    fun declarationOf(classType: PascalClassType): PascalTypeDecl? =
        PsiTreeUtil.getParentOfType(classType, PascalTypeDecl::class.java)

    /**
     * Adds a field or a property. Returns the file it wrote to, or null when nothing was written.
     *
     * A refusal is reported in a balloon rather than swallowed: a generator that silently does nothing
     * is indistinguishable from a broken one.
     */
    fun addMember(project: Project, classType: PascalClassType, kind: PascalNewMemberKind): PascalFile? {
        val className = declarationOf(classType)?.name ?: return null
        val file = classType.containingFile as? PascalFile ?: return null

        val dialog = PascalNewMemberDialog(project, className, kind)
        if (!dialog.showAndGet()) return null

        val plan = PascalAddMember.plan(classType, dialog.request(), kind)
        if (plan.isEmpty) {
            notify(project, titleFor(kind), plan.skipped.joinToString("<br>").ifEmpty {
                PascalBundle.message("generate.member.nothingToDo")
            })
            return null
        }

        PascalAccessorWriter.apply(project, file, plan, titleFor(kind))
        return file
    }

    /**
     * Overrides ancestor methods. Returns the file it wrote to, or null when nothing was written.
     *
     * The candidate walk happens before the dialog and outside any write action: it resolves ancestors
     * across units and loads their ASTs to read directives, which is read work, and the dialog needs the
     * list to exist before it opens.
     */
    fun overrideMethods(project: Project, classType: PascalClassType): PascalFile? {
        val className = declarationOf(classType)?.name ?: return null
        val file = classType.containingFile as? PascalFile ?: return null
        val title = PascalBundle.message("generate.override.title")

        val candidates = PascalOverrideMethods.candidates(classType)
        if (candidates.items.isEmpty()) {
            notify(project, title, candidates.notes.joinToString("<br>").ifEmpty {
                PascalBundle.message("generate.override.nothingToDo", className)
            })
            return null
        }

        val dialog = PascalOverrideMethodsDialog(project, className, candidates)
        if (!dialog.showAndGet()) return null

        val plan = PascalOverrideMethods.plan(classType, dialog.selected())
        if (plan.isEmpty) {
            notify(project, title, plan.skipped.joinToString("<br>").ifEmpty {
                PascalBundle.message("generate.override.nothingToDo", className)
            })
            return null
        }

        PascalAccessorWriter.apply(project, file, plan, title)
        return file
    }

    /** Creates a class deriving from [parent]. Returns the new declaration, or null. */
    fun newDerivedClass(project: Project, parent: PascalTypeDecl): PascalTypeDecl? {
        val parentName = parent.name ?: return null

        val dialog = PascalNewClassDialog(project, parentName)
        if (!dialog.showAndGet()) return null

        return when (val result = PascalNewClass.create(project, parent, dialog.request())) {
            is PascalNewClassResult.Created -> result.declaration
            is PascalNewClassResult.Refused -> {
                notify(project, PascalBundle.message("generate.newClass.title"), result.reason)
                null
            }
        }
    }

    private fun titleFor(kind: PascalNewMemberKind): String = when (kind) {
        PascalNewMemberKind.FIELD -> PascalBundle.message("generate.member.field.title")
        PascalNewMemberKind.PROPERTY_WITH_ACCESSORS -> PascalBundle.message("generate.member.property.title")
    }

    private fun isPlainClass(classType: PascalClassType): Boolean =
        PascalClassSections.kindToken(classType)?.node?.elementType ==
            com.activemind.intellij.pascal.psi.PascalTypes.CLASS

    private fun notify(project: Project, title: String, message: String) {
        NotificationGroupManager.getInstance()
            .getNotificationGroup("Object Pascal")
            .createNotification(title, message, NotificationType.INFORMATION)
            .notify(project)
    }
}
