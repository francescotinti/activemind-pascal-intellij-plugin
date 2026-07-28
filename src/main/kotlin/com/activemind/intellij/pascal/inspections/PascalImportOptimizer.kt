package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalUsesClause
import com.activemind.intellij.pascal.psi.PascalUsesItem
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.lang.ImportOptimizer
import com.intellij.psi.PsiFile
import com.intellij.psi.SmartPointerManager
import com.intellij.psi.util.PsiTreeUtil

/**
 * Optimize Imports for `uses` clauses (CLAUDE.md §14.4).
 *
 * Removes what [PascalUnusedUses] judges unused and the duplicates within a clause, in one command, so
 * the shortcut every JetBrains user presses by reflex does something sensible here too. It shares its
 * decision with the inspection rather than repeating it: two answers to "is this import used?" would
 * eventually disagree, and the one that deletes code is the wrong one to get wrong.
 *
 * Nothing is reordered. Alphabetising a `uses` clause is not safe in Pascal — initialization sections run
 * in dependency order, and two units may declare the same name, where the later import wins.
 */
class PascalImportOptimizer : ImportOptimizer {

    override fun supports(file: PsiFile): Boolean = file is PascalFile

    override fun processFile(file: PsiFile): Runnable {
        val pascalFile = file as? PascalFile ?: return Runnable { }
        if (!PascalUnusedUses.canJudge(pascalFile)) return Runnable { }

        // Decided now, applied later: `processFile` runs in a read action and the returned Runnable in a
        // write action, so the analysis must not be repeated once the tree is being edited. Smart
        // pointers survive the gap between the two.
        val manager = SmartPointerManager.getInstance(file.project)
        val doomed = removableItems(pascalFile).map(manager::createSmartPsiElementPointer)

        return Runnable {
            doomed.mapNotNull { it.element }.forEach(PascalUsesRemoval::removeItem)
        }
    }

    /** Unused imports, plus any repeat of a unit already listed in the same clause. */
    private fun removableItems(file: PascalFile): List<PascalUsesItem> =
        PsiTreeUtil.findChildrenOfType(file, PascalUsesClause::class.java).flatMap { clause ->
            val seen = mutableSetOf<String>()
            PsiTreeUtil.findChildrenOfType(clause, PascalUsesItem::class.java).filter { item ->
                val key = PascalUnusedUses.unitNameOf(item).toPascalKey()
                val duplicate = key.isNotEmpty() && !seen.add(key)
                duplicate || PascalUnusedUses.isUnused(item)
            }
        }
}
