package com.activemind.intellij.pascal.completion

import com.activemind.intellij.pascal.psi.PascalArgumentList
import com.activemind.intellij.pascal.psi.PascalParameter
import com.activemind.intellij.pascal.psi.PascalRoutineDecl
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalMemberResolution
import com.activemind.intellij.pascal.resolve.PascalOverloads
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

        val rendered = parameters.map(PascalSignatures::render)
        val current = context.currentParameterIndex
        val text = rendered.joinToString(", ")

        // Highlight range of the active parameter inside the joined text.
        val start = if (current in rendered.indices) {
            rendered.take(current).sumOf { it.length + 2 }
        } else -1
        val end = if (start >= 0) start + rendered[current].length else -1

        context.setupUIComponentPresentation(text, start, end, false, false, false, context.defaultParameterColor)
    }

    private fun argumentListAt(element: PsiElement?): PascalArgumentList? =
        PsiTreeUtil.getParentOfType(element, PascalArgumentList::class.java)

    /**
     * Routines the call might target. All same-named candidates are shown, so an overload set is
     * presented rather than one arbitrarily chosen signature (CLAUDE.md §12.6).
     */
    internal fun candidateRoutines(argumentList: PascalArgumentList): List<PascalRoutineDecl> {
        val callee = calleeLeafOf(argumentList) ?: return emptyList()
        // The SAME collector the references use, so Parameter Info and Ctrl+Click can never
        // disagree about what the call might target. No arity filtering here on purpose: while
        // typing, the argument list is incomplete, and the whole overload set is what the user
        // needs to see (CLAUDE.md §12.6).
        // A qualified call is a different question: `Archivio.Add(` asks what `Add` means *on that
        // receiver*, and the scope collector cannot answer it — a method is not in scope at the call
        // site. Without this branch Parameter Info was silent on every method call, which is most of
        // the calls in object-oriented Pascal.
        val dot = PsiTreeUtil.prevVisibleLeaf(callee)
        if (dot?.node?.elementType == PascalTypes.DOT) {
            val receiver = PsiTreeUtil.prevVisibleLeaf(dot) ?: return emptyList()
            return PascalMemberResolution.membersOfReceiver(receiver)
                .filterIsInstance<PascalRoutineDecl>()
                .filter { it.name.equals(callee.text, ignoreCase = true) }
        }

        return PascalOverloads.candidates(argumentList, callee.text)
            .filterIsInstance<PascalRoutineDecl>()
    }

    /** The identifier naming the routine: the leaf before the argument list, skipping its `(`. */
    private fun calleeLeafOf(argumentList: PascalArgumentList): PsiElement? {
        var previous = PsiTreeUtil.prevVisibleLeaf(argumentList)
        if (previous?.node?.elementType == PascalTypes.LPAREN) {
            previous = PsiTreeUtil.prevVisibleLeaf(previous)
        }
        return previous?.takeIf { it.node.elementType == PascalTypes.IDENTIFIER }
    }
}
