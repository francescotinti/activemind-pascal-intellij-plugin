package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalTypes
import com.activemind.intellij.pascal.stubs.PascalNamedStub
import com.activemind.intellij.pascal.util.toPascalKey
import com.intellij.psi.PsiElement
import com.intellij.psi.StubBasedPsiElement

/**
 * Every name a declaration introduces.
 *
 * `A, B: Integer` is ONE PSI element declaring TWO names, and `getName()` can only return one of them.
 * Comparing against that single name meant exactly one of the two ever resolved — and which one depended
 * on how `getName()` happened to pick, so the answer also differed between the AST and the stub. The
 * unresolved-reference inspection is what finally made it visible, by reporting the second parameter of
 * `function Add(A, B: Integer)` in an entirely correct program.
 *
 * The stub already stores the full list, so a stub-backed declaration answers without touching the AST.
 */
object PascalDeclaredNames {

    /** All names of [declaration], in declaration order. */
    fun of(declaration: PsiElement): List<String> {
        (declaration as? StubBasedPsiElement<*>)?.stub?.let { stub ->
            if (stub is PascalNamedStub<*> && stub.names.isNotEmpty()) return stub.names
        }

        val fromList = declaration.node
            ?.findChildByType(PascalTypes.IDENTIFIER_LIST)
            ?.getChildren(null)
            ?.filter { it.elementType == PascalTypes.IDENTIFIER }
            ?.map { it.text }
            .orEmpty()

        return fromList.ifEmpty { listOfNotNull((declaration as? PascalNamedElement)?.name) }
    }

    /** Whether [declaration] introduces [name], case-insensitively as Pascal requires. */
    fun declares(declaration: PsiElement, name: String): Boolean {
        val key = name.toPascalKey()
        return of(declaration).any { it.toPascalKey() == key }
    }
}
