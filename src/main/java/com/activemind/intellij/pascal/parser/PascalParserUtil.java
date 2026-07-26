package com.activemind.intellij.pascal.parser;

import com.activemind.intellij.pascal.psi.PascalTypes;
import com.intellij.lang.PsiBuilder;
import com.intellij.lang.parser.GeneratedParserUtilBase;

/**
 * Parser helpers callable from {@code Pascal.bnf} through the {@code <<...>>} external-rule syntax.
 *
 * <p>Java rather than Kotlin on purpose: the generated parser inherits the statics of
 * {@link GeneratedParserUtilBase} from this class, and a Kotlin {@code object} exposes them through
 * a different shape. This class must therefore extend {@code GeneratedParserUtilBase} directly.
 */
public class PascalParserUtil extends GeneratedParserUtilBase {

    /**
     * Matches a CONTEXTUAL keyword: a word that steers the grammar in one position and is an
     * ordinary identifier everywhere else (docs/GRAMMAR-DESIGN.md decision 1).
     *
     * <p>Such words must NOT become lexer keywords: {@code helper} is a legal member, variable and
     * type name, and promoting it would break code that Free Pascal accepts. So the lexer keeps
     * emitting {@code IDENTIFIER} and the decision is made here, where the grammatical context is
     * known.
     *
     * <p>{@code equalsIgnoreCase} is used deliberately: unlike {@code toLowerCase()} it is
     * specified to be locale-independent, so it agrees with the project's canonical
     * {@code toPascalKey()} (Locale.ROOT) and cannot misbehave under a Turkish locale. Pascal
     * identifiers are ASCII in this lexer, which makes the two definitions equivalent here.
     */
    public static boolean contextualKeyword(PsiBuilder builder, int level, String keyword) {
        if (builder.getTokenType() != PascalTypes.IDENTIFIER) {
            return false;
        }
        String text = builder.getTokenText();
        if (text == null || !text.equalsIgnoreCase(keyword)) {
            return false;
        }
        builder.advanceLexer();
        return true;
    }
}
