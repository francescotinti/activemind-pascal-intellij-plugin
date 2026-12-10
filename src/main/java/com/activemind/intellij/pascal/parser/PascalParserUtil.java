package com.activemind.intellij.pascal.parser;

import com.activemind.intellij.pascal.psi.PascalTypes;
import com.intellij.lang.PsiBuilder;
import com.intellij.lang.parser.GeneratedParserUtilBase;
import com.intellij.openapi.util.Key;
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
    private static final java.util.Set<String> VARIABLE_DIRECTIVES =
        java.util.Set.of("cvar", "export", "external", "public");

    private static final java.util.Set<String> CALLING_CONVENTIONS = java.util.Set.of(
        "cdecl", "cppdecl", "stdcall", "safecall", "register", "pascal", "mwpascal", "hardfloat", "softfloat",
        "varargs", "winapi", "syscall", "oldfpccall", "ms_abi_default", "ms_abi_cdecl", "sysv_abi_default",
        "sysv_abi_cdecl", "vectorcall", "interrupt", "nostackframe", "saveregisters", "local", "noreturn");

    /**
     * A variable directive word (`cvar`, `export`, `external`, `public`) at the start of a token run that is
     * not itself a declaration: the next token is not `:` or `,`, so `public: Integer;` stays a variable.
     */
    public static boolean variableDirectiveWord(PsiBuilder builder, int level) {
        return contextualWordIn(builder, VARIABLE_DIRECTIVES, /* requireSemicolonNext */ false);
    }

    /** A calling convention word followed by `;` — `cdecl;` after a procedural type declaration. */
    public static boolean callingConventionWord(PsiBuilder builder, int level) {
        return contextualWordIn(builder, CALLING_CONVENTIONS, /* requireSemicolonNext */ true);
    }

    private static boolean contextualWordIn(PsiBuilder builder, java.util.Set<String> words, boolean requireSemicolonNext) {
        if (builder.getTokenType() != PascalTypes.IDENTIFIER) {
            return false;
        }
        String text = builder.getTokenText();
        if (text == null || !words.contains(text.toLowerCase(java.util.Locale.ROOT))) {
            return false;
        }
        com.intellij.psi.tree.IElementType next = builder.lookAhead(1);
        if (requireSemicolonNext ? next != PascalTypes.SEMI : (next == PascalTypes.COLON || next == PascalTypes.COMMA)) {
            return false;
        }
        if (words == CALLING_CONVENTIONS) {
            routineDirectiveCheck(builder, 0);
        }
        builder.advanceLexer();
        return true;
    }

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

    private static final Key<com.activemind.intellij.pascal.lang.PascalDialect> DIALECT = Key.create("pascal.dialect");

    /** Called once by `PascalFileElementType`, before the parse: the dialect of the file being parsed (ADR-0005). */
    public static void setDialect(PsiBuilder builder, com.activemind.intellij.pascal.lang.PascalDialect dialect) {
        builder.putUserData(DIALECT, dialect);
    }

    /**
     * Zero-width guard in front of every rule only Blaise has: true when the file is read as Blaise.
     *
     * A builder nobody gave a dialect to reads Free Pascal. That is the safe side: a Free Pascal project
     * must be read exactly as before the Blaise rules existed, so a rule behind this guard cannot match,
     * cannot pin and cannot recover there — it is as if it were not in the grammar.
     */
    public static boolean blaiseDialect(PsiBuilder builder, int level) {
        return builder.getUserData(DIALECT) == com.activemind.intellij.pascal.lang.PascalDialect.BLAISE;
    }

    /**
     * The mirror of [blaiseDialect]: true unless the file is read as Blaise. In front of each form Blaise
     * does not have, so that a Blaise project is told what its compiler will tell it (ADR-0005, point 7).
     */
    public static boolean freePascalDialect(PsiBuilder builder, int level) {
        return !blaiseDialect(builder, level);
    }

    /**
     * Zero-width and always true (ADR-0005, point 7): under Blaise, marks a finished statement that is a bare
     * reference. Silent in Free Pascal, and silent while the statement is still being typed — only a
     * statement that has reached its `;`, `end`, `else`, `until`… is judged.
     */
    public static boolean callParensCheck(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level)) {
            return true;
        }
        IElementType next = builder.getTokenType();
        if (next != PascalTypes.SEMI && next != PascalTypes.END && next != PascalTypes.ELSE
                && next != PascalTypes.UNTIL && next != PascalTypes.EXCEPT && next != PascalTypes.FINALLY) {
            return true;
        }
        for (int back = -1; back > -MAX_LOOKAHEAD; back--) {
            IElementType previous = builder.rawLookup(back);
            if (previous == null) {
                return true;
            }
            if (previous == com.intellij.psi.TokenType.WHITE_SPACE
                    || com.activemind.intellij.pascal.psi.PascalTokenSets.INSTANCE.getCOMMENTS().contains(previous)) {
                continue;
            }
            if (previous == PascalTypes.RPAREN) {
                return true;
            }
            if (previous == PascalTypes.IDENTIFIER) {
                String word = builder.getOriginalText()
                        .subSequence(builder.rawTokenTypeStart(back), builder.rawTokenTypeStart(back + 1)).toString();
                if (word.equalsIgnoreCase("exit") || word.equalsIgnoreCase("break") || word.equalsIgnoreCase("continue")) {
                    return true;
                }
            }
            builder.error("Blaise requires () for a call");
            return true;
        }
        return true;
    }

    /**
     * Zero-width: may `operator` open a routine here? Always in Free Pascal; in Blaise only as
     * `class operator` (ADR-0005, point 7).
     */
    public static boolean operatorKeywordAllowed(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level)) {
            return true;
        }
        for (int back = -1; back > -MAX_LOOKAHEAD; back--) {
            IElementType previous = builder.rawLookup(back);
            if (previous == null) {
                return false;
            }
            if (previous == com.intellij.psi.TokenType.WHITE_SPACE
                    || com.activemind.intellij.pascal.psi.PascalTokenSets.INSTANCE.getCOMMENTS().contains(previous)) {
                continue;
            }
            return previous == PascalTypes.CLASS;
        }
        return false;
    }

    /**
     * Blaise's `static` in front of a routine keyword (ADR-0005): `static function Make: T;`.
     *
     * `static` is an identifier to the lexer and a legal name in both languages, so three things must hold
     * at once — the Blaise dialect, the word, and a routine keyword as the very next token. `static: Integer;`
     * and `static := 1` therefore never match, and in Free Pascal nothing does.
     */
    public static boolean staticModifierWord(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level) || builder.getTokenType() != PascalTypes.IDENTIFIER) {
            return false;
        }
        String text = builder.getTokenText();
        if (text == null || !text.equalsIgnoreCase("static")) {
            return false;
        }
        IElementType next = builder.lookAhead(1);
        if (next != PascalTypes.FUNCTION && next != PascalTypes.PROCEDURE
                && next != PascalTypes.CONSTRUCTOR && next != PascalTypes.DESTRUCTOR
                && next != PascalTypes.PROPERTY) {
            return false;
        }
        builder.advanceLexer();
        return true;
    }

    /**
     * `var` among the members of a class or record: taken only if the body is closed before a routine body or
     * a section of the unit begins.
     *
     * A field list and a variable section are the same text, so the word alone cannot say which it opens;
     * what follows can. Reading on, a member list reaches the `end` of its type, a variable section reaches
     * `begin`, `implementation` or the end of the file first. A record type written inline has an `end` of
     * its own, which is counted. The scan is by raw index, so it is linear, and bounded.
     */
    public static boolean memberVarWord(PsiBuilder builder, int level) {
        if (builder.getTokenType() != PascalTypes.VAR) {
            return false;
        }
        int depth = 0;
        for (int at = 1; at <= MEMBER_SCAN_LIMIT; at++) {
            IElementType token = builder.rawLookup(at);
            if (token == null || token == PascalTypes.BEGIN || token == PascalTypes.IMPLEMENTATION
                    || token == PascalTypes.INITIALIZATION || token == PascalTypes.ASM) {
                return false;
            }
            if (token == PascalTypes.RECORD) {
                depth++;
            } else if (token == PascalTypes.END) {
                if (depth == 0) {
                    builder.advanceLexer();
                    return true;
                }
                depth--;
            }
        }
        return false;
    }

    /**
     * Zero-width guard: is this `property` the NAME of a field (ADR-0005)?
     *
     * Blaise reserves `property` only where a property can start. `property: Atom;` — a colon right after
     * the word — can never be one, so there the token is turned into the identifier Blaise reads, and the
     * field is a field with a name like any other. In Free Pascal the word stays reserved.
     */
    public static boolean keywordAsFieldName(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level) || builder.getTokenType() != PascalTypes.PROPERTY
                || builder.lookAhead(1) != PascalTypes.COLON) {
            return false;
        }
        builder.remapCurrentToken(PascalTypes.IDENTIFIER);
        return true;
    }

    /** The same word after a dot — `Event.property` — where nothing but a member's name can stand. Consumes it. */
    public static boolean keywordAsMemberName(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level) || builder.getTokenType() != PascalTypes.PROPERTY) {
            return false;
        }
        builder.remapCurrentToken(PascalTypes.IDENTIFIER);
        builder.advanceLexer();
        return true;
    }

    /**
     * Zero-width guard: does a Blaise lambda start here (ADR-0005)?
     *
     * `A -> …` is decided by one token of look-ahead. `( … ) -> …` needs the matching bracket: the scan
     * accepts only what a parameter list can hold — names, `,`, `;`, `:`, a type name — and stops at the
     * first token that is anything else, so `(A + B) * C` is refused at the `+` and a deeply nested
     * aggregate at its first literal. Bounded, like every scan here. The arrow itself exists only in the
     * Blaise dialect (the lexer emits it there alone), and the dialect is asked first.
     */
    public static boolean lambdaAhead(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level)) {
            return false;
        }
        IElementType first = builder.getTokenType();
        if (first == PascalTypes.IDENTIFIER) {
            return builder.lookAhead(1) == PascalTypes.ARROW;
        }
        if (first != PascalTypes.LPAREN) {
            return false;
        }
        for (int at = 1; at <= MAX_LOOKAHEAD; at++) {
            IElementType token = builder.lookAhead(at);
            if (token == PascalTypes.RPAREN) {
                return builder.lookAhead(at + 1) == PascalTypes.ARROW;
            }
            if (token != PascalTypes.IDENTIFIER && token != PascalTypes.COMMA && token != PascalTypes.SEMI
                    && token != PascalTypes.COLON && token != PascalTypes.DOT && token != PascalTypes.STRING
                    && token != PascalTypes.CONST && token != PascalTypes.VAR && token != PascalTypes.OUT
                    && !LAMBDA_PARAMETER_EXTRAS.contains(token)) {
                return false;
            }
        }
        return false;
    }

    /**
     * Zero-width and always true (ADR-0005, point 7): in a Blaise file, leaves [message] as an error where it
     * stands — after a word Blaise does not have. The construct is read all the same.
     */
    public static boolean refusedByBlaise(PsiBuilder builder, int level, String message) {
        if (blaiseDialect(builder, level)) {
            builder.error(message);
        }
        return true;
    }

    /** What 0.16.2 refuses in directive position, measured one by one; the first four with its own words. */
    private static final java.util.Set<String> DIRECTIVES_BLAISE_REFUSES =
        java.util.Set.of("stdcall", "safecall", "register", "pascal", "dynamic", "message", "export", "far");

    private static String currentWord(PsiBuilder builder) {
        if (builder.getTokenType() != PascalTypes.IDENTIFIER) {
            return null;
        }
        String text = builder.getTokenText();
        return text == null ? null : text.toLowerCase(java.util.Locale.ROOT);
    }

    /** Zero-width, always true: after `class` before a member — an error in Blaise unless an operator follows. */
    public static boolean classMemberCheck(PsiBuilder builder, int level) {
        if (blaiseDialect(builder, level)) {
            String text = builder.getTokenText();
            if (text == null || !text.equalsIgnoreCase("operator")) {
                builder.error("Blaise has no 'class' members: write 'static'");
            }
        }
        return true;
    }

    private static final java.util.Set<String> RESERVED_IN_BLAISE_ONLY =
        java.util.Set.of("exit", "break", "continue", "virtual", "override", "external");

    /** Zero-width, always true: marks a declared name that is a reserved word in Blaise. */
    public static boolean declaredNameCheck(PsiBuilder builder, int level) {
        if (blaiseDialect(builder, level)) {
            String word = currentWord(builder);
            if (word != null && RESERVED_IN_BLAISE_ONLY.contains(word)) {
                builder.error("'" + builder.getTokenText() + "' is a reserved word in Blaise");
            }
        }
        return true;
    }

    /** Zero-width, always true: a block-scoped `var` declares one name in Blaise. */
    public static boolean oneNameCheck(PsiBuilder builder, int level) {
        if (blaiseDialect(builder, level) && builder.lookAhead(1) == PascalTypes.COMMA) {
            builder.error("A block-scoped 'var' declares one variable in Blaise");
        }
        return true;
    }

    /** Zero-width, always true: just inside `(`, marks the empty brackets after `Exit`, `Break`, `Continue`. */
    public static boolean statementCallCheck(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level) || builder.getTokenType() != PascalTypes.RPAREN) {
            return true;
        }
        int seen = 0;
        for (int back = -1; back > -MAX_LOOKAHEAD; back--) {
            IElementType previous = builder.rawLookup(back);
            if (previous == null) {
                return true;
            }
            if (previous == com.intellij.psi.TokenType.WHITE_SPACE || com.activemind.intellij.pascal.psi.PascalTokenSets.INSTANCE.getCOMMENTS().contains(previous)) {
                continue;
            }
            if (seen == 0) {
                if (previous != PascalTypes.LPAREN) {
                    return true;
                }
            } else if (seen == 1) {
                if (previous != PascalTypes.IDENTIFIER) {
                    return true;
                }
                int start = builder.rawTokenTypeStart(back);
                int end = builder.rawTokenTypeStart(back + 1);
                String word = builder.getOriginalText().subSequence(start, end).toString().toLowerCase(java.util.Locale.ROOT);
                if (!word.equals("exit") && !word.equals("break") && !word.equals("continue")) {
                    return true;
                }
            } else {
                if (previous != PascalTypes.DOT) {
                    builder.error("In Blaise this is a statement, not a call: write it without the brackets");
                }
                return true;
            }
            seen++;
        }
        return true;
    }

    /** Zero-width, always true: marks a routine directive Blaise does not have. */
    public static boolean routineDirectiveCheck(PsiBuilder builder, int level) {
        if (blaiseDialect(builder, level)) {
            String word = currentWord(builder);
            if (word != null && DIRECTIVES_BLAISE_REFUSES.contains(word)) {
                builder.error("'" + word + "' is not supported in Blaise" + (CALLING_CONVENTIONS.contains(word)
                        ? ": 'cdecl' is the only calling-convention directive" : ""));
            }
        }
        return true;
    }

    /** Zero-width, always true: marks a property specifier other than `read` and `write`. */
    public static boolean propertyAccessorCheck(PsiBuilder builder, int level) {
        if (blaiseDialect(builder, level)) {
            String word = currentWord(builder);
            if (word != null && !word.equals("read") && !word.equals("write")) {
                builder.error("A Blaise property has 'read' and 'write' only");
            }
        }
        return true;
    }

    /** Zero-width, always true: marks `class abstract` and `class sealed`, which Blaise reads as a field name. */
    public static boolean classModifierCheck(PsiBuilder builder, int level) {
        if (blaiseDialect(builder, level)) {
            String word = currentWord(builder);
            IElementType next = builder.lookAhead(1);
            if (word != null && (word.equals("abstract") || word.equals("sealed"))
                    && next != PascalTypes.COLON && next != PascalTypes.COMMA) {
                builder.error("Blaise has no 'class " + word + "'");
            }
        }
        return true;
    }

    /**
     * Zero-width, always true: marks a parameter without a type, unless the list it is in is a lambda's — the
     * bracket that closes it, or the parameter itself, is followed by the arrow.
     */
    public static boolean untypedParameterCheck(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level)) {
            return true;
        }
        int depth = 0;
        for (int at = 0; at < MAX_LOOKAHEAD * 4; at++) {
            IElementType token = builder.lookAhead(at);
            if (token == null) {
                break;
            }
            if (token == PascalTypes.ARROW && depth == 0) {
                return true;
            }
            if (token == PascalTypes.LPAREN || token == PascalTypes.LBRACKET) {
                depth++;
            } else if (token == PascalTypes.RPAREN || token == PascalTypes.RBRACKET) {
                if (depth == 0) {
                    if (builder.lookAhead(at + 1) == PascalTypes.ARROW) {
                        return true;
                    }
                    break;
                }
                depth--;
            } else if (depth == 0 && token != PascalTypes.SEMI && token != PascalTypes.COMMA && token != PascalTypes.IDENTIFIER
                    && token != PascalTypes.COLON && !LAMBDA_PARAMETER_EXTRAS.contains(token) && token != PascalTypes.DOT
                    && token != PascalTypes.CONST && token != PascalTypes.VAR && token != PascalTypes.OUT) {
                break;
            }
        }
        builder.error("Blaise requires a type for every parameter");
        return true;
    }

    /**
     * Zero-width guard: `Name<>` followed by a dot or a bracket — Blaise's inferred type arguments.
     */
    public static boolean diamondAhead(PsiBuilder builder, int level) {
        if (!blaiseDialect(builder, level) || builder.getTokenType() != PascalTypes.IDENTIFIER) {
            return false;
        }
        int at = 1;
        while (at < MAX_LOOKAHEAD && builder.lookAhead(at) == PascalTypes.DOT
                && builder.lookAhead(at + 1) == PascalTypes.IDENTIFIER) {
            at += 2;
        }
        if (builder.lookAhead(at) != PascalTypes.NEQ) {
            return false;
        }
        IElementType after = builder.lookAhead(at + 1);
        return after == PascalTypes.DOT || after == PascalTypes.LPAREN;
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
     * The question is decided by the **next few tokens that matter** after the declaration: a `begin` or
     * `asm` means this routine has a body, an `implementation` means the declaration lives in an
     * `interface` section and cannot have one. Everything else — directives, local sections, types — is
     * irrelevant to the question and is skipped rather than interpreted.
     *
     * One thing between is not irrelevant: another routine **header**. A routine whose body opens with
     * nested routines has exactly one header before the first `begin` (the nested routine's own). A long
     * run of body-less declarations has many. So a `begin` reached past more than one intervening header
     * belongs to somebody else, and this declaration has no body. That is what distinguishes an include
     * fragment guarded by `{$ifdef INTERFACE}` — where the implementations follow in the same file with
     * no `implementation` keyword anywhere — from a routine that really does have a body.
     *
     * That is exact rather than heuristic, and both heuristics tried before it were wrong:
     *
     *  - "a following `var`/`type` means a local section, so there is a body" — in an `interface`
     *    section that `type` belongs to the *unit*. `packages/winunits-jedi/src/jwasspi.pas` alternates
     *    217 body-less declarations with `type` sections, and every one of them opened a speculative
     *    body containing all the declarations after it: fourteen levels deep in a thread dump, minutes
     *    to parse twenty-four pairs, and again uncancellable.
     *  - "scan a fixed window for `begin`" — a window large enough to be right made the guard itself
     *    quadratic, since it ran once per declaration.
     *
     * The positions are found in **one** pass over the token stream, cached on the builder, and answered
     * afterwards by binary search. The scan uses raw token indices, which are constant-time, rather than
     * `lookAhead`, which walks from the current position and turns any wide scan quadratic.
     */
    public static boolean routineHasBody(PsiBuilder builder, int level) {
        IElementType next = builder.lookAhead(0);
        if (next == PascalTypes.BEGIN || next == PascalTypes.ASM) {
            return true;
        }

        int[] markers = bodyMarkers(builder);
        int from = builder.rawTokenIndex();

        int at = firstMarkerAtOrAfter(markers, from);
        int interveningHeaders = 0;
        for (; at >= 0 && at < markers.length; at++) {
            switch (markers[at] & KIND_MASK) {
                case SECTION_END:
                    // Not load-bearing: the grammar would reject a body that is not there anyway, and no
                    // test can tell this branch from its absence. It is here because it stops the last
                    // declaration of every interface section from opening a speculative body for nothing.
                    return false;
                case BODY_START:
                    // At most one header can have been seen: the counter below returns before a second.
                    return true;
                default:
                    if (++interveningHeaders > 1) {
                        return false;
                    }
            }
        }
        return false;
    }

    private static int firstMarkerAtOrAfter(int[] markers, int index) {
        int low = 0;
        int high = markers.length - 1;
        int found = -1;
        while (low <= high) {
            int middle = (low + high) >>> 1;
            if ((markers[middle] >> KIND_BITS) >= index) {
                found = middle;
                high = middle - 1;
            } else {
                low = middle + 1;
            }
        }
        return found;
    }

    private static final int KIND_BITS = 2;
    private static final int KIND_MASK = 0b11;
    private static final int BODY_START = 0;
    private static final int SECTION_END = 1;
    private static final int ROUTINE_HEADER = 2;

    private static final Key<int[]> BODY_MARKERS = Key.create("pascal.routineBodyMarkers");

    /**
     * Every `begin`/`asm`, `implementation` and routine header in the file, by raw token index, ascending.
     *
     * Each entry packs the index and its kind into one int, so the binary search above answers "what is
     * the next thing that matters" with a single comparison. Built once per parse: the whole stream is
     * walked from its start — reachable through negative raw offsets — because backtracking can ask the
     * question again at an earlier position than the first call.
     */
    private static int[] bodyMarkers(PsiBuilder builder) {
        int[] cached = builder.getUserData(BODY_MARKERS);
        if (cached != null) {
            return cached;
        }

        int current = builder.rawTokenIndex();
        int[] markers = new int[64];
        int size = 0;

        for (int at = -current; ; at++) {
            IElementType token = builder.rawLookup(at);
            if (token == null) {
                if (at >= 0) {
                    break;
                }
                continue;
            }
            int kind;
            if (token == PascalTypes.BEGIN || token == PascalTypes.ASM) {
                kind = BODY_START;
            } else if (token == PascalTypes.IMPLEMENTATION) {
                kind = SECTION_END;
            } else if (isRoutineHeaderAt(builder, at, token)) {
                kind = ROUTINE_HEADER;
            } else {
                continue;
            }
            if (size == markers.length) {
                markers = java.util.Arrays.copyOf(markers, size * 2);
            }
            markers[size++] = ((current + at) << KIND_BITS) | kind;
        }

        int[] result = java.util.Arrays.copyOf(markers, size);
        builder.putUserData(BODY_MARKERS, result);
        return result;
    }

    /**
     * Whether a routine keyword at this offset opens a **named** routine rather than a procedural type.
     *
     * `function Foo(...)` declares a routine; `T = function(...)` declares a type, and the two are told
     * apart by what follows the keyword. Without the distinction a local `type TCallback = function(…)`
     * would count as an intervening header and cost its routine the body it does have.
     */
    private static boolean isRoutineHeaderAt(PsiBuilder builder, int at, IElementType token) {
        if (token == PascalTypes.CONSTRUCTOR || token == PascalTypes.DESTRUCTOR
                || token == PascalTypes.OPERATOR) {
            return true;
        }
        if (token != PascalTypes.FUNCTION && token != PascalTypes.PROCEDURE) {
            return false;
        }
        for (int ahead = at + 1; ahead < at + MAX_HEADER_PEEK; ahead++) {
            IElementType next = builder.rawLookup(ahead);
            if (next == null) {
                return false;
            }
            if (isTrivia(next)) {
                continue;
            }
            return next == PascalTypes.IDENTIFIER;
        }
        return false;
    }

    private static boolean isTrivia(IElementType token) {
        return token == com.intellij.psi.TokenType.WHITE_SPACE
                || token == PascalTypes.LINE_COMMENT
                || token == PascalTypes.BLOCK_COMMENT
                || token == PascalTypes.COMPILER_DIRECTIVE;
    }

    /** Enough to step over the whitespace and comments between a keyword and the name after it. */
    private static final int MAX_HEADER_PEEK = 16;

    /** Longest plausible type-argument list, in tokens. A runaway scan must never be possible. */
    private static final int MAX_LOOKAHEAD = 48;

    /**
     * What a lambda's parameter list may hold besides names and separators: a generic or open-array type
     * (`A: TList<Int32>`, `A: array of Int32`) and a default value (`B: Int32 = 2`). Measured on 0.16.2.
     */
    private static final com.intellij.psi.tree.TokenSet LAMBDA_PARAMETER_EXTRAS = com.intellij.psi.tree.TokenSet.create(
            PascalTypes.LT, PascalTypes.GT, PascalTypes.ARRAY, PascalTypes.OF, PascalTypes.EQ, PascalTypes.MINUS,
            PascalTypes.INTEGER_LITERAL, PascalTypes.REAL_LITERAL, PascalTypes.STRING_LITERAL,
            PascalTypes.CHAR_CODE_LITERAL, PascalTypes.NIL);

    /** Raw tokens (trivia included) `memberVarWord` reads before giving up: a class body of a few hundred lines. */
    private static final int MEMBER_SCAN_LIMIT = 8000;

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
