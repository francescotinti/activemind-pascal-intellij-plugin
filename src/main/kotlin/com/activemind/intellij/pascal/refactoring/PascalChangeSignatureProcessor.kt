package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.hierarchy.PascalClassGraph
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalReferenceExpr
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.types.PascalMembers
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.openapi.application.ApplicationManager
import com.intellij.openapi.editor.Document
import com.intellij.openapi.editor.RangeMarker
import com.intellij.openapi.project.Project
import com.intellij.openapi.util.Ref
import com.intellij.openapi.util.TextRange
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiPolyVariantReference
import com.intellij.psi.PsiReference
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.search.searches.ReferencesSearch
import com.intellij.psi.util.PsiTreeUtil
import com.intellij.refactoring.BaseRefactoringProcessor
import com.intellij.usageView.UsageInfo
import com.intellij.usageView.UsageViewDescriptor
import com.intellij.util.containers.MultiMap

/** A call (or a mention) of one of the routines being changed, with what kind of site it is. */
class PascalCallUsage(reference: PsiReference, val site: PascalCallSite) : UsageInfo(reference)

/**
 * Change Signature on the platform's refactoring processor: it supplies the usage view, the preview and
 * the conflicts dialog; the plugin supplies what is Pascal.
 *
 * The targets are **both halves** of the root routine and, when asked, of every override in the project
 * (`PascalClassGraph.subtypesOf`, transitively). Usages come from `ReferencesSearch` on each half — the
 * same word-based search Safe Delete relies on — de-duplicated by element and range because a
 * poly-variant reference to a routine resolves to both of its halves. A usage is kept only when every
 * target it resolves to is one of ours; one that also means another overload is a conflict, not an edit.
 *
 * The edits are applied through **range markers**, created before anything moves: a call's new argument
 * list is computed from the text its arguments have at the moment it is rewritten, so a call inside the
 * argument of another call, or an argument that a parameter rename touched, comes out right whatever the
 * order of application. Everything runs inside the processor's own command — one undo.
 */
