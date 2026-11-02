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

  private IElementType keywordOrIdentifier() {
    IElementType keyword = KEYWORDS.get(yytext().toString().toLowerCase(Locale.ROOT));
    return keyword != null ? keyword : IDENTIFIER;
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
  {ESCAPED_IDENT}       { return IDENTIFIER; }

  {REAL}                { return REAL_LITERAL; }
  {DIGITS}              { return INTEGER_LITERAL; }
  {HEX_LITERAL}         { return INTEGER_LITERAL; }
  {BIN_LITERAL}         { return INTEGER_LITERAL; }
  {OCT_LITERAL}         { return INTEGER_LITERAL; }
  {CHAR_CODE}           { return CHAR_CODE_LITERAL; }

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
  "}"                   { return finishSpan(COMPILER_DIRECTIVE); }
  <<EOF>>               { return finishSpan(COMPILER_DIRECTIVE); }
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
