package com.activemind.intellij.pascal.editor

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.lang.PascalDialect
import com.activemind.intellij.pascal.util.PascalIdentifiers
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

    override fun isInContext(context: TemplateActionContext): Boolean = isPascalCode(context)
}

/**
 * The same places, in a file read as Blaise (ADR-0005). A child of the Pascal context: a template enabled
 * there is enabled here, unless it says otherwise — which the four skeletons that differ do
 * (`liveTemplates/PascalBlaise.xml` holds their Blaise spelling).
 */
class PascalBlaiseTemplateContextType : TemplateContextType(PascalBundle.message("livetemplate.context.blaise")) {

    override fun isInContext(context: TemplateActionContext): Boolean =
        isPascalCode(context) && PascalIdentifiers.dialectOf(context.file) == PascalDialect.BLAISE
}

private fun isPascalCode(context: TemplateActionContext): Boolean {
    val file = context.file
    if (file !is PascalFile) return false

    val element = PsiUtilCore.getElementAtOffset(file, maxOf(context.startOffset - 1, 0))
    val type = element.node?.elementType ?: return true
    return !PascalTokenSets.COMMENTS.contains(type) &&
        type != PascalTypes.STRING_LITERAL &&
        type != PascalTypes.COMPILER_DIRECTIVE
}
