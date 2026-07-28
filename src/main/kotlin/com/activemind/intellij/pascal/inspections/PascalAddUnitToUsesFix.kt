package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.index.PascalConstantIndex
import com.activemind.intellij.pascal.index.PascalDeclarationVisibility
import com.activemind.intellij.pascal.index.PascalRoutineIndex
import com.activemind.intellij.pascal.index.PascalTypeIndex
import com.activemind.intellij.pascal.index.PascalUnitIndex
import com.activemind.intellij.pascal.lang.PascalFileType
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.activemind.intellij.pascal.resolve.PascalIncludes
import com.activemind.intellij.pascal.psi.PascalUsesClause
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.codeInspection.LocalQuickFix
import com.intellij.codeInspection.ProblemDescriptor
import com.intellij.openapi.project.DumbService
import com.intellij.openapi.project.Project
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiFileFactory
import com.intellij.psi.StubBasedPsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.stubs.StubIndexKey
import com.intellij.psi.util.PsiTreeUtil

/**
 * Finds which unit declares a name (CLAUDE.md §17.3, §14.4 "Add missing unit to uses").
 *
 * Only possible now that declarations are indexed: before, answering "who declares `TStringList`?" meant
 * parsing every file in the project, which is exactly the kind of scan §12.5 forbids.
 *
 * Candidates are restricted to declarations that are **interface-visible**, because importing a unit does
 * not grant access to its `implementation` section (§12.2). Offering a unit that would not actually help
 * is worse than offering nothing.
 */
object PascalUnitProvider {

    @Suppress("UNCHECKED_CAST")
    private val INDEXES: List<StubIndexKey<String, PsiElement>> = listOf(
        PascalTypeIndex.KEY as StubIndexKey<String, PsiElement>,
        PascalRoutineIndex.KEY as StubIndexKey<String, PsiElement>,
        PascalConstantIndex.KEY,
    )

    /** Units declaring [name] publicly, excluding those the file already imports. */
    fun unitsDeclaring(name: String, file: PascalFile): List<String> {
        val project = file.project
        if (DumbService.isDumb(project)) return emptyList()

        val scope = GlobalSearchScope.allScope(project)
        val already = importedUnitKeys(file)
        val ownUnit = PsiTreeUtil.findChildOfType(file, PascalUnitHeader::class.java)?.name?.toPascalKey()

        return INDEXES
            .flatMap { key ->
                StubIndex.getElements(key, name.toPascalKey(), project, scope, PsiElement::class.java)
            }
            .filter { PascalDeclarationVisibility.isInterfaceVisible(it) }
            .mapNotNull { declaringUnitName(it) }
            .distinct()
            .filter { it.toPascalKey() != ownUnit && it.toPascalKey() !in already }
            .sorted()
    }

    /**
     * The unit name a declaration belongs to, read from its file's `unit` header.
     *
     * Taken from the header rather than the file name: they may legitimately differ for a namespaced unit,
     * and it is the header that a `uses` clause must name.
     */
    fun declaringUnitName(declaration: PsiElement): String? {
        val file = declaration.containingFile as? PascalFile ?: return null
        val owner = if (isFragment(file)) PascalIncludes.declaringUnit(file) ?: return null else file
        return unitNameOf(owner)
    }

    /**
     * The unit's name, read from its stub rather than by parsing it.
     *
     * The obvious implementation — find the `unit` header in the PSI — loads the file's whole AST, and
     * this runs once per candidate offered by library completion. Against the RTL that meant parsing
     * files of a quarter of a megabyte while the user typed. Worse, forcing the AST is what surfaced a
     * stale stub tree as `Stub count doesn't match stubbed node length`, thrown from inside a completion
     * contributor, which took the entire completion session with it.
     *
     * A keyed stub lookup answers the same question without a parse. It is keyed on the file name
     * because that is what Free Pascal resolves units by, and the declared name is then read from the
     * stub, so the casing shown is the one the author wrote. A unit whose header disagrees with its file
     * name — legal only for a namespaced unit — falls back to the file name, which is still what a
     * `uses` clause has to say.
     */
    private fun unitNameOf(file: PascalFile): String? {
        val virtualFile = file.viewProvider.virtualFile ?: return null
        val fileName = virtualFile.nameWithoutExtension
        if (DumbService.isDumb(file.project)) return fileName

        return StubIndex.getElements(
            PascalUnitIndex.KEY,
            fileName.toPascalKey(),
            file.project,
            GlobalSearchScope.fileScope(file.project, virtualFile),
            PascalUnitHeader::class.java,
        ).firstOrNull()?.name ?: fileName
    }

    /** A fragment is an include: it declares no unit of its own, so its owner is whoever includes it. */
    private fun isFragment(file: PascalFile): Boolean =
        file.viewProvider.virtualFile?.extension.equals("inc", ignoreCase = true)

