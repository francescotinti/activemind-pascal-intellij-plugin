package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalUnitHeader
import com.activemind.intellij.pascal.resolve.PascalDeclaredNames
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.activemind.intellij.pascal.util.PascalIdentifiers
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.patterns.ElementPattern
import com.intellij.patterns.PlatformPatterns
import com.intellij.psi.PsiElement
import com.intellij.refactoring.rename.RenameInputValidator
import com.intellij.refactoring.rename.RenamePsiElementProcessor
import com.intellij.util.ProcessingContext
import com.intellij.util.containers.MultiMap

/**
 * Rejects a new name the language cannot accept, in the rename dialog itself (CLAUDE.md §14.3).
 *
 * The check delegates to [PascalIdentifiers], which asks the lexer — so the dialog and the parser cannot
 * disagree about what a name is. Refusing here, before anything is edited, is what makes the refusal
 * cheap: the alternative is a refactoring that half-applies and then throws.
 */
class PascalRenameInputValidator : RenameInputValidator {

    override fun getPattern(): ElementPattern<out PsiElement> =
        PlatformPatterns.psiElement(PascalNamedElement::class.java)

    override fun isInputValid(newName: String, element: PsiElement, context: ProcessingContext): Boolean =
        PascalIdentifiers.isValidIdentifier(newName, element)
}

/**
 * Reports the conflicts a rename would create (CLAUDE.md §14.3: "rilevare collisioni, mostrare conflitti").
 *
 * Conflicts are **reported, not blocked**: the platform shows them and lets the user decide. Blocking
 * outright would be wrong for the cases where the collision is intended — an overload set, or a name
 * being deliberately shadowed — and the specification asks for conflicts to be shown.
 */
class PascalRenameProcessor : RenamePsiElementProcessor() {

    override fun canProcessElement(element: PsiElement): Boolean = element is PascalNamedElement

    /**
     * Renames the other half of a routine along with the one under the caret (§20.6).
     *
     * A unit declares a routine in its `interface` and defines it in its `implementation`, and a class
     * declares a method in its body and defines it as `TPerson.Describe`. Those are two declarations,
     * not a declaration and a reference, so nothing brings the second one along by itself — and a rename
     * that moves only one leaves a unit that no longer compiles while looking as though it worked.
     *
     * Works in both directions, and pairs by name, arity and owning type so an overload is left alone.
     */
    override fun prepareRenaming(
        element: PsiElement,
        newName: String,
        allRenames: MutableMap<PsiElement, String>,
    ) {
        val routine = element as? PascalRoutineDecl ?: return
        PascalRoutinePairs.counterpartsOf(routine).forEach { allRenames[it] = newName }
    }

    override fun findExistingNameConflicts(
        element: PsiElement,
        newName: String,
        conflicts: MultiMap<PsiElement, String>,
    ) {
        val key = newName.toPascalKey()

        // Compared against every name each declaration introduces: `A, B: Integer` is one element
        // declaring two, and comparing only `getName()` would miss half the collisions.
        val clash = PascalScopes.visibleDeclarations(element)
            .firstOrNull { candidate ->
                candidate !== element && PascalDeclaredNames.declares(candidate as PsiElement, key)
            }
            ?: return

        conflicts.putValue(
            clash as PsiElement,
            PascalBundle.message("refactoring.rename.conflict", newName, describe(clash)),
        )
    }

    private fun describe(element: PascalNamedElement): String =
        (element as PsiElement).containingFile?.name ?: "this scope"
}

/**
 * Renaming a unit renames its file too (CLAUDE.md §14.3 point 6).
 *
 * Free Pascal requires the two to agree, so renaming only the declaration produces a unit that no longer
 * compiles — and leaving the file behind is exactly the kind of half-refactoring §14.6 rules out. The
 * file rename joins the same refactoring, so it lands in one undo step together with the declaration and
 * every `uses` clause the platform already updates through the existing references.
 */
class PascalUnitRenameProcessor : RenamePsiElementProcessor() {

    override fun canProcessElement(element: PsiElement): Boolean = element is PascalUnitHeader

    override fun prepareRenaming(
        element: PsiElement,
        newName: String,
        allRenames: MutableMap<PsiElement, String>,
    ) {
        val file = element.containingFile as? PascalFile ?: return
        val extension = file.virtualFile?.extension ?: file.name.substringAfterLast('.', "pas")

        // A namespaced unit may be stored under its full name or its last segment; the file keeps
        // whichever convention it already followed rather than being silently re-organised.
        val declared = (element as PascalUnitHeader).name.orEmpty()
        val currentBase = file.name.substringBeforeLast('.')
        val newBase = if (currentBase.toPascalKey() == declared.toPascalKey()) {
            newName
        } else {
            newName.substringAfterLast('.')
        }

        if (newBase.toPascalKey() != currentBase.toPascalKey()) {
            allRenames[file] = "$newBase.$extension"
        }
    }

    /** The declaration's own name is validated exactly like any other. */
    override fun isToSearchInComments(element: PsiElement): Boolean = false

    override fun isToSearchForTextOccurrences(element: PsiElement): Boolean = false
}
