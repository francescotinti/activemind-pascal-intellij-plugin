package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.psi.PascalArgumentList
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalImportedSymbols
import com.activemind.intellij.pascal.resolve.PascalScopes
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.lang.parameterInfo.CreateParameterInfoContext
import com.intellij.lang.parameterInfo.ParameterInfoUIContext
import com.intellij.lang.parameterInfo.ParameterInfoUtils
import com.intellij.lang.parameterInfo.ParameterInfoHandler
import com.intellij.lang.parameterInfo.UpdateParameterInfoContext
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * Parameter Info for a call's argument list.
 *
 * Shows names, modifiers (`const`/`var`/`out`/`constref`), types and defaults, and highlights the
 * argument the caret is in. Nested calls work because the handler anchors on the argument list
 * enclosing the caret, not on the outermost one.
 */
class PascalParameterInfoHandler : ParameterInfoHandler<PascalArgumentList, PascalRoutineDecl> {

    override fun findElementForParameterInfo(context: CreateParameterInfoContext): PascalArgumentList? {
        val argumentList = argumentListAt(context.file.findElementAt(context.offset)) ?: return null
        val routines = candidateRoutines(argumentList)
        if (routines.isEmpty()) return null
        context.itemsToShow = routines.toTypedArray()
        return argumentList
    }

    override fun findElementForUpdatingParameterInfo(context: UpdateParameterInfoContext): PascalArgumentList? =
        argumentListAt(context.file.findElementAt(context.offset))

    override fun showParameterInfo(element: PascalArgumentList, context: CreateParameterInfoContext) {
        context.showHint(element, element.textRange.startOffset + 1, this)
    }

    override fun updateParameterInfo(parameterOwner: PascalArgumentList, context: UpdateParameterInfoContext) {
        // Which argument is the caret in? Commas at depth 0 separate them.
        val index = ParameterInfoUtils.getCurrentParameterIndex(
            parameterOwner.node,
            context.offset,
            PascalTypes.COMMA,
        )
        context.setCurrentParameter(index)
    }

    override fun updateUI(routine: PascalRoutineDecl?, context: ParameterInfoUIContext) {
        val parameters = routine?.routineHeading?.parameterList?.parameterList.orEmpty()
        if (parameters.isEmpty()) {
            context.setupUIComponentPresentation("<no parameters>", -1, -1, false, false, false, context.defaultParameterColor)
            return
        }

        val rendered = parameters.map(::renderParameter)
        val current = context.currentParameterIndex
        val text = rendered.joinToString(", ")

        // Highlight range of the active parameter inside the joined text.
        val start = if (current in rendered.indices) {
            rendered.take(current).sumOf { it.length + 2 }
        } else -1
        val end = if (start >= 0) start + rendered[current].length else -1

        context.setupUIComponentPresentation(text, start, end, false, false, false, context.defaultParameterColor)
    }

    private fun renderParameter(parameter: PascalParameter): String = buildString {
        parameter.node.getChildren(null)
            .firstOrNull {
                it.elementType == PascalTypes.CONST || it.elementType == PascalTypes.VAR ||
                    it.elementType == PascalTypes.OUT || it.elementType == PascalTypes.CONSTREF
            }
            ?.let { append(it.text).append(' ') }

        append(parameter.identifierList?.text ?: parameter.name ?: "?")
        parameter.typeRef?.let { append(": ").append(it.text.trim()) }
        parameter.expr?.let { append(" = ").append(it.text.trim()) }
    }

    private fun argumentListAt(element: PsiElement?): PascalArgumentList? =
        PsiTreeUtil.getParentOfType(element, PascalArgumentList::class.java)

    /**
     * Routines the call might target. All same-named candidates are shown, so an overload set is
     * presented rather than one arbitrarily chosen signature (CLAUDE.md §12.6).
     */
    private fun candidateRoutines(argumentList: PascalArgumentList): List<PascalRoutineDecl> {
        val callee = calleeNameOf(argumentList)?.toPascalKey() ?: return emptyList()
        // Imported units are consulted too: an overload declared in a used unit is just as real as
        // a local one. Comparison goes through the canonical key, like every other lookup.
        val local = PascalScopes.visibleDeclarations(argumentList)
        val imported = PascalImportedSymbols.importedDeclarations(argumentList)
        return (local + imported)
            .filterIsInstance<PascalRoutineDecl>()
            .filter { it.name?.toPascalKey() == callee }
            .distinct()
            .toList()
    }

    private fun calleeNameOf(argumentList: PascalArgumentList): String? {
        var previous = PsiTreeUtil.prevVisibleLeaf(argumentList)
        // Skip the '(' if the leaf walk lands on it.
        if (previous?.node?.elementType == PascalTypes.LPAREN) {
            previous = PsiTreeUtil.prevVisibleLeaf(previous)
        }
        return previous?.takeIf { it.node.elementType == PascalTypes.IDENTIFIER }?.text
    }
}
