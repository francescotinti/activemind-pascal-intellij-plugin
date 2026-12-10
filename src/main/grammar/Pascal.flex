package com.activemind.intellij.pascal.lexer;

import com.intellij.lexer.FlexLexer;
import com.intellij.psi.TokenType;
import com.intellij.psi.tree.IElementType;
import java.util.HashMap;
import java.util.Locale;
import java.util.Map;

import static com.activemind.intellij.pascal.psi.PascalTypes.*;

%%

%public
%class PascalLexer
%implements FlexLexer
%unicode
%function advance
%type IElementType

%{
  /**
   * Single source of truth for keyword recognition (docs/GRAMMAR-DESIGN.md decision 1).
   * Pascal keywords are case-insensitive, so the lexer matches ONE identifier rule and then
   * looks the text up here, lowercased with Locale.ROOT.
   *
   * Locale.ROOT is mandatory: under tr-TR, "INDEX".toLowerCase() yields a dotless i and
   * keyword matching would silently break.
   */
  private static final Map<String, IElementType> KEYWORDS = new HashMap<>();

  static {
    KEYWORDS.put("and", AND);                     KEYWORDS.put("array", ARRAY);
    KEYWORDS.put("as", AS);                       KEYWORDS.put("asm", ASM);
    KEYWORDS.put("begin", BEGIN);                 KEYWORDS.put("case", CASE);
    KEYWORDS.put("class", CLASS);                 KEYWORDS.put("const", CONST);
    KEYWORDS.put("constructor", CONSTRUCTOR);     KEYWORDS.put("constref", CONSTREF);
    KEYWORDS.put("destructor", DESTRUCTOR);       KEYWORDS.put("dispinterface", DISPINTERFACE);
    KEYWORDS.put("div", DIV);                     KEYWORDS.put("do", DO);
    KEYWORDS.put("downto", DOWNTO);               KEYWORDS.put("else", ELSE);
    KEYWORDS.put("end", END);                     KEYWORDS.put("except", EXCEPT);
    KEYWORDS.put("exports", EXPORTS);             KEYWORDS.put("file", FILE);
    KEYWORDS.put("finalization", FINALIZATION);   KEYWORDS.put("finally", FINALLY);
    KEYWORDS.put("for", FOR);                     KEYWORDS.put("forward", FORWARD);
    KEYWORDS.put("function", FUNCTION);           KEYWORDS.put("generic", GENERIC);
    KEYWORDS.put("goto", GOTO);                   KEYWORDS.put("if", IF);
    KEYWORDS.put("implementation", IMPLEMENTATION);
    KEYWORDS.put("in", IN);                       KEYWORDS.put("inherited", INHERITED);
    KEYWORDS.put("initialization", INITIALIZATION);
    KEYWORDS.put("inline", INLINE);               KEYWORDS.put("interface", INTERFACE);
    KEYWORDS.put("is", IS);                       KEYWORDS.put("label", LABEL);
    KEYWORDS.put("library", LIBRARY);             KEYWORDS.put("mod", MOD);
    KEYWORDS.put("nil", NIL);                     KEYWORDS.put("not", NOT);
    KEYWORDS.put("object", OBJECT);               KEYWORDS.put("of", OF);
    KEYWORDS.put("on", ON);                       KEYWORDS.put("operator", OPERATOR);
    KEYWORDS.put("or", OR);                       KEYWORDS.put("out", OUT);
    KEYWORDS.put("packed", PACKED);               KEYWORDS.put("package", PACKAGE);
    KEYWORDS.put("procedure", PROCEDURE);         KEYWORDS.put("program", PROGRAM);
    KEYWORDS.put("property", PROPERTY);           KEYWORDS.put("raise", RAISE);
    KEYWORDS.put("record", RECORD);               KEYWORDS.put("repeat", REPEAT);
    KEYWORDS.put("resourcestring", RESOURCESTRING);
    KEYWORDS.put("set", SET);                     KEYWORDS.put("shl", SHL);
    KEYWORDS.put("shr", SHR);                     KEYWORDS.put("specialize", SPECIALIZE);
    KEYWORDS.put("string", STRING);               KEYWORDS.put("then", THEN);
    KEYWORDS.put("threadvar", THREADVAR);         KEYWORDS.put("to", TO);
    KEYWORDS.put("try", TRY);                     KEYWORDS.put("type", TYPE);
    KEYWORDS.put("unit", UNIT);                   KEYWORDS.put("until", UNTIL);
    KEYWORDS.put("uses", USES);                   KEYWORDS.put("var", VAR);
    KEYWORDS.put("while", WHILE);                 KEYWORDS.put("with", WITH);
    KEYWORDS.put("xor", XOR);
  }

  /** Start offset of a multi-line construct, so it is emitted as ONE token. */
  private int tokenStart;

  /**
   * Whether the text is read as Blaise's dialect (ADR-0005). The dialect is a property of the file — the
   * compiler its project builds with — so it is given by whoever creates the lexer, and it never changes
   * while a text is being read. Off, every rule below yields exactly the tokens it did before the flag
   * existed: a form only Blaise has stays the error Free Pascal says it is.
   */
  private boolean blaise;

  public void setBlaise(boolean blaise) {
    this.blaise = blaise;
  }

  /**
   * A number written with digit separators (`1_000`), which only Blaise has. For Free Pascal the number
   * ends before the first `_` and the rest is put back, to be read as the identifier it then is.
   */
  private IElementType separatedNumber(boolean mayBeReal) {
    if (blaise) {
      return mayBeReal ? REAL_LITERAL : INTEGER_LITERAL;
    }
    CharSequence text = yytext();
    int end = 0;
    boolean real = false;
    while (end < text.length() && text.charAt(end) != '_') {
      char c = text.charAt(end);
      real |= mayBeReal && (c == '.' || c == 'e' || c == 'E');
      end++;
    }
    yypushback(text.length() - end);
    return real ? REAL_LITERAL : INTEGER_LITERAL;
  }

  /**
   * Free Pascal's reserved words that Blaise does not reserve: there each is an ordinary name — measured on
   * 0.16.2 by declaring a variable of that name — and the construct it opens in Free Pascal does not exist
   * (`with`, `goto`/`label`, `generic`/`specialize`, `resourcestring`, `exports`, `library`, `constref`,
   * `dispinterface`, `package`, the `file` type). Read as identifiers in the Blaise dialect, the grammar
   * rules that need the keyword cannot start, and `Exports: TDictionary<…>` is the variable it is
   * (`rtl-src/blaise.linker.pe.pas`). Not here although Blaise allows them as names: `forward`, `inline`,
   * `on`, `property`, `object`, `operator` — Blaise has those constructs too, and the grammar needs the token.
   */
  private static final java.util.Set<String> NOT_RESERVED_IN_BLAISE = java.util.Set.of(
      "with", "goto", "label", "generic", "specialize", "resourcestring", "exports", "library",
      "constref", "dispinterface", "package", "file");

  private IElementType keywordOrIdentifier() {
    String word = yytext().toString().toLowerCase(Locale.ROOT);
    if (blaise && NOT_RESERVED_IN_BLAISE.contains(word)) {
      return IDENTIFIER;
    }
    // Blaise's arithmetic shift right (measured on 0.16.2: a reserved word there, a name to Free Pascal). It
    // stands where `shr` stands, so it is the same token.
    if (blaise && word.equals("sar")) {
      return SHR;
    }
    IElementType keyword = KEYWORDS.get(word);
    return keyword != null ? keyword : IDENTIFIER;
  }

  /**
   * `{$EMBED 'file'}` and `{$EMBEDSTR 'file'}` are, in Blaise, the value of a constant: the bytes of the file
   * or its text (measured on 0.16.2). Unlike every other directive they are not trivia, so there they get a
   * token the grammar reads as a literal.
   */
  private IElementType directiveKind() {
    if (!blaise) {
      return COMPILER_DIRECTIVE;
    }
    int at = tokenStart + 2;
    int end = zzMarkedPos;
    String word = "embed";
    if (at + word.length() >= end) {
      return COMPILER_DIRECTIVE;
    }
    for (int i = 0; i < word.length(); i++) {
      if (Character.toLowerCase(zzBuffer.charAt(at + i)) != word.charAt(i)) {
        return COMPILER_DIRECTIVE;
      }
    }
    at += word.length();
    if (at + 3 < end && Character.toLowerCase(zzBuffer.charAt(at)) == 's'
        && Character.toLowerCase(zzBuffer.charAt(at + 1)) == 't' && Character.toLowerCase(zzBuffer.charAt(at + 2)) == 'r') {
      at += 3;
    }
    return Character.isWhitespace(zzBuffer.charAt(at)) ? EMBED_DIRECTIVE : COMPILER_DIRECTIVE;
  }

  /** Re-span the current token back to {@link #tokenStart} and emit it. */
  private IElementType finishSpan(IElementType type) {
    yybegin(YYINITIAL);
    zzStartRead = tokenStart;
    return type;
  }
%}

