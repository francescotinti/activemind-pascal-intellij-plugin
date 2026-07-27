package com.activemind.intellij.pascal.parser;

import com.activemind.intellij.pascal.psi.PascalTypes;
import com.intellij.lang.PsiBuilder;
import com.intellij.lang.parser.GeneratedParserUtilBase;
import com.intellij.psi.tree.IElementType;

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

    /**
     * Consumes exactly one token, whatever it is.
     *
     * Exists for `asm … end`, whose contents are a different language. The plugin has no business parsing
     * assembly, but it does need to know where the block ends, so the body is swallowed token by token up
     * to `end`. Always advances, so a rule built on it cannot loop.
     */
    public static boolean consumeAnyToken(PsiBuilder builder, int level) {
        if (builder.eof()) {
            return false;
        }
        builder.advanceLexer();
        return true;
    }

    /**
     * Zero-width guard: does the routine whose header was just parsed actually have a body?
     *
     * Without it, `routineBody` — which begins with `declaration*` — is attempted for EVERY routine,
     * including the body-less ones that fill an `interface` section. Each attempt swallows the following
     * declarations, fails to find `begin`, and backtracks; the next attempt repeats it one declaration
     * further along. **Thirty** body-less declarations in one interface section were enough to hang the
     * parser outright — and because the generated recursion guards are never reached, a
     * `ProgressIndicator` cannot cancel it, so in the IDE that is a frozen editor rather than a slow one.
     * Found by running the parser over the Free Pascal RTL.
     *
     * Two steps, cheapest first:
     *
     *  1. If the very next token opens a body or a local declaration section, the answer is yes — a
     *     body-less declaration is never followed by `var`, since only a routine with a body has locals.
     *  2. Otherwise scan ahead for `begin`/`asm`, stopping at `implementation` or end of file. This is
     *     what separates the two cases that look identical at one token of lookahead: inside an
     *     `interface` section there is no `begin` at all before `implementation`, while a routine with a
     *     nested routine before its body does have one.
     *
     * Running out of window answers "no", which is the safe direction: the routine is parsed as a
     * declaration, and a body that really was there becomes a local error rather than a hang.
     */
    public static boolean routineHasBody(PsiBuilder builder, int level) {
        IElementType next = builder.lookAhead(0);
        if (next == PascalTypes.BEGIN || next == PascalTypes.ASM || startsLocalSection(next)) {
            return true;
        }

        for (int at = 0; at < MAX_BODY_LOOKAHEAD; at++) {
            IElementType token = builder.lookAhead(at);
            if (token == null || token == PascalTypes.IMPLEMENTATION) {
                return false;
            }
            if (token == PascalTypes.BEGIN || token == PascalTypes.ASM) {
                return true;
            }
        }
        return false;
    }

    private static boolean startsLocalSection(IElementType token) {
        return token == PascalTypes.VAR
                || token == PascalTypes.CONST
                || token == PascalTypes.TYPE
                || token == PascalTypes.LABEL
                || token == PascalTypes.RESOURCESTRING
                || token == PascalTypes.THREADVAR;
    }

    /**
     * How far to look for a `begin`.
     *
     * Small on purpose. The window only has to span the *header* of a nested routine — its own `begin`
     * follows within a few dozen tokens — because every other shape of body is already answered by the
     * one-token check above.
     *
     * A larger window is not free: the scan runs once per routine, so a window proportional to the
     * section would make the guard itself quadratic. At 2 000 tokens, 800 declarations took 1 967 ms and
     * the per-declaration cost was still climbing; the point of a guard is to remove a cost, not relocate
     * it.
     */
    private static final int MAX_BODY_LOOKAHEAD = 64;

    /** Longest plausible type-argument list, in tokens. A runaway scan must never be possible. */
    private static final int MAX_LOOKAHEAD = 48;

    /**
     * Zero-width guard: does a Delphi-style type-argument list start here, in a TYPE position?
     *
     * Delphi writes `TList<Integer>` where objfpc requires `specialize TList<Integer>`, which makes
     * `<` ambiguous with "less than". A type position cannot hold a comparison in practice, so a
     * balanced scan over plausible type tokens is enough here.
     */
    public static boolean typeArgumentListAhead(PsiBuilder builder, int level) {
        return scanTypeArguments(builder, false);
    }

    /**
     * The same guard for an EXPRESSION position, where `<` really is a comparison most of the time.
     *
     * A balanced scan alone is not sufficient: `WriteLn(A < B, C > D)` does contain a matching `>`,
     * and fpc 3.2.3 compiles it as two comparisons. The discriminator is what FOLLOWS the `>` — a
     * type-argument list in an expression can only be continued by `.` (`TList<Integer>.Create`) or
     * `(` (a generic call). An identifier after `>` means the `<` was an operator.
     */
    public static boolean typeArgumentListAheadInExpr(PsiBuilder builder, int level) {
        return scanTypeArguments(builder, true);
    }

    private static boolean scanTypeArguments(PsiBuilder builder, boolean requireMemberAccessFollow) {
        int at = 0;
        if (builder.lookAhead(at) != PascalTypes.IDENTIFIER) {
            return false;
        }
        at++;
        // Skip a dotted name: `Collections.TList<Integer>`.
        while (builder.lookAhead(at) == PascalTypes.DOT
                && builder.lookAhead(at + 1) == PascalTypes.IDENTIFIER) {
            at += 2;
        }
        if (builder.lookAhead(at) != PascalTypes.LT) {
            return false;
        }
        at++;

        int depth = 1;
        for (int scanned = 0; depth > 0; scanned++) {
            if (scanned > MAX_LOOKAHEAD) {
                return false;
            }
            IElementType token = builder.lookAhead(at);
            if (token == null) {
                return false; // end of file: nothing to balance against
            } else if (token == PascalTypes.LT) {
                depth++;
            } else if (token == PascalTypes.GT) {
                depth--;
            } else if (!isPlausibleTypeArgumentToken(token)) {
                return false;
            }
            at++;
        }

        if (!requireMemberAccessFollow) {
            return true;
        }
        IElementType follow = builder.lookAhead(at);
        return follow == PascalTypes.DOT || follow == PascalTypes.LPAREN;
    }

    /**
     * Tokens a type-argument list may contain.
     *
     * Deliberately narrow: every token accepted here widens the set of comparisons that could be
     * mistaken for generics. A string literal, a number or an operator immediately rules the
     * construct out — which is what saves `WriteLn(A < B, ' ', C > D)`.
     */
    private static boolean isPlausibleTypeArgumentToken(IElementType token) {
        return token == PascalTypes.IDENTIFIER
                || token == PascalTypes.DOT
                || token == PascalTypes.COMMA
                || token == PascalTypes.STRING
                || token == PascalTypes.FILE
                || token == PascalTypes.CARET;
    }
}
