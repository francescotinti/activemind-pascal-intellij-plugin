package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalImplementationSection
import com.activemind.intellij.pascal.psi.PascalInterfaceSection
import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalUsesClause
import com.activemind.intellij.pascal.psi.PascalUsesItem
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Symbols a file can see through its `uses` clauses.
 *
 * Only the **interface** section of an imported unit is public: declarations in its
 * `implementation` are private to that unit and must never leak (CLAUDE.md §12.2). This is the
 * rule that makes Pascal visibility meaningful, so it is enforced here rather than left to
 * chance.
 */
object PascalImportedSymbols {

    fun resolve(context: PsiElement, name: String): PascalNamedElement? {
        val key = name.toPascalKey()
        return importedDeclarations(context).firstOrNull { it.name?.toPascalKey() == key }
    }

    fun importedDeclarations(context: PsiElement): Sequence<PascalNamedElement> {
        val file = context.containingFile as? PascalFile ?: return emptySequence()

        return sequence {
            usedUnitFiles(file).forEach { unit ->
                yieldAll(publicDeclarationsOf(unit))
            }
        }
    }

    /** Files named by every `uses` clause of [file], resolved through the uses-item references. */
    private fun usedUnitFiles(file: PascalFile): List<PascalFile> =
        PsiTreeUtil.findChildrenOfType(file, PascalUsesClause::class.java)
            .flatMap { PsiTreeUtil.findChildrenOfType(it, PascalUsesItem::class.java) }
            .mapNotNull { it.reference?.resolve() as? PascalFile }
            .distinct()

    /** Declarations exported by a unit: its interface section only. */
    private fun publicDeclarationsOf(unit: PascalFile): List<PascalNamedElement> {
        val interfaceSection = PsiTreeUtil.findChildOfType(unit, PascalInterfaceSection::class.java)
            ?: return emptyList()
        return PsiTreeUtil.findChildrenOfType(interfaceSection, PascalNamedElement::class.java)
            .filterNot { declaration ->
                // Guard against a malformed tree where implementation nests under interface.
                PsiTreeUtil.getParentOfType(declaration, PascalImplementationSection::class.java) != null
            }
            .toList()
    }
}
