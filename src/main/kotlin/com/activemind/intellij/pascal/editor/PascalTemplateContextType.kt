package com.activemind.intellij.pascal.editor

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalFile
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.codeInsight.template.TemplateActionContext
import com.intellij.codeInsight.template.TemplateContextType
import com.intellij.psi.util.PsiUtilCore

/**
 * Where a Pascal live template may expand (CLAUDE.md §13.1 level 1).
 *
 * A context type rather than "any file of this language", because a template that expanded inside a
 * comment or a string literal would rewrite prose or change what a program prints. Those are the two
 * places an abbreviation is most likely to be an ordinary word.
 */
class PascalTemplateContextType : TemplateContextType(PascalBundle.message("livetemplate.context")) {

    override fun isInContext(context: TemplateActionContext): Boolean {
        val file = context.file
        if (file !is PascalFile) return false

        val element = PsiUtilCore.getElementAtOffset(file, maxOf(context.startOffset - 1, 0))
        val type = element.node?.elementType ?: return true
        return !PascalTokenSets.COMMENTS.contains(type) &&
            type != PascalTypes.STRING_LITERAL &&
            type != PascalTypes.COMPILER_DIRECTIVE
    }
}
