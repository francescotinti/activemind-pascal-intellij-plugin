package com.activemind.intellij.pascal.resolve

import com.activemind.intellij.pascal.psi.PascalNamedElement
import com.activemind.intellij.pascal.psi.PascalTypeDecl
import com.activemind.intellij.pascal.stubs.PascalDeclarationStub
import com.activemind.intellij.pascal.stubs.declaresBodyOf
import com.intellij.psi.PsiElement
import com.intellij.psi.StubBasedPsiElement

/**
 * `TStream = class;` … `TStream = class(TObject) … end;` — a forward declaration and the complete one share a
 * name, and every lookup by name used to return the first in file order: the forward one, a type without a
 * body, so `Stream.Read` found no member and `Ctrl+B` landed on the one-liner. Wherever declarations are
 * collected by name — the scope walk, the imported symbols, the overload candidates — the complete declaration
 * is preferred, and the forward one is kept only when nothing else is there.
 *
 * Decided from the stub when the file is not loaded (`declaresBody`, false for a forward since 1.31.0) and
 * from the AST otherwise; the two agree by construction (same function). An alias that happens to share a
 * name with a class elsewhere is demoted too — a case no real code has.
 */
object PascalForwardDeclarations {

    fun declaresBody(declaration: PascalTypeDecl): Boolean {
        val stub = (declaration as? StubBasedPsiElement<*>)?.stub as? PascalDeclarationStub<*>
        if (stub != null) return stub.declaresBody
        return declaresBodyOf(declaration)
    }

    /** [candidates] without the forward declarations, unless that would leave nothing. */
    fun <T : PascalNamedElement> preferComplete(candidates: List<T>): List<T> {
        if (candidates.size < 2) return candidates
        val complete = candidates.filter { it !is PascalTypeDecl || declaresBody(it) }
        return if (complete.isEmpty()) candidates else complete
    }
}
