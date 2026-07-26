package com.activemind.intellij.pascal.psi

import com.activemind.intellij.pascal.lang.PascalLanguage
import com.intellij.psi.tree.IElementType

/** Composite element type produced by the parser. Referenced from Pascal.bnf. */
class PascalElementType(debugName: String) : IElementType(debugName, PascalLanguage)
