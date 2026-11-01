package com.activemind.intellij.pascal.refactoring

import com.activemind.intellij.pascal.psi.PascalArgumentList
import com.activemind.intellij.pascal.psi.PascalInheritedExpr
import com.activemind.intellij.pascal.psi.PascalInheritedStatement
import com.activemind.intellij.pascal.psi.PascalPostfixExpr
import com.activemind.intellij.pascal.psi.PascalReferenceExpr
import com.activemind.intellij.pascal.psi.PascalTypes
import com.intellij.psi.PsiElement
import com.intellij.psi.PsiReference
import com.intellij.psi.util.PsiTreeUtil

/**
 * What a reference to a routine is, from the point of view of a signature change.
 *
 * `Foo(1, 2)` parses as a `postfixExpr` holding the `referenceExpr` and an `argumentList`; `a.b.c(x)` is
 * one flat `postfixExpr` whose `MemberReference` sits on the last identifier; `inherited Foo(x)` keeps its
 * argument list as a child; and in expression position `inherited Foo` has the list as the first postfix
 * op of the enclosing expression. The argument list is the one whose previous visible leaf — skipping
 * the `(` — is the identifier the reference points at, the mirror of `PascalParameterInfoHandler`.
 */
sealed interface PascalCallSite {
    /** A call with an argument list, possibly empty `()`. */
    data class WithArguments(val identifier: PsiElement, val argumentList: PascalArgumentList) : PascalCallSite

    /** A call without a list — `Foo;` or `X := Calc;` — where a new list can be inserted after [identifier]. */
    data class Bare(val identifier: PsiElement) : PascalCallSite

    /** A mention that is not a call and cannot be rewritten: `@Foo`, a `uses` item, a property accessor. */
    data class NotACall(val element: PsiElement) : PascalCallSite
}

object PascalCallSites {

    fun classify(reference: PsiReference): PascalCallSite {
        val element = reference.element
        val identifier = identifierAt(element, reference) ?: return PascalCallSite.NotACall(element)

        if (addressTaken(identifier)) return PascalCallSite.NotACall(element)

        val list: PascalArgumentList? = when (element) {
            is PascalInheritedStatement -> element.argumentList
            is PascalInheritedExpr -> (element.parent as? PascalPostfixExpr)
                ?.takeIf { it.expr === element }
                ?.argumentListList
                ?.firstOrNull()
            is PascalReferenceExpr -> (element.parent as? PascalPostfixExpr)
                ?.takeIf { it.expr === element }
                ?.argumentListList
                ?.firstOrNull { callee(it) === identifier }
            is PascalPostfixExpr -> element.argumentListList.firstOrNull { callee(it) === identifier }
            else -> null
        }
        return if (list != null) PascalCallSite.WithArguments(identifier, list) else PascalCallSite.Bare(identifier)
    }

    /** The IDENTIFIER leaf the reference's range covers. */
    private fun identifierAt(element: PsiElement, reference: PsiReference): PsiElement? {
        val start = element.textRange.startOffset + reference.rangeInElement.startOffset
        val leaf = element.containingFile.findElementAt(start) ?: return null
        return leaf.takeIf { it.node.elementType == PascalTypes.IDENTIFIER }
    }

    /** The identifier a list applies to: the visible leaf before its `(`. */
    private fun callee(list: PascalArgumentList): PsiElement? {
        var previous = PsiTreeUtil.prevVisibleLeaf(list)
        if (previous?.node?.elementType == PascalTypes.LPAREN) previous = PsiTreeUtil.prevVisibleLeaf(previous)
        return previous?.takeIf { it.node.elementType == PascalTypes.IDENTIFIER }
    }

    /** `@Foo` takes the routine's address: the arity is the pointer type's business, not the call's. */
    private fun addressTaken(identifier: PsiElement): Boolean {
        val previous = PsiTreeUtil.prevVisibleLeaf(identifier) ?: return false
        return previous.node.elementType == PascalTypes.AT
    }
}
