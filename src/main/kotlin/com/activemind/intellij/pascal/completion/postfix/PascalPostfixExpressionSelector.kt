package com.activemind.intellij.pascal.completion.postfix

import com.activemind.intellij.pascal.psi.PascalAssignmentOrCall
import com.activemind.intellij.pascal.psi.PascalStatement
import com.activemind.intellij.pascal.psi.PascalTokenSets
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.resolve.PascalMemberResolution
import com.activemind.intellij.pascal.types.PascalHeritageResolver
import com.activemind.intellij.pascal.types.PascalType
import com.activemind.intellij.pascal.types.PascalTypeKind
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.codeInsight.template.postfix.templates.PostfixTemplateExpressionSelectorBase
import com.intellij.openapi.editor.Document
import com.intellij.openapi.util.Condition
import com.intellij.openapi.util.Conditions
import com.intellij.psi.PsiElement
import com.intellij.psi.util.PsiTreeUtil

/**
 * The expression a postfix key applies to: the whole expression of a **statement**, and nothing else.
 *
 * `Done.if` is a member chain to the parser, so once the platform has removed the key the text left is
 * a bare `Done` in statement position — an `assignmentOrCall` with one expression and no `:=`. That is
 * the only place a postfix template makes sense: on the right of an assignment it would wrap an
 * expression that has somewhere to go, and in a `uses` clause or a declaration there is no statement
 * to turn into an `if`. The rule excludes those by construction rather than by listing them.
 *
 * The whole statement expression is offered, not the last link of the chain: `A + B.if` becomes
 * `if A + B then`, which is what a reader of the statement meant.
 *
 * The leaf is taken at `offset - 1` from the file, as the platform's own selectors do, because the
 * context element at `offset` is usually the whitespace after the expression and climbs nowhere useful.
 */
internal class PascalPostfixExpressionSelector(
    condition: Condition<in PsiElement> = Conditions.alwaysTrue(),
) : PostfixTemplateExpressionSelectorBase(condition) {

    override fun getNonFilteredExpressions(context: PsiElement, document: Document, offset: Int): List<PsiElement> {
        val file = context.containingFile ?: return emptyList()
        // A bare expression in a debugger fragment parses as a statement; `.if` and friends make no sense there (1.43.0).
        if ((file as? com.activemind.intellij.pascal.psi.PascalFile)?.isDebuggerFragment == true) return emptyList()
        val leaf = file.findElementAt(maxOf(offset - 1, 0)) ?: return emptyList()
        val type = leaf.node?.elementType
        if (type != null && (PascalTokenSets.COMMENTS.contains(type) || type == PascalTypes.STRING_LITERAL)) {
            return emptyList()
        }

        val call = PsiTreeUtil.getParentOfType(leaf, PascalAssignmentOrCall::class.java, false) ?: return emptyList()
        if (call.exprList.size != 1 || call.parent !is PascalStatement) return emptyList()
        return listOf(call.exprList[0])
    }
}

/**
 * What the type of an expression allows, for the templates whose text depends on it.
 *
 * `null` from [PascalMemberResolution.typeOfExpressionOrNull] is treated as [PascalType.Unknown]: today
 * most function results type as Unknown, and a template that vanished on Unknown would vanish exactly
 * where it is used. Only `.for` refuses Unknown, because its text differs by type and a wrong guess
 * would be worse than no offer.
 */
internal object PascalPostfixTyping {

    fun typeOf(expression: PsiElement): PascalType =
        PascalMemberResolution.typeOfExpressionOrNull(expression) ?: PascalType.Unknown

    fun isIntegerLike(type: PascalType): Boolean =
        type is PascalType.Primitive && type.name.toPascalKey() in INTEGERS

    fun isArray(type: PascalType): Boolean = type is PascalType.Array

    /** Something `= nil` can be true of: a pointer, a class or interface instance, or an unknown. */
    fun canBeNil(type: PascalType): Boolean = when (type) {
        is PascalType.Pointer, PascalType.Unknown, is PascalType.UnresolvedNamed, is PascalType.TypeParameter -> true
        is PascalType.Primitive -> type.name.toPascalKey() == "pointer"
        is PascalType.Named -> kindOf(type).let { it == PascalTypeKind.CLASS || it == PascalTypeKind.INTERFACE || it == PascalTypeKind.UNKNOWN }
        is PascalType.Specialized -> canBeNil(type.generic)
        else -> false
    }

    /** Something `with` can open: a record, an object or a class, or an unknown. */
    fun hasMembers(type: PascalType): Boolean = when (type) {
        PascalType.Unknown, is PascalType.UnresolvedNamed -> true
        is PascalType.Named -> kindOf(type) != PascalTypeKind.INTERFACE
        is PascalType.Specialized -> hasMembers(type.generic)
        is PascalType.Pointer -> hasMembers(type.target)
        else -> false
    }

    private fun kindOf(type: PascalType.Named): PascalTypeKind =
        type.body?.let { PascalHeritageResolver.kindOf(it) } ?: PascalTypeKind.UNKNOWN

    private val INTEGERS = setOf(
        "integer", "cardinal", "byte", "word", "longint", "longword", "int64", "qword", "shortint", "smallint",
        // Blaise's. No dialect check here: a name is a Primitive only under the compiler that has it
        // (`PascalPrimitiveTypes`), so `Int32` cannot arrive from a Free Pascal project.
        "int", "int8", "int16", "int32", "uint", "uint8", "uint16", "uint32", "uint64",
    )
}
