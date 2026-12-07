package com.activemind.intellij.pascal.psp

import com.activemind.intellij.pascal.PascalBundle
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.lang.ASTNode
import com.intellij.lang.annotation.AnnotationHolder
import com.intellij.lang.annotation.Annotator
import com.intellij.lang.annotation.HighlightSeverity
import com.intellij.psi.PsiElement
import com.intellij.psi.tree.IElementType
import com.intellij.psi.tree.TokenSet
import com.intellij.psi.util.PsiTreeUtil

/**
 * What a page may not contain, because the compiler of a page is **Pascal Script** and not Free Pascal
 * (ADR-0005: the dialect is the compiler's).
 *
 * A page is read with the grammar of Object Pascal, which is far larger than what Pascal Script compiles:
 * without this the editor would show as correct a page its server refuses. Every form reported here was
 * **measured** on 2026-12-07 against the server itself (`pspd --dev` on a local port, one page per form,
 * Pascal Script at commit 20c4c18) and answered with a compilation error; the forms in the same table that
 * compiled are the "accepted" half of `PspScriptSubsetTest`. Nothing is reported on a guess — what was not
 * measured is left alone.
 *
 * An annotator and not grammar guards: the forms are whole constructs the grammar already builds nodes
 * for, so they can be named exactly ("Pascal Script has no class types") instead of failing as a syntax
 * error somewhere inside them — and `Pascal.bnf` stays as it is for every Pascal file.
 */
class PspScriptSubsetAnnotator : Annotator {

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element.containingFile !is PspFile) return
        val node = element.node ?: return
        val what = refusalOf(node) ?: return
        val anchor = PsiTreeUtil.getDeepestFirst(element)
        holder.newAnnotation(HighlightSeverity.ERROR, PascalBundle.message("psp.notInPascalScript", PascalBundle.message(what)))
            .range(anchor)
            .create()
    }

    /** The bundle key naming the form [node] is, when Pascal Script refuses it. */
    private fun refusalOf(node: ASTNode): String? {
        val type = node.elementType
        WHOLE_FORMS[type]?.let { return it }
        return when (type) {
            PascalTypes.FOR_STATEMENT -> "psp.form.forIn".takeIf { node.has(PascalTypes.IN) }
            PascalTypes.ROUTINE_DECL -> when {
                node.findChildByType(PascalTypes.ROUTINE_HEADING)?.has(PascalTypes.OPERATOR) == true -> "psp.form.operator"
                node.hasAncestor(PascalTypes.RECORD_TYPE) -> "psp.form.recordMethod"
                node.hasAncestor(PascalTypes.ROUTINE_DECL) -> "psp.form.nestedRoutine"
                else -> null
            }
            PascalTypes.ROUTINE_DIRECTIVE -> "psp.form.directive".takeIf { !node.has(PascalTypes.FORWARD) }
            PascalTypes.PARAMETER -> "psp.form.defaultParameter".takeIf { node.has(PascalTypes.EQ) }
            PascalTypes.CONST_DECL -> "psp.form.typedConstant".takeIf { node.has(PascalTypes.COLON) }
            PascalTypes.ROUTINE_TYPE -> "psp.form.methodPointer".takeIf { node.has(PascalTypes.OBJECT) }
            PascalTypes.ARRAY_TYPE -> when {
                node.has(PascalTypes.PACKED) -> "psp.form.packed"
                node.has(PascalTypes.COMMA) -> "psp.form.multiDimArray"
                else -> null
            }
            PascalTypes.RECORD_TYPE, PascalTypes.SET_TYPE -> "psp.form.packed".takeIf { node.has(PascalTypes.PACKED) }
            PascalTypes.SIMPLE_TYPE -> when {
                node.has(PascalTypes.FILE) -> "psp.form.file"
                node.has(PascalTypes.STRING) && (node.has(PascalTypes.LBRACKET) || node.has(PascalTypes.LPAREN)) -> "psp.form.shortString"
                else -> null
            }
            PascalTypes.ASSIGNMENT_OR_CALL -> "psp.form.compoundAssignment".takeIf { node.getChildren(COMPOUND).isNotEmpty() }
            PascalTypes.SEMI -> "psp.form.emptyExpression".takeIf { closesAnEmptyExpression(node) }
            else -> null
        }
    }

    private fun ASTNode.has(type: IElementType): Boolean = findChildByType(type) != null

    private fun ASTNode.hasAncestor(type: IElementType): Boolean =
        generateSequence(treeParent) { it.treeParent }.any { it.elementType === type }

    /**
     * `<%= %>`: the server's translator refuses it before any compiler sees it. Asked of the closing `%>` —
     * a `;` to the parser — because the opening delimiter is white space in the tree and is not annotated.
     */
    private fun closesAnEmptyExpression(close: ASTNode): Boolean {
        if (!close.psi.textMatches("%>")) return false
        // The builder turns every skipped token into plain white space, so the delimiter is known by its text.
        var previous = PsiTreeUtil.prevLeaf(close.psi)
        while (previous != null && previous.text.isBlank()) previous = PsiTreeUtil.prevLeaf(previous)
        return previous != null && previous.textMatches("<%=")
    }

    private companion object {
        val COMPOUND: TokenSet =
            TokenSet.create(PascalTypes.PLUS_ASSIGN, PascalTypes.MINUS_ASSIGN, PascalTypes.STAR_ASSIGN, PascalTypes.SLASH_ASSIGN)

        /** Nodes that are refused whatever they contain. */
        val WHOLE_FORMS: Map<IElementType, String> = mapOf(
            PascalTypes.CLASS_TYPE to "psp.form.classType",
            PascalTypes.CLASS_OF_TYPE to "psp.form.classType",
            PascalTypes.TYPE_HELPER_TYPE to "psp.form.classType",
            PascalTypes.POINTER_TYPE to "psp.form.pointer",
            PascalTypes.SUBRANGE_TYPE to "psp.form.subrange",
            PascalTypes.DISTINCT_TYPE to "psp.form.distinctType",
            PascalTypes.SPECIALIZED_TYPE to "psp.form.generic",
            PascalTypes.VARIANT_PART to "psp.form.variantRecord",
            PascalTypes.ABSOLUTE_CLAUSE to "psp.form.absolute",
            PascalTypes.RAISE_STATEMENT to "psp.form.raise",
            PascalTypes.EXCEPT_HANDLER to "psp.form.onHandler",
            PascalTypes.ASM_STATEMENT to "psp.form.asm",
            PascalTypes.INHERITED_STATEMENT to "psp.form.inherited",
            PascalTypes.INHERITED_EXPR to "psp.form.inherited",
            PascalTypes.USES_CLAUSE to "psp.form.uses",
            PascalTypes.RESOURCE_STRING_SECTION to "psp.form.resourcestring",
            PascalTypes.THREAD_VAR_SECTION to "psp.form.threadvar",
            PascalTypes.EXPORTS_CLAUSE to "psp.form.exports",
            PascalTypes.PROPERTY_DECL to "psp.form.property",
        )
    }
}
