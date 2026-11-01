package com.activemind.intellij.pascal.directives

/**
 * A compiler directive, decomposed (CLAUDE.md §20.4, §20.5).
 *
 * The lexer emits `{$…}` as one opaque token; this is where it acquires meaning. Kept as pure text
 * analysis so it can be tested without a platform, and so the same parsing serves include navigation and
 * conditional evaluation rather than each growing its own.
 */
data class PascalDirective(val name: String, val argument: String) {

    val kind: PascalDirectiveKind get() = PascalDirectiveKind.of(name)

    companion object {
        /**
         * Reads `{$NAME argument}` or `(*$NAME argument*)`.
         *
         * `{$I file.inc}` and `{$INCLUDE file.inc}` both appear in real code, and a directive name may be
         * followed immediately by its argument with no space (`{$I%DATE%}` is a different thing entirely,
         * but `{$IFDEF X}` is not), so the split is on the first whitespace only.
         */
        fun parse(text: String): PascalDirective? {
            val inner = when {
                text.startsWith("{\$") && text.endsWith("}") -> text.substring(2, text.length - 1)
                text.startsWith("(*\$") && text.endsWith("*)") -> text.substring(3, text.length - 2)
                else -> return null
            }.trim()
            if (inner.isEmpty()) return null

            val split = inner.indexOfFirst { it.isWhitespace() }
            return if (split < 0) {
                PascalDirective(inner, "")
            } else {
                PascalDirective(inner.substring(0, split), inner.substring(split + 1).trim())
            }
        }
    }
}

/**
 * The directives the plugin understands. Everything else is preserved and ignored.
 *
 * Every conditional form has a kind of its own, including the ones the plugin cannot evaluate
 * (`IF_OPTION`): the evaluator must open a frame for each of them, or their `{$ENDIF}` would close the
 * enclosing conditional — which is what happened while `{$IF}` and `{$IFOPT}` were `OTHER` (1.25.0).
 */
enum class PascalDirectiveKind {
    INCLUDE,
    IF_DEFINED,
    IF_NOT_DEFINED,
    IF_EXPRESSION,
    IF_OPTION,
    ELSE_IF,
    ELSE_BRANCH,
    END_IF,
    DEFINE,
    UNDEFINE,
    MODE,
    OTHER,
    ;

    companion object {
        fun of(name: String): PascalDirectiveKind = when (name.lowercase()) {
            // `$I` is also the short form of `$IOCHECKS` when followed by +/-, which `INCLUDE` is not;
            // that case is rejected where the argument is read, not here.
            "i", "include" -> INCLUDE
            "ifdef" -> IF_DEFINED
            "ifndef" -> IF_NOT_DEFINED
            "if", "ifc" -> IF_EXPRESSION
            "ifopt" -> IF_OPTION
            "elseif", "elifc" -> ELSE_IF
            "else", "elsec" -> ELSE_BRANCH
            "endif", "ifend", "endc" -> END_IF
            "define", "definec" -> DEFINE
            "undef", "undefc" -> UNDEFINE
            "mode" -> MODE
            else -> OTHER
        }
    }
}
