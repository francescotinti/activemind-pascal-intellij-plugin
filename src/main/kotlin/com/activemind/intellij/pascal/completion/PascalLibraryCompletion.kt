package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.index.PascalConstantIndex
import com.activemind.intellij.pascal.index.PascalDeclarationVisibility
import com.activemind.intellij.pascal.index.PascalRoutineIndex
import com.activemind.intellij.pascal.index.PascalTypeIndex
import com.activemind.intellij.pascal.inspections.PascalUnitProvider
import com.activemind.intellij.pascal.inspections.PascalUsesInsertion
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.codeInsight.completion.CompletionResultSet
import com.intellij.codeInsight.completion.InsertionContext
import com.intellij.codeInsight.completion.PrioritizedLookupElement
import com.intellij.codeInsight.lookup.LookupElementBuilder
import com.intellij.openapi.project.DumbService
import com.intellij.psi.PsiDocumentManager
import com.intellij.psi.PsiElement
import com.intellij.psi.search.GlobalSearchScope
import com.intellij.psi.stubs.StubIndex
import com.intellij.psi.stubs.StubIndexKey

/**
 * Names from units the file has not imported yet — in practice, the standard library.
 *
 * The intent is the one thing a newcomer to Free Pascal cannot look up: not what `IntToStr` does, but
 * that it lives in `SysUtils` at all. So the name is offered wherever it would be useful and the `uses`
 * clause is written when it is accepted, which is the convention every other JetBrains IDE follows.
 *
 * Three rules keep it from being noise, and all three matter:
 *
 * - **Only with a prefix.** The RTL contributes tens of thousands of names; on an empty prefix they
 *   would bury every local variable in the popup. Nothing is contributed until the user has typed.
 * - **Below everything in scope.** A negative priority puts these under the locals, the file's own
 *   declarations and the imported units, so what the code already means always wins.
 * - **Never in dumb mode.** It is an index query, and §11.6 forbids depending on indexes that are not
 *   there.
 */
object PascalLibraryCompletion {

    /** Enough to be useful, few enough that the popup stays readable and the query stays cheap. */
    private const val MAX_RESULTS = 100

    @Suppress("UNCHECKED_CAST")
    private val INDEXES: List<StubIndexKey<String, PsiElement>> = listOf(
        PascalRoutineIndex.KEY as StubIndexKey<String, PsiElement>,
        PascalTypeIndex.KEY as StubIndexKey<String, PsiElement>,
        PascalConstantIndex.KEY,
    )

    fun addTo(position: PsiElement, result: CompletionResultSet) {
        val prefix = result.prefixMatcher.prefix
        if (prefix.isEmpty()) return

        val file = position.containingFile?.originalFile as? PascalFile ?: return
        // Not in a debugger fragment (1.43.0): the insert handler writes `uses X;` into the file being
        // completed, which here is the Evaluate field — and hopping to the host would edit the user's source.
        if (file.isDebuggerFragment) return
        // Nor in a file with a compiler of its own (1.49.0): a page is compiled by Pascal Script, which refuses
        // `uses` — accepting a name from here would write the one line that stops the page from compiling.
        if (file.ownCompiler != null) return
        val project = file.project
        if (DumbService.isDumb(project)) return

        val scope = GlobalSearchScope.allScope(project)
        val alreadyOffered = mutableSetOf<String>()
        var offered = 0

        // Case-insensitive, because Pascal is and because the index keys are normalised to lower case:
        // matched case-sensitively, a prefix of `Shorte` would never match the key `shorten`, and the
        // whole stage would silently produce nothing.
        val target = result.caseInsensitive()

        for (indexKey in INDEXES) {
            for (key in StubIndex.getInstance().getAllKeys(indexKey, project)) {
                if (offered >= MAX_RESULTS) return
                if (!key.startsWith(prefix, ignoreCase = true)) continue

                for (declaration in elementsFor(indexKey, key, project, scope)) {
                    if (offered >= MAX_RESULTS) return
                    val name = declaration.name ?: continue
                    val unit = PascalUnitProvider.declaringUnitName(declaration) ?: continue
                    if (PascalUsesInsertion.alreadyImports(file, unit)) continue
                    if (!alreadyOffered.add("${name.toPascalKey()}:${unit.toPascalKey()}")) continue

                    target.addElement(lookupFor(name, unit, declaration))
                    offered++
                }
            }
        }
    }

    private fun elementsFor(
        indexKey: StubIndexKey<String, PsiElement>,
        key: String,
        project: com.intellij.openapi.project.Project,
        scope: GlobalSearchScope,
    ): List<PascalNamedElement> =
        StubIndex.getElements(indexKey, key, project, scope, PsiElement::class.java)
            .filter { PascalDeclarationVisibility.isInterfaceVisible(it) }
            .filterIsInstance<PascalNamedElement>()

    /**
     * The unit is shown as the type text, so the popup answers "where does this come from?" before the
     * user commits to anything — which is the question the whole feature exists to answer.
     */
    private fun lookupFor(name: String, unit: String, declaration: PascalNamedElement) =
        PrioritizedLookupElement.withPriority(
            LookupElementBuilder.create(name)
                .withTypeText(unit)
                .withTailText(tailFor(declaration), true)
                .withCaseSensitivity(false)
                .withInsertHandler { context, _ -> importAndCall(context, unit, declaration) },
            -100.0,
        )

    /** A routine shows its signature; anything else says what kind of thing it is. */
    private fun tailFor(declaration: PascalNamedElement): String = when (declaration) {
        is PascalRoutineDecl -> PascalSignatures.signature(declaration)
        is PascalTypeDecl -> " (type)"
        else -> " (const)"
    }

    /**
     * Writes the import, then the parentheses.
     *
     * The document is committed before the PSI is edited: the inserted name is still only in the
     * document at this point, and adding the `uses` clause against a stale tree would put the text in
     * the wrong place.
     */
    private fun importAndCall(context: InsertionContext, unit: String, declaration: PascalNamedElement) {
        if (declaration is PascalRoutineDecl && declaration.takesArguments()) {
            context.document.insertString(context.tailOffset, "()")
            context.editor.caretModel.moveToOffset(context.tailOffset - 1)
        }

        val documentManager = PsiDocumentManager.getInstance(context.project)
        documentManager.commitDocument(context.document)

        val file = context.file as? PascalFile ?: return
        PascalUsesInsertion.addUnit(file, unit)
        documentManager.doPostponedOperationsAndUnblockDocument(context.document)
    }

    private fun PascalRoutineDecl.takesArguments(): Boolean =
        routineHeading?.parameterList?.parameterList?.isNotEmpty() == true
}