class PascalChangeSignatureProcessor(
    project: Project,
    private val root: PascalRoutineDecl,
    private val model: PascalSignatureModel,
    private val includeOverrides: Boolean,
) : BaseRefactoringProcessor(project) {

    /** Set by the dialog's Preview button: the usage view opens even for a single-file change. */
    var previewRequested: Boolean = false

    private val original = PascalChangeSignature.modelOf(root)
    private val rootHalves = PascalChangeSignature.halvesOf(root)
    private val overrideHalves: List<PascalRoutineDecl> = if (includeOverrides) overridesOf(root) else emptyList()
    private val targets: List<PascalRoutineDecl> = (rootHalves + overrideHalves).distinct()
    private val targetSet: Set<PsiElement> = targets.toSet()
    private val ambiguous = mutableListOf<PsiReference>()

    // ---------------------------------------------------------------- the platform's questions

    override fun getCommandName(): String = PascalBundle.message("refactoring.changeSignature.title")

    override fun createUsageViewDescriptor(usages: Array<out UsageInfo>): UsageViewDescriptor = object : UsageViewDescriptor {
        override fun getElements(): Array<PsiElement> = targets.toTypedArray()
        override fun getProcessedElementsHeader(): String = PascalBundle.message("refactoring.changeSignature.usages.header")
        override fun getCodeReferencesText(usagesCount: Int, filesCount: Int): String =
            PascalBundle.message("refactoring.changeSignature.usages.references", usagesCount, filesCount)
    }

    override fun findUsages(): Array<UsageInfo> {
        ambiguous.clear()
        val scope = GlobalSearchScope.projectScope(myProject)
        val seen = mutableSetOf<Pair<PsiElement, TextRange>>()
        val usages = mutableListOf<UsageInfo>()

        targets.forEach { half ->
            ReferencesSearch.search(half, scope).findAll().forEach { reference ->
                if (!seen.add(reference.element to reference.rangeInElement)) return@forEach
                val resolved = resolveAll(reference)
                if (resolved.isEmpty() || resolved.any { it !in targetSet }) {
                    if (resolved.any { it in targetSet }) ambiguous += reference
                    return@forEach
                }
                usages += PascalCallUsage(reference, PascalCallSites.classify(reference))
            }
        }
        return usages.toTypedArray()
    }

    override fun refreshElements(elements: Array<out PsiElement>) = Unit

    override fun preprocessUsages(refUsages: Ref<Array<UsageInfo>>): Boolean {
        val usages = refUsages.get()
        val conflicts = MultiMap<PsiElement, String>()

        val hasCallSites = usages.any { it is PascalCallUsage && it.site !is PascalCallSite.NotACall }
        PascalChangeSignature.validate(model.parameters, targets, hasCallSites).forEach { conflicts.putValue(root, it) }

        ambiguous.forEach { reference ->
            conflicts.putValue(reference.element, PascalBundle.message("refactoring.changeSignature.conflict.ambiguous", root.name ?: "?"))
        }
        if (argumentsChanged) {
            usages.filterIsInstance<PascalCallUsage>().filter { it.site is PascalCallSite.NotACall }.forEach { usage ->
                usage.element?.let { conflicts.putValue(it, PascalBundle.message("refactoring.changeSignature.conflict.notACall", it.text)) }
            }
        }

        if (conflicts.isEmpty) return true
        return showConflicts(conflicts, usages)
    }

    /**
     * The usage view is shown when a change leaves the file the routine is in, or when the user asked for it.
     * Not under tests, where `runWithDisabledPreview` turns any preview into a failure: the headless driver
     * is the test, and the cross-file case is pinned on the other file's text instead.
     */
    override fun isPreviewUsages(usages: Array<out UsageInfo>): Boolean {
        if (previewRequested) return true
        if (ApplicationManager.getApplication().isUnitTestMode) return false
        return usages.any { it.element?.containingFile != root.containingFile }
    }

    // ---------------------------------------------------------------- the edits

    private val argumentsChanged: Boolean get() = PascalChangeSignature.argumentsChanged(original, model.parameters)

    override fun performRefactoring(usages: Array<out UsageInfo>) {
        val pending = LinkedHashMap<Document, MutableList<PendingEdit>>()
        fun add(element: PsiElement, edit: PendingEdit) {
            pending.getOrPut(element.containingFile.fileDocument) { mutableListOf() }.add(edit)
        }

        targets.forEach { half ->
            val parameters = if (half in rootHalves) model.parameters else PascalChangeSignature.adaptTo(half, original, model.parameters)
            val document = half.containingFile.fileDocument
            PascalChangeSignature.headingEdit(half, parameters)?.let { edit ->
                add(half, PendingEdit.Replace(document.createRangeMarker(edit.offset, edit.offset + edit.length), edit.text))
            }
            if (half.block != null) {
                renameEditsIn(half, parameters).forEach { add(half, it) }
            }
        }

        if (argumentsChanged) {
            usages.filterIsInstance<PascalCallUsage>().forEach { usage ->
                val element = usage.element ?: return@forEach
                val document = element.containingFile.fileDocument
                when (val site = usage.site) {
                    is PascalCallSite.WithArguments -> add(
                        element,
                        PendingEdit.RewriteCall(
                            document.createRangeMarker(site.argumentList.textRange),
                            site.argumentList.exprList.map { document.createRangeMarker(it.textRange) },
                            model.parameters,
                        ),
                    )
                    is PascalCallSite.Bare -> add(
                        element,
                        PendingEdit.InsertCall(document.createRangeMarker(site.identifier.textRange), model.parameters),
                    )
                    is PascalCallSite.NotACall -> Unit
                }
            }
        }

        val documentManager = PsiDocumentManager.getInstance(myProject)
        pending.forEach { (document, edits) ->
            edits.sortedByDescending { it.anchor }.forEach { it.applyTo(document) }
            documentManager.commitDocument(document)
        }
    }

    /**
     * The identifiers inside [half]'s body that name a renamed parameter.
     *
     * Found by walking the half, not by `ReferencesSearch`: a `PascalParameter` declares `A, B` as one
     * element whose name is `A`, so a word search for the element would never look for `B`. Each candidate
     * is kept only when it resolves to that very parameter, so a local that shadows the name is untouched.
     */
    private fun renameEditsIn(half: PascalRoutineDecl, parameters: List<PascalParameterModel>): List<PendingEdit> {
        val own = PascalChangeSignature.modelOf(half).parameters
        val leaves = half.routineHeading.parameterList?.parameterList.orEmpty().flatMap { PascalChangeSignature.nameLeavesOf(it) }
        val document = half.containingFile.fileDocument
        val edits = mutableListOf<PendingEdit>()

        parameters.forEach { parameter ->
            val index = parameter.originalIndex ?: return@forEach
            val oldName = own.getOrNull(index)?.name ?: return@forEach
            if (oldName.toPascalKey() == parameter.name.toPascalKey()) return@forEach
            val leaf = leaves.getOrNull(index) ?: return@forEach
            val declaration = PsiTreeUtil.getParentOfType(leaf, PascalParameter::class.java) ?: return@forEach

            PsiTreeUtil.findChildrenOfType(half, PascalReferenceExpr::class.java)
                .filter { it.identifier.text.toPascalKey() == oldName.toPascalKey() }
                .filter { it.reference?.resolve() === declaration }
                .forEach { use ->
                    edits += PendingEdit.Replace(document.createRangeMarker(use.identifier.textRange), parameter.name)
                }
        }
        return edits
    }

    // ---------------------------------------------------------------- the overrides

    /** Both halves of every `override` of [root] in the project, transitively through the subtypes. */
    private fun overridesOf(root: PascalRoutineDecl): List<PascalRoutineDecl> {
        val owner = PascalChangeSignature.ownerDeclarationOf(root) ?: return emptyList()
        val key = root.name?.toPascalKey() ?: return emptyList()
        val arity = PascalChangeSignature.parameterCountOf(root)
        val graph = PascalClassGraph.getInstance(myProject)

        val visited = mutableSetOf<PascalTypeDecl>(owner)
        val queue = ArrayDeque(graph.subtypesOf(owner))
        val found = mutableListOf<PascalRoutineDecl>()
        while (queue.isNotEmpty()) {
            val subtype = queue.removeFirst()
            if (!visited.add(subtype)) continue
            val body = subtype.typeRef?.classType ?: continue
            PascalMembers.declaredMembersOf(body)
                .filterIsInstance<PascalRoutineDecl>()
                .filter { it.name?.toPascalKey() == key && PascalChangeSignature.parameterCountOf(it) == arity }
                .filter { PascalChangeSignature.isOverride(it) }
                .forEach { found += PascalChangeSignature.halvesOf(it) }
            queue.addAll(graph.subtypesOf(subtype))
        }
        return found.distinct()
    }

    private fun resolveAll(reference: PsiReference): List<PsiElement> =
        (reference as? PsiPolyVariantReference)?.multiResolve(false)?.mapNotNull { it.element }
            ?: listOfNotNull(reference.resolve())

    // ---------------------------------------------------------------- deferred edits

    /** An edit whose text is decided when it is applied, from markers that have followed every earlier edit. */
    private sealed class PendingEdit(val anchor: Int) {
        abstract fun applyTo(document: Document)

        class Replace(private val range: RangeMarker, private val text: String) : PendingEdit(range.startOffset) {
            override fun applyTo(document: Document) =
                document.replaceString(range.startOffset, range.endOffset, text)
        }

        class RewriteCall(
            private val list: RangeMarker,
            private val arguments: List<RangeMarker>,
            private val parameters: List<PascalParameterModel>,
        ) : PendingEdit(list.startOffset) {
            override fun applyTo(document: Document) {
                val old = arguments.map { document.getText(TextRange(it.startOffset, it.endOffset)) }
                val new = PascalChangeSignature.rewriteArguments(old, parameters)
                val text = if (new.isEmpty()) "" else new.joinToString(", ", prefix = "(", postfix = ")")
                document.replaceString(list.startOffset, list.endOffset, text)
            }
        }

        class InsertCall(private val identifier: RangeMarker, private val parameters: List<PascalParameterModel>) : PendingEdit(identifier.endOffset) {
            override fun applyTo(document: Document) {
                val new = PascalChangeSignature.rewriteArguments(emptyList(), parameters)
                if (new.isEmpty()) return
                document.insertString(identifier.endOffset, new.joinToString(", ", prefix = "(", postfix = ")"))
            }
        }
    }
}