// An unterminated comment/directive must still produce a token instead of throwing (CLAUDE.md §8.4).
%eof{
  return;
%eof}

%state BRACE_COMMENT
%state BRACE_DIRECTIVE
%state PAREN_COMMENT
%state PAREN_DIRECTIVE
%state TRIPLE_STRING

WHITE_SPACE_CHAR = [\ \t\f\r\n]
IDENT            = [a-zA-Z_][a-zA-Z0-9_]*

// `&begin` — the escape that lets a reserved word be used as an identifier. Verified with fpc 3.2.3.
// It shares its opener with the octal literal below: "&777" is a number, "&begin" is a name, and the
// rules are ordered so the identifier is tried first.
ESCAPED_IDENT    = "&" [a-zA-Z_][a-zA-Z0-9_]*

DIGITS           = [0-9]+
HEX_LITERAL      = "$" [0-9a-fA-F]+
BIN_LITERAL      = "%" [01]+
OCT_LITERAL      = "&" [0-7]+
EXPONENT         = [eE] [+-]? {DIGITS}
REAL             = {DIGITS} "." {DIGITS} {EXPONENT}? | {DIGITS} {EXPONENT}
CHAR_CODE        = "#" ({DIGITS} | "$" [0-9a-fA-F]+)

// `1_000_000`, `$FF_FF`, `%1010_1010`, `1_0.5`, `1e1_0` — Blaise's digit separators (measured on 0.16.2).
// These match only where the strict rules above stop short, because of two equally long matches the rule
// written first wins; `separatedNumber` decides by dialect what the run is.
SEP_DIGITS       = [0-9] [0-9_]*
SEP_HEX          = "$" [0-9a-fA-F] [0-9a-fA-F_]*
SEP_BIN          = "%" [01] [01_]*
SEP_OCT          = "&" [0-7] [0-7_]*
SEP_EXPONENT     = [eE] [+-]? {SEP_DIGITS}
SEP_REAL         = {SEP_DIGITS} "." {SEP_DIGITS} {SEP_EXPONENT}? | {SEP_DIGITS} {SEP_EXPONENT}

