package com.activemind.intellij.pascal.generate

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.inspections.PascalUnitProvider
import com.activemind.intellij.pascal.project.PascalProjectScaffold
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.ide.fileTemplates.FileTemplateManager
import com.intellij.ide.fileTemplates.FileTemplateUtil
import com.intellij.openapi.command.WriteCommandAction
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil
import java.util.Properties

internal data class PascalNewClassRequest(val className: String, val unitName: String)

/** Either the class that now exists, or why nothing was written. */
internal sealed interface PascalNewClassResult {
    data class Created(val declaration: PascalTypeDecl) : PascalNewClassResult
    data class Refused(val reason: String) : PascalNewClassResult
}

/**
 * Creating a class that derives from an existing one, in a unit of its own.
 *
 * One unit per class, next to the parent's file — the convention in the code this was designed against
 * (`UFattura.pas` declares `TFattura`) and the user's decision. That choice removes the hardest part of
 * the problem: there is no existing `type` section to find an insertion point in, and no existing
 * `uses` clause to extend, so the whole interface is written in one go by [PascalNewUnitText].
 *
 * `PascalUsesInsertion.addUnit` is deliberately **not** used. It extends an existing clause through a
 * PSI mutation, which cannot be mixed with offset-based document edits without a commit in between; and
 * here there is no clause to extend. It remains the right function for adding an import to a file that
 * already exists.
 *
 * Either the file and its contents are both written, or nothing is: a unit created and then left
 * without its class would be worse than a refusal, because it compiles and means nothing.
 */
internal object PascalNewClass {


    /** `TFatturaPro` → `UFatturaPro`, the naming in the project this was designed against. */
    fun suggestUnitName(className: String): String {
        val bare = className.removePrefix("T").removePrefix("t").ifEmpty { className }
        return PascalProjectScaffold.identifierFor("U$bare")
    }

    fun create(
        project: Project,
        parent: PascalTypeDecl,
        request: PascalNewClassRequest,
    ): PascalNewClassResult {
        val className = request.className.trim()
        val unitName = request.unitName.trim()
        val parentName = parent.name ?: return refuse(Refusal.NO_PARENT_NAME, "")

        if (!PascalIdentifiers.isValidIdentifier(className)) return refuse(Refusal.INVALID_CLASS_NAME, className)
        if (!PascalIdentifiers.isValidIdentifier(unitName)) return refuse(Refusal.INVALID_UNIT_NAME, unitName)

        val directory = parent.containingFile?.containingDirectory
            ?: return refuse(Refusal.NO_DIRECTORY, unitName)
        val fileName = "$unitName.pas"
        // Case-insensitively, and on Linux that is not pedantry: `PsiDirectory.findFile` matches the
        // filesystem's rules, so it would happily report `UFatturaPro.pas` as free next to an existing
        // `ufatturapro.pas` — and Free Pascal resolves units without regard to case, so the two would
        // be the same unit declared twice. A test caught this; a user would have caught it as a build
        // that stopped working for no visible reason.
        val existing = directory.files.firstOrNull { it.name.toPascalKey() == fileName.toPascalKey() }
        if (existing != null) return refuse(Refusal.FILE_EXISTS, existing.name)

        // Read before the write: the parent's unit name comes from a stub index, and asking for it
        // inside the write command would be a lookup under a write lock for no reason.
        val parentUnit = PascalUnitProvider.declaringUnitName(parent)?.takeIf { it != unitName }

        var created: PascalTypeDecl? = null
        WriteCommandAction.runWriteCommandAction(
            project,
            PascalBundle.message("generate.newClass.title"),
            null,
            {
                val template = FileTemplateManager.getInstance(project).getInternalTemplate(com.activemind.intellij.pascal.lang.PascalFileTemplates.unit(project))
                val properties = Properties().apply { setProperty("NAME", unitName) }
                // `createFromTemplate`, never `FileTemplate.getText()`: the latter leaves undefined
                // Velocity references alone, and every `{$mode …}` in these templates is one, so the
                // cheaper call writes `{ objfpc}{+}` into the file (PascalFileTemplatesTest records it).
                val file = FileTemplateUtil.createFromTemplate(template, unitName, properties, directory) as? PsiFile
                    ?: return@runWriteCommandAction

                val offset = interfaceKeywordEnd(file) ?: return@runWriteCommandAction
                val document = file.fileDocument
                document.insertString(offset, PascalNewUnitText.interfaceBlock(parentUnit, className, parentName))
                PsiDocumentManager.getInstance(project).commitDocument(document)

                created = PsiTreeUtil.findChildrenOfType(file, PascalTypeDecl::class.java)
                    .firstOrNull { it.name == className }
            },
            // No file is passed: the one being written does not exist yet when the command opens.
        )

        return created?.let { PascalNewClassResult.Created(it) } ?: refuse(Refusal.NOT_WRITTEN, fileName)
    }

    /** Right after the `interface` token, which is the only legal place for a `uses` clause. */
    private fun interfaceKeywordEnd(file: PsiFile): Int? {
        if (file !is PascalFile) return null
        val section = PsiTreeUtil.findChildOfType(file, PascalInterfaceSection::class.java) ?: return null
        return section.firstChild?.textRange?.endOffset
    }

    /** Reasons come from literal bundle keys; see the same note on [PascalAddMember]. */
    private fun refuse(reason: Refusal, name: String): PascalNewClassResult.Refused =
        PascalNewClassResult.Refused(
            when (reason) {
                Refusal.INVALID_CLASS_NAME -> PascalBundle.message("generate.newClass.refuse.invalidClassName", name)
                Refusal.INVALID_UNIT_NAME -> PascalBundle.message("generate.newClass.refuse.invalidUnitName", name)
                Refusal.FILE_EXISTS -> PascalBundle.message("generate.newClass.refuse.fileExists", name)
                Refusal.NO_DIRECTORY -> PascalBundle.message("generate.newClass.refuse.noDirectory", name)
                Refusal.NO_PARENT_NAME -> PascalBundle.message("generate.newClass.refuse.noParentName")
                Refusal.NOT_WRITTEN -> PascalBundle.message("generate.newClass.refuse.notWritten", name)
            },
        )

    private enum class Refusal {
        INVALID_CLASS_NAME, INVALID_UNIT_NAME, FILE_EXISTS, NO_DIRECTORY, NO_PARENT_NAME, NOT_WRITTEN
    }
}
