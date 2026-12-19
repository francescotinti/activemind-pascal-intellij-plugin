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
import java.util.Locale

/**
 * What a page may not contain, because the compiler of a page is the **server's page interpreter** and not
 * Free Pascal (ADR-0005: the dialect is the compiler's).
 *
 * A page is read with the grammar of Object Pascal, which is far larger than what the interpreter compiles:
 * without this the editor would show as correct a page its server refuses. Every form reported here was
 * **measured** on 2026-12-19 against the server itself (`pspd --dev` on a local port, one page per form,
 * server 13c99c6, the interpreter written in Blaise) and answered with a compilation error; the forms in the
 * same table that compiled are the "accepted" half of `PspScriptSubsetTest`. Nothing is reported on a guess
 * — what was not measured is left alone. Until 1.51.0 the table was Pascal Script's: enumerations, sets,
 * `with`, `goto`, fixed-length arrays and routine types compiled there and classes did not.
 *
 * Measured as refused and **not** reported, because the tree alone does not show them: a type conversion
 * `T(O)`, two routines of the same name, `class(TObject)`, an `&name`, a record constant, and a
 * `{$IFDEF}`, which the interpreter reads as a comment (both branches are compiled).
 *
 * An annotator and not grammar guards: the forms are whole constructs the grammar already builds nodes
 * for, so they can be named exactly ("… does not accept 'with'") instead of failing as a syntax error
 * somewhere inside them — and `Pascal.bnf` stays as it is for every Pascal file.
 */
class PspScriptSubsetAnnotator : Annotator {

    override fun annotate(element: PsiElement, holder: AnnotationHolder) {
        if (element.containingFile !is PspFile) return
        val node = element.node ?: return
        val what = refusalOf(node) ?: return
        val anchor = PsiTreeUtil.getDeepestFirst(element)
        holder.newAnnotation(HighlightSeverity.ERROR, PascalBundle.message("psp.notInPages", PascalBundle.message(what)))
            .range(anchor)
            .create()
    }

    /** The bundle key naming the form [node] is, when the interpreter refuses it. */
    private fun refusalOf(node: ASTNode): String? {
        val type = node.elementType
        WHOLE_FORMS[type]?.let { return it }
        return when (type) {
            PascalTypes.CLASS_TYPE -> when {
                node.has(PascalTypes.INTERFACE) || node.has(PascalTypes.OBJECT) -> "psp.form.interfaceObject"
                node.has(PascalTypes.PACKED) -> "psp.form.packed"
                else -> null
            }
            // `class abstract`, `class sealed`: the grammar reads the word where a visibility marker stands.
            PascalTypes.VISIBILITY_SECTION -> "psp.form.classModifier".takeIf { node.firstWord() !in VISIBILITY_WORDS }
            PascalTypes.FOR_STATEMENT -> "psp.form.forIn".takeIf { node.has(PascalTypes.IN) }
            PascalTypes.ROUTINE_DECL -> {
                val heading = node.findChildByType(PascalTypes.ROUTINE_HEADING)
                when {
                    heading?.has(PascalTypes.OPERATOR) == true -> "psp.form.operator"
                    heading?.has(PascalTypes.DESTRUCTOR) == true -> "psp.form.destructor"
                    node.has(PascalTypes.CLASS) -> "psp.form.classMethod"
                    node.hasAncestor(PascalTypes.RECORD_TYPE) -> "psp.form.recordMethod"
                    node.hasAncestor(PascalTypes.ROUTINE_DECL) -> "psp.form.nestedRoutine"
                    else -> null
                }
            }
            PascalTypes.ROUTINE_DIRECTIVE -> "psp.form.directive".takeIf { node.firstWord() !in DIRECTIVES }
            PascalTypes.PARAMETER -> "psp.form.defaultParameter".takeIf { node.has(PascalTypes.EQ) }
            PascalTypes.VAR_DECL -> "psp.form.initializedVariable".takeIf { node.has(PascalTypes.EQ) }
            PascalTypes.CONST_SECTION -> when {
                node.hasAncestor(PascalTypes.CLASS_TYPE) -> "psp.form.classConst"
                node.hasAncestor(PascalTypes.ROUTINE_DECL) -> "psp.form.localConst"
                else -> null
            }
            PascalTypes.PROPERTY_DECL -> "psp.form.indexedProperty".takeIf { node.has(PascalTypes.LBRACKET) }
            PascalTypes.ARRAY_TYPE -> when {
                node.has(PascalTypes.PACKED) -> "psp.form.packed"
                node.has(PascalTypes.LBRACKET) -> "psp.form.fixedArray"
                else -> null
            }
            PascalTypes.RECORD_TYPE -> "psp.form.packed".takeIf { node.has(PascalTypes.PACKED) }
            PascalTypes.SIMPLE_TYPE -> when {
                node.has(PascalTypes.FILE) -> "psp.form.file"
                node.has(PascalTypes.STRING) && (node.has(PascalTypes.LBRACKET) || node.has(PascalTypes.LPAREN)) -> "psp.form.shortString"
                else -> null
            }
            PascalTypes.ASSIGNMENT_OR_CALL -> when {
                node.getChildren(COMPOUND).isNotEmpty() -> "psp.form.compoundAssignment"
                isExitWithAValue(node) -> "psp.form.exitValue"
                else -> null
            }
            PascalTypes.RELATIONAL_EXPR -> "psp.form.inOperator".takeIf { node.has(PascalTypes.IN) }
            PascalTypes.MULTIPLICATIVE_EXPR -> "psp.form.asOperator".takeIf { node.has(PascalTypes.AS) }
            PascalTypes.INHERITED_STATEMENT, PascalTypes.INHERITED_EXPR ->
                "psp.form.inheritedOutside".takeIf { !node.hasAncestor(PascalTypes.ROUTINE_DECL) }
            PascalTypes.SEMI -> "psp.form.emptyExpression".takeIf { closesAnEmptyExpression(node) }
            PascalTypes.DECLARATION -> "psp.form.declarationInStatements".takeIf { node.treeParent?.psi is PspFile && opensWith(node) == "<%" }
            else -> null
        }
    }