// Blaise's multi-line string: three quotes DIRECTLY followed by a line break, running to the next three
// quotes wherever they are (measured on 0.16.2: one blank after the opener and it is the old escaped
// quote again, as in '''abc''').
TRIPLE_QUOTE     = "'''"
TRIPLE_OPEN      = {TRIPLE_QUOTE} \r? \n

// A string literal may contain doubled apostrophes. An unterminated one stops at end of line
// and is still returned as STRING_LITERAL so the parser can recover.
STRING           = "'" ([^'\r\n] | "''")* "'"
STRING_UNCLOSED  = "'" ([^'\r\n] | "''")*

LINE_COMMENT_TXT = "//" [^\r\n]*

%%

<YYINITIAL> {
  {WHITE_SPACE_CHAR}+   { return TokenType.WHITE_SPACE; }

  {LINE_COMMENT_TXT}    { return LINE_COMMENT; }

  // Directives are distinguished from comments by the '$' right after the opener
  // (docs/GRAMMAR-DESIGN.md decision 2). The longer match wins, so "{$" beats "{".
  "{$"                  { tokenStart = zzStartRead; yybegin(BRACE_DIRECTIVE); }
  "{"                   { tokenStart = zzStartRead; yybegin(BRACE_COMMENT); }
  "(*$"                 { tokenStart = zzStartRead; yybegin(PAREN_DIRECTIVE); }
  "(*"                  { tokenStart = zzStartRead; yybegin(PAREN_COMMENT); }

  // Before the numeric rules: an escaped identifier and an octal literal share the '&' opener.
  // Blaise has no `&name` escape ("Unexpected symbol '&'", measured): there the ampersand stands alone.
  {ESCAPED_IDENT}       { if (blaise) { yypushback(yylength() - 1); return TokenType.BAD_CHARACTER; } return IDENTIFIER; }

  {REAL}                { return REAL_LITERAL; }
  {DIGITS}              { return INTEGER_LITERAL; }
  {HEX_LITERAL}         { return INTEGER_LITERAL; }
  {BIN_LITERAL}         { return INTEGER_LITERAL; }
  {OCT_LITERAL}         { return INTEGER_LITERAL; }
  {CHAR_CODE}           { return CHAR_CODE_LITERAL; }
  {SEP_REAL}            { return separatedNumber(true); }
  {SEP_DIGITS}          { return separatedNumber(false); }
  {SEP_HEX}             { return separatedNumber(false); }
  {SEP_BIN}             { return separatedNumber(false); }
  {SEP_OCT}             { return separatedNumber(false); }

  // Longer than anything the two string rules below match at this position, so it is chosen; for Free
  // Pascal the line break is put back and the token is the unclosed string it always was.
  {TRIPLE_OPEN}         { if (blaise) { tokenStart = zzStartRead; yybegin(TRIPLE_STRING); }
                          else { yypushback(yylength() - 3); return STRING_LITERAL; } }

  {STRING}              { return STRING_LITERAL; }
  {STRING_UNCLOSED}     { return STRING_LITERAL; }

  {IDENT}               { return keywordOrIdentifier(); }

  ":="                  { return ASSIGN; }
  // C-style compound assignments, on by default in objfpc/delphi mode (`{$COPERATORS}`): before the one-char
  // operators, or `+=` would lex as PLUS EQ.
  "+="                  { return PLUS_ASSIGN; }
  "-="                  { return MINUS_ASSIGN; }
  "*="                  { return STAR_ASSIGN; }
  "/="                  { return SLASH_ASSIGN; }
  "<>"                  { return NEQ; }
  "<="                  { return LE; }
  ">="                  { return GE; }
  ".."                  { return DOTDOT; }
  // Blaise's lambda arrow (ADR-0005). In Free Pascal the two characters are the two operators they always were.
  "->"                  { if (blaise) { return ARROW; } yypushback(1); return MINUS; }
  "+"                   { return PLUS; }
  "-"                   { return MINUS; }
  "*"                   { return STAR; }
  "/"                   { return SLASH; }
  "="                   { return EQ; }
  "<"                   { return LT; }
  ">"                   { return GT; }
  "@"                   { return AT; }
  "^"                   { return CARET; }
  "."                   { return DOT; }
  ","                   { return COMMA; }
  ";"                   { return SEMI; }
  ":"                   { return COLON; }
  "("                   { return LPAREN; }
  ")"                   { return RPAREN; }
  "["                   { return LBRACKET; }
  "]"                   { return RBRACKET; }

  // Guarantees progress: every input character is consumed by some rule, so the lexer can
  // never loop on a zero-length match (CLAUDE.md §8.4).
  [^]                   { return TokenType.BAD_CHARACTER; }
}

<BRACE_COMMENT> {
  "}"                   { return finishSpan(BLOCK_COMMENT); }
  <<EOF>>               { return finishSpan(BLOCK_COMMENT); }
  [^]                   { }
}

<BRACE_DIRECTIVE> {
  "}"                   { return finishSpan(directiveKind()); }
  <<EOF>>               { return finishSpan(directiveKind()); }
  [^]                   { }
}

<PAREN_COMMENT> {
  "*)"                  { return finishSpan(BLOCK_COMMENT); }
  <<EOF>>               { return finishSpan(BLOCK_COMMENT); }
  [^]                   { }
}

<PAREN_DIRECTIVE> {
  "*)"                  { return finishSpan(COMPILER_DIRECTIVE); }
  <<EOF>>               { return finishSpan(COMPILER_DIRECTIVE); }
  [^]                   { }
}

// Unterminated, it is one token to the end of the file, as a comment is.
<TRIPLE_STRING> {
  {TRIPLE_QUOTE}        { return finishSpan(STRING_LITERAL); }
  <<EOF>>               { return finishSpan(STRING_LITERAL); }
  [^]                   { }
}
