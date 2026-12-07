package com.activemind.intellij.pascal.lexer

import com.activemind.intellij.pascal.lang.PascalDialect
import com.intellij.lexer.FlexAdapter

/**
 * Adapts the JFlex-generated [PascalLexer] to the platform's lexer API.
 *
 * The [dialect] is the file's (ADR-0005). Without one the lexer reads Free Pascal — which is what every
 * scan that has no file at hand must do, and what a Free Pascal project always gets.
 */
class PascalLexerAdapter(dialect: PascalDialect = PascalDialect.FREE_PASCAL) :
    FlexAdapter(PascalLexer(null).apply { setBlaise(dialect == PascalDialect.BLAISE) })