    private fun ASTNode.has(type: IElementType): Boolean = findChildByType(type) != null

    private fun ASTNode.hasAncestor(type: IElementType): Boolean =
        generateSequence(treeParent) { it.treeParent }.any { it.elementType === type }

    private fun ASTNode.firstWord(): String = PsiTreeUtil.getDeepestFirst(psi).text.lowercase(Locale.ROOT)

    /**
     * The delimiter of the block [node] starts in. The server puts what a `<% %>` block holds between the
     * `begin` and the `end` of the one script, where no declaration can stand; the editor reads a declaration
     * wherever one starts, so it has to say so itself.
     */
    private fun opensWith(node: ASTNode): String? {
        var leaf = PsiTreeUtil.prevLeaf(node.psi)
        while (leaf != null && leaf.text !in OPENERS) leaf = PsiTreeUtil.prevLeaf(leaf)
        return leaf?.text
    }

    /** `Exit(1)`: the interpreter has `Exit` alone; the value goes through `Result`. */
    private fun isExitWithAValue(statement: ASTNode): Boolean {
        val call = statement.findChildByType(PascalTypes.POSTFIX_EXPR) ?: return false
        return call.has(PascalTypes.ARGUMENT_LIST) &&
            call.findChildByType(PascalTypes.REFERENCE_EXPR)?.text.equals("exit", ignoreCase = true)
    }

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

        /** Measured: `strict private` and `published` compile too. */
        val VISIBILITY_WORDS: Set<String> = setOf("private", "protected", "public", "published", "strict")

        val OPENERS: Set<String> = setOf("<%", "<%!", "<%=")

        val DIRECTIVES: Set<String> = setOf("forward", "virtual", "override", "abstract")

        /** Nodes that are refused whatever they contain. */
        val WHOLE_FORMS: Map<IElementType, String> = mapOf(
            PascalTypes.CLASS_OF_TYPE to "psp.form.classOf",
            PascalTypes.TYPE_HELPER_TYPE to "psp.form.helper",
            PascalTypes.HELPER_SUFFIX to "psp.form.helper",
            PascalTypes.CLASS_VAR_SECTION to "psp.form.classVar",
            PascalTypes.ENUM_TYPE to "psp.form.enumeration",
            PascalTypes.SET_TYPE to "psp.form.set",
            PascalTypes.SET_CONSTRUCTOR to "psp.form.set",
            PascalTypes.ROUTINE_TYPE to "psp.form.routineType",
            PascalTypes.POINTER_TYPE to "psp.form.pointer",
            PascalTypes.SUBRANGE_TYPE to "psp.form.subrange",
            PascalTypes.DISTINCT_TYPE to "psp.form.distinctType",
            PascalTypes.SPECIALIZED_TYPE to "psp.form.generic",
            PascalTypes.VARIANT_PART to "psp.form.variantRecord",
            PascalTypes.ABSOLUTE_CLAUSE to "psp.form.absolute",
            PascalTypes.RAISE_STATEMENT to "psp.form.raise",
            PascalTypes.EXCEPT_HANDLER to "psp.form.onHandler",
            PascalTypes.WITH_STATEMENT to "psp.form.with",
            PascalTypes.GOTO_STATEMENT to "psp.form.goto",
            PascalTypes.LABEL_SECTION to "psp.form.goto",
            PascalTypes.ASM_STATEMENT to "psp.form.asm",
            PascalTypes.USES_CLAUSE to "psp.form.uses",
            PascalTypes.RESOURCE_STRING_SECTION to "psp.form.resourcestring",
            PascalTypes.THREAD_VAR_SECTION to "psp.form.threadvar",
            PascalTypes.EXPORTS_CLAUSE to "psp.form.exports",
        )
    }
}
