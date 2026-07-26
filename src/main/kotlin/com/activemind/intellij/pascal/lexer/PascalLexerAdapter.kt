package com.activemind.intellij.pascal.lexer

import com.intellij.lexer.FlexAdapter

/** Adapts the JFlex-generated [PascalLexer] to the platform's lexer API. */
class PascalLexerAdapter : FlexAdapter(PascalLexer(null))
