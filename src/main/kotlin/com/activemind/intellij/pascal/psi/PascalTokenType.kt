package com.activemind.intellij.pascal.psi

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.intellij.psi.tree.IElementType

/** Token type produced by the lexer. Referenced from Pascal.bnf via `tokenTypeClass`. */
class PascalTokenType(debugName: String) : IElementType(debugName, PascalLanguage) {
    override fun toString(): String = "Pascal:" + super.toString()
}
