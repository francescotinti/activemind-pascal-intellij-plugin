package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Document
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Ref
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.ReferencesSearch
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.refactoring.BaseRefactoringProcessor
import com.intellij.usageView.UsageInfo
import com.intellij.usageView.UsageViewDescriptor
import com.intellij.util.containers.MultiMap

/**
 * Move a unit-level declaration to another unit, on the platform's processor.
 *
 * The processor supplies the usage view — this is the multi-file refactoring §27.3 wants a preview for —
 * and the conflicts dialog; `PascalMoveToUnit` supplies the text. Usages are `ReferencesSearch` on the
 * declaration and its other half, outside what moves; they decide which files must start importing the
 * target, and in which `uses` clause: a file that names the symbol in its interface imports in the
 * interface, one that names it only in bodies imports in the implementation, which is what keeps a
 * target that must itself import the source from closing a cycle of interface imports.
 *
 * Every change is a text edit computed on the original documents and applied bottom-up per document in
 * the processor's command, `uses` clauses included. One undo puts both files back.
 */
class PascalMoveToUnitProcessor(
    project: Project,
    private val declaration: PascalNamedElement,
    private val target: PascalFile,
) : BaseRefactoringProcessor(project) {

    var previewRequested: Boolean = false

    private val source = declaration.containingFile as PascalFile
    private val moved: List<PsiElement> = PascalMoveToUnit.movedElements(declaration)
    private val bodies: List<PascalRoutineDecl> = moved.filterIsInstance<PascalRoutineDecl>().filter { it.block != null }
    private val name = declaration.name.orEmpty()

    override fun getCommandName(): String = PascalBundle.message("refactoring.moveToUnit.title")

    override fun createUsageViewDescriptor(usages: Array<out UsageInfo>): UsageViewDescriptor = object : UsageViewDescriptor {
        override fun getElements(): Array<PsiElement> = arrayOf(declaration)
        override fun getProcessedElementsHeader(): String = PascalBundle.message("refactoring.moveToUnit.usages.header")
        override fun getCodeReferencesText(usagesCount: Int, filesCount: Int): String =
            PascalBundle.message("refactoring.moveToUnit.usages.references", usagesCount, filesCount)
    }

    override fun findUsages(): Array<UsageInfo> {
        val scope = GlobalSearchScope.projectScope(myProject)
        val searched = (listOf<PsiElement>(declaration) + moved).distinct()
        val seen = mutableSetOf<Pair<PsiElement, com.intellij.openapi.util.TextRange>>()
        return searched.flatMap { element ->
            ReferencesSearch.search(element, scope).findAll()
                .filter { reference -> moved.none { PsiTreeUtil.isAncestor(it, reference.element, false) } }
                .filter { seen.add(it.element to it.rangeInElement) }
                .map { UsageInfo(it) }
        }.toTypedArray()
    }

    override fun refreshElements(elements: Array<out PsiElement>) = Unit

    override fun preprocessUsages(refUsages: Ref<Array<UsageInfo>>): Boolean {
        val usages = refUsages.get()
        val conflicts = MultiMap<PsiElement, String>()
        val targetName = PascalMoveToUnit.unitNameOf(target)

        if (targetName == null || PascalMoveToUnit.interfaceOf(target) == null || PascalMoveToUnit.implementationOf(target) == null) {
            conflicts.putValue(target, PascalBundle.message("refactoring.moveToUnit.conflict.notAUnit", target.name))
            return showConflicts(conflicts, usages)
        }
        if (name.toPascalKey() in PascalMoveToUnit.interfaceNamesOf(target)) {
            conflicts.putValue(target, PascalBundle.message("refactoring.moveToUnit.conflict.nameClash", name, targetName))
        }

        val dependencies = PascalMoveToUnit.dependenciesOf(moved, source, target)
        dependencies.privateDependencies.forEach {
            conflicts.putValue(declaration, PascalBundle.message("refactoring.moveToUnit.conflict.privateDependency", name, it))
        }
        val sourceNeedsTargetInInterface = usages.any { it.element?.containingFile == source && PascalMoveToUnit.inInterface(it.element!!) }
        if (dependencies.needsSource && sourceNeedsTargetInInterface) {
            conflicts.putValue(declaration, PascalBundle.message("refactoring.moveToUnit.conflict.circular", PascalMoveToUnit.unitNameOf(source).orEmpty(), targetName))
        }

        if (conflicts.isEmpty) return true
        return showConflicts(conflicts, usages)
    }

    override fun isPreviewUsages(usages: Array<out UsageInfo>): Boolean {
        if (previewRequested) return true
        if (ApplicationManager.getApplication().isUnitTestMode) return false
        return usages.any { it.element?.containingFile.let { file -> file != source && file != target } }
    }

    override fun performRefactoring(usages: Array<out UsageInfo>) {
        val targetName = PascalMoveToUnit.unitNameOf(target) ?: return
        val sourceName = PascalMoveToUnit.unitNameOf(source)
        val edits = LinkedHashMap<Document, MutableList<PascalTextEdit>>()
        fun add(file: PascalFile, edit: PascalTextEdit?) {
            edit?.let { edits.getOrPut(file.fileDocument) { mutableListOf() }.add(it) }
        }

        // The declaration leaves the source and arrives in the target.
        PascalMoveToUnit.cuts(moved, source).forEach { add(source, it) }
        add(target, PascalMoveToUnit.interfaceInsertion(declaration, target))
        add(target, PascalMoveToUnit.implementationInsertion(bodies, target))

        // What the moved text needs, the target imports.
        val dependencies = PascalMoveToUnit.dependenciesOf(moved, source, target)
        val targetImports = linkedSetOf<String>().apply {
            if (dependencies.needsSource && sourceName != null) add(sourceName)
            addAll(dependencies.foreignUnits)
        }
        targetImports.forEach { add(target, PascalMoveToUnit.usesEdit(target, it, PascalUsesSection.INTERFACE)) }

        // Whoever still names the declaration imports the target, where it names it.
        usages.mapNotNull { it.element }
            .filter { it.containingFile != target }
            .groupBy { it.containingFile as PascalFile }
            .forEach { (file, elements) ->
                val section = if (elements.any { PascalMoveToUnit.inInterface(it) }) PascalUsesSection.INTERFACE else PascalUsesSection.IMPLEMENTATION
                add(file, PascalMoveToUnit.usesEdit(file, targetName, section))
            }

        val documentManager = PsiDocumentManager.getInstance(myProject)
        edits.forEach { (document, list) ->
            PascalTextEdits.applyTo(document, list)
            documentManager.commitDocument(document)
        }
    }
}
