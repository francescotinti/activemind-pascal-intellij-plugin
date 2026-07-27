package com.activemind.intellij.pascal.inspections

import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiErrorElement
import com.intellij.psi.PsiFile
import com.intellij.psi.util.PsiTreeUtil

/**
 * Conditions under which an inspection must stay silent (CLAUDE.md §17.2).
 *
 * Shared, because every inspection that reasons about *absence* — a missing implementation, an unused
 * declaration — needs the same guarantees, and each one re-deriving them is how the list drifts apart.
 *
 * The rule behind all of these: a false positive costs more than a missed warning (§34). Each guard marks
 * a place where the plugin's own knowledge is incomplete, and blaming the user for that would be wrong.
 */
internal object PascalInspectionGuards {

    /**
     * Whether a file can be reasoned about at all.
     *
     *  - a **parse error** makes every scope around it unreliable, and the parser has already told the
     *    user (§17.2: do not duplicate a diagnostic the parser reports);
     *  - a **compiler directive** may be conditional compilation, which is not evaluated yet (§20.4), so a
     *    declaration or a whole implementation can sit in a branch the plugin cannot see;
     *  - an **`asm` block** is tokenized but not parsed, so any identifier it uses is invisible — an
     *    inspection looking for "unused" would report a variable the assembly reads.
     */
    fun canReasonAbout(file: PsiFile?): Boolean {
        if (file == null) return false
        if (PsiTreeUtil.findChildOfType(file, PsiErrorElement::class.java) != null) return false

        return PsiTreeUtil.findChildrenOfType(file, PsiElement::class.java).none { element ->
            val type = element.node?.elementType
            type == PascalTypes.COMPILER_DIRECTIVE || type == PascalTypes.ASM
        }
    }
}
