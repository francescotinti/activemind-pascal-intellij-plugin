package com.activemind.intellij.pascal.psi

import com.intellij.psi.PsiElement
import com.intellij.psi.PsiNameIdentifierOwner

/**
 * Common contract for every Pascal declaration that introduces a name
 * (unit, type, routine, constant, variable, field, property, parameter).
 *
 * Implementations must keep the source casing in [getName]; case-insensitive matching is done by
 * callers through `toPascalKey()`.
 */
interface PascalNamedElement : PsiNameIdentifierOwner {

    /** The identifier token carrying the declared name, if the declaration is complete. */
    override fun getNameIdentifier(): PsiElement?
}