    private fun importedUnitKeys(file: PascalFile): Set<String> =
        PsiTreeUtil.findChildrenOfType(file, PascalUsesClause::class.java)
            .flatMap { PsiTreeUtil.findChildrenOfType(it, com.activemind.intellij.pascal.psi.PascalUsesItem::class.java) }
            .map { it.text.trim().substringBefore(' ').toPascalKey() }
            .toSet()
}

/**
 * Adds a unit to the `uses` clause (CLAUDE.md §17.3).
 *
 * Writes into the **interface** `uses` when there is one, because a name used in the interface section
 * cannot be satisfied by an implementation import. Creates the clause when the file has none.
 */
class PascalAddUnitToUsesFix(private val unitName: String) : LocalQuickFix {

    override fun getFamilyName(): String = PascalBundle.message("inspection.addUnit.family")

    override fun getName(): String = PascalBundle.message("inspection.addUnit.fix", unitName)

    override fun applyFix(project: Project, descriptor: ProblemDescriptor) {
        val file = descriptor.psiElement?.containingFile as? PascalFile ?: return
        PascalUsesInsertion.addUnit(file, unitName)
    }
}

/**
 * Writing a unit into a `uses` clause (CLAUDE.md §17.3).
 *
 * Shared by the quick fix and by completion, which offers standard-library names that are not imported
 * yet and must import them when one is chosen. One implementation because there is one correct answer
 * to where the clause goes, and two copies of it would drift.
 */
object PascalUsesInsertion {

    /** Whether [file] already imports [unitName], under any casing. */
    fun alreadyImports(file: PascalFile, unitName: String): Boolean =
        PsiTreeUtil.findChildrenOfType(file, PascalUsesClause::class.java)
            .flatMap { PsiTreeUtil.findChildrenOfType(it, com.activemind.intellij.pascal.psi.PascalUsesItem::class.java) }
            .any { it.text.trim().substringBefore(' ').toPascalKey() == unitName.toPascalKey() }

    /**
     * Adds [unitName] to the file's `uses`, creating the clause when there is none.
     *
     * Writes into the **interface** clause when the file has one, because a name used in the interface
     * section cannot be satisfied by an implementation import.
     */
    fun addUnit(file: PascalFile, unitName: String) {
        if (alreadyImports(file, unitName)) return

        val project = file.project
        val existing = PsiTreeUtil.findChildrenOfType(file, PascalUsesClause::class.java)
            .firstOrNull { clause ->
                PsiTreeUtil.getParentOfType(clause, PascalInterfaceSection::class.java) != null
            }
            ?: PsiTreeUtil.findChildOfType(file, PascalUsesClause::class.java)

        if (existing != null) {
            appendTo(existing, project, unitName)
        } else {
            insertNewClause(file, project, unitName)
        }
    }

    private fun appendTo(clause: PascalUsesClause, project: Project, unitName: String) {
        val updated = clause.text.trimEnd().removeSuffix(";") + ", $unitName;"
        val replacement = parseFragment(project, "unit Dummy;\ninterface\n$updated\nimplementation\nend.")
            ?.let { PsiTreeUtil.findChildOfType(it, PascalUsesClause::class.java) } ?: return
        clause.replace(replacement)
    }

    /**
     * Puts a new clause immediately after the file's header, which is the only place it is legal.
     *
     * All three header kinds are considered: a `program` has a `programHeader`, not a `unitHeader`, and
     * looking only for the latter meant the fix silently did nothing on exactly the files most likely to
     * have no `uses` clause yet.
     */
    private fun insertNewClause(file: PascalFile, project: Project, unitName: String) {
        val anchor = PsiTreeUtil.findChildOfType(file, PascalInterfaceSection::class.java)
            ?: PsiTreeUtil.findChildOfType(file, PascalUnitHeader::class.java)
            ?: PsiTreeUtil.findChildOfType(file, com.activemind.intellij.pascal.psi.PascalProgramHeader::class.java)
            ?: PsiTreeUtil.findChildOfType(file, com.activemind.intellij.pascal.psi.PascalLibraryHeader::class.java)
            ?: return
        val fragment = parseFragment(project, "unit Dummy;\ninterface\nuses\n  $unitName;\nimplementation\nend.")
            ?: return
        val clause = PsiTreeUtil.findChildOfType(fragment, PascalUsesClause::class.java) ?: return

        if (anchor is PascalInterfaceSection) {
            val interfaceKeyword = anchor.firstChild ?: return
            anchor.addAfter(clause, interfaceKeyword)
        } else {
            file.addAfter(clause, anchor)
        }
    }

    /** Builds PSI by parsing text, never by string surgery on the target file. */
    private fun parseFragment(project: Project, text: String) =
        PsiFileFactory.getInstance(project)
            .createFileFromText("dummy.pas", PascalFileType, text) as? PascalFile
}
