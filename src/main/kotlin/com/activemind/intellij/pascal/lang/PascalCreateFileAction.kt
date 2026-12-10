package com.activemind.intellij.pascal.lang

import com.activemind.intellij.pascal.PascalBundle
import com.intellij.ide.actions.CreateFileFromTemplateAction
import com.intellij.ide.actions.CreateFileFromTemplateDialog
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDirectory

/**
 * File | New | Object Pascal File (CLAUDE.md §13.1).
 *
 * Three skeletons rather than one empty file: a unit whose name must match its file, a program with a
 * main block, and an include fragment. In a Free Pascal project each carries `{$mode objfpc}` (a Blaise project
 * gets skeletons without it, [PascalFileTemplates]), because the compiler's default
 * mode is neither of the two dialects this plugin targets, and a skeleton that silently picks the wrong
 * one teaches the wrong thing on the first file someone creates.
 */
class PascalCreateFileAction : CreateFileFromTemplateAction() {

    override fun buildDialog(project: Project, directory: PsiDirectory, builder: CreateFileFromTemplateDialog.Builder) {
        builder
            .setTitle(PascalBundle.message("action.newFile.title"))
            .addKind(PascalBundle.message("action.newFile.unit"), PascalIcons.FILE, PascalFileTemplates.unit(project))
            .addKind(PascalBundle.message("action.newFile.program"), PascalIcons.FILE, PascalFileTemplates.program(project))
            .addKind(PascalBundle.message("action.newFile.include"), PascalIcons.FILE, "Pascal Include")
    }

    override fun getActionName(directory: PsiDirectory, newName: String, templateName: String): String =
        PascalBundle.message("action.newFile.title")
}
