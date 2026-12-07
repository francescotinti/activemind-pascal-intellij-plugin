package com.activemind.intellij.pascal.lang

/**
 * Which language a Pascal file is written in, as far as the lexer and the parser are concerned (ADR-0005).
 *
 * A property of the **file**, decided by the compiler its project builds with — never a guess from the
 * text. Free Pascal is the default everywhere a dialect is not given: a form only Blaise has is then the
 * syntax error fpc says it is, and a Free Pascal project is read exactly as it was before Blaise existed
 * here.
 */
enum class PascalDialect {
    FREE_PASCAL,

    /** Multi-line strings, digit separators, and the declarations and expressions gated in `Pascal.bnf`. */
    BLAISE,
}
