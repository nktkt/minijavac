package minijavac.lexer;

import minijavac.error.CompileError;
import minijavac.error.SourcePos;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

public final class Lexer {
    private static final Map<String, TokenType> KEYWORDS = Map.ofEntries(
            Map.entry("class", TokenType.CLASS),
            Map.entry("public", TokenType.PUBLIC),
            Map.entry("static", TokenType.STATIC),
            Map.entry("int", TokenType.INT),
            Map.entry("boolean", TokenType.BOOLEAN),
            Map.entry("void", TokenType.VOID),
            Map.entry("String", TokenType.STRING),
            Map.entry("if", TokenType.IF),
            Map.entry("else", TokenType.ELSE),
            Map.entry("while", TokenType.WHILE),
            Map.entry("for", TokenType.FOR),
            Map.entry("do", TokenType.DO),
            Map.entry("new", TokenType.NEW),
            Map.entry("break", TokenType.BREAK),
            Map.entry("continue", TokenType.CONTINUE),
            Map.entry("return", TokenType.RETURN),
            Map.entry("true", TokenType.TRUE),
            Map.entry("false", TokenType.FALSE),
            Map.entry("System", TokenType.SYSTEM)
    );

    private final String src;
    private int pos = 0;
    private int line = 1;
    private int col = 1;

    public Lexer(String source) {
        this.src = source;
    }

    public List<Token> tokenize() {
        List<Token> tokens = new ArrayList<>();
        while (true) {
            skipWhitespaceAndComments();
            if (pos >= src.length()) break;
            tokens.add(nextToken());
        }
        tokens.add(new Token(TokenType.EOF, "", new SourcePos(line, col)));
        return tokens;
    }

    private void skipWhitespaceAndComments() {
        while (pos < src.length()) {
            char c = src.charAt(pos);
            if (c == ' ' || c == '\t' || c == '\r') {
                advance();
            } else if (c == '\n') {
                pos++;
                line++;
                col = 1;
            } else if (c == '/' && pos + 1 < src.length() && src.charAt(pos + 1) == '/') {
                // line comment
                while (pos < src.length() && src.charAt(pos) != '\n') {
                    advance();
                }
            } else if (c == '/' && pos + 1 < src.length() && src.charAt(pos + 1) == '*') {
                int startLine = line;
                int startCol = col;
                advance(); // /
                advance(); // *
                boolean closed = false;
                while (pos < src.length()) {
                    if (src.charAt(pos) == '*' && pos + 1 < src.length() && src.charAt(pos + 1) == '/') {
                        advance();
                        advance();
                        closed = true;
                        break;
                    } else if (src.charAt(pos) == '\n') {
                        pos++;
                        line++;
                        col = 1;
                    } else {
                        advance();
                    }
                }
                if (!closed) {
                    throw new CompileError("lex", new SourcePos(startLine, startCol), "unterminated block comment");
                }
            } else {
                break;
            }
        }
    }

    private Token nextToken() {
        int startLine = line;
        int startCol = col;
        SourcePos startPos = new SourcePos(startLine, startCol);
        char c = src.charAt(pos);

        // identifier / keyword
        if (isIdentStart(c)) {
            int begin = pos;
            while (pos < src.length() && isIdentPart(src.charAt(pos))) {
                advance();
            }
            String text = src.substring(begin, pos);
            TokenType kw = KEYWORDS.get(text);
            return new Token(kw != null ? kw : TokenType.IDENT, text, startPos);
        }

        // string literal
        if (c == '"') {
            advance(); // consume opening "
            StringBuilder sb = new StringBuilder();
            while (pos < src.length() && src.charAt(pos) != '"') {
                char ch = src.charAt(pos);
                if (ch == '\n') {
                    throw new CompileError("lex", startPos, "unterminated string literal");
                }
                if (ch == '\\') {
                    advance();
                    if (pos >= src.length()) {
                        throw new CompileError("lex", startPos, "unterminated string literal");
                    }
                    char esc = src.charAt(pos);
                    switch (esc) {
                        case 'n'  -> sb.append('\n');
                        case 't'  -> sb.append('\t');
                        case 'r'  -> sb.append('\r');
                        case '\\' -> sb.append('\\');
                        case '"'  -> sb.append('"');
                        case '0'  -> sb.append('\0');
                        default -> throw new CompileError("lex",
                                new SourcePos(line, col),
                                "unknown escape sequence '\\" + esc + "'");
                    }
                    advance();
                } else {
                    sb.append(ch);
                    advance();
                }
            }
            if (pos >= src.length()) {
                throw new CompileError("lex", startPos, "unterminated string literal");
            }
            advance(); // consume closing "
            return new Token(TokenType.STRING_LIT, sb.toString(), startPos);
        }

        // integer literal
        if (c >= '0' && c <= '9') {
            int begin = pos;
            while (pos < src.length() && src.charAt(pos) >= '0' && src.charAt(pos) <= '9') {
                advance();
            }
            String text = src.substring(begin, pos);
            try {
                Integer.parseInt(text);
            } catch (NumberFormatException e) {
                throw new CompileError("lex", startPos, "integer literal out of range: " + text);
            }
            return new Token(TokenType.INT_LIT, text, startPos);
        }

        // punctuation & operators
        switch (c) {
            case '{': advance(); return new Token(TokenType.LBRACE, "{", startPos);
            case '}': advance(); return new Token(TokenType.RBRACE, "}", startPos);
            case '(': advance(); return new Token(TokenType.LPAREN, "(", startPos);
            case ')': advance(); return new Token(TokenType.RPAREN, ")", startPos);
            case '[': advance(); return new Token(TokenType.LBRACKET, "[", startPos);
            case ']': advance(); return new Token(TokenType.RBRACKET, "]", startPos);
            case ';': advance(); return new Token(TokenType.SEMI, ";", startPos);
            case ',': advance(); return new Token(TokenType.COMMA, ",", startPos);
            case '.': advance(); return new Token(TokenType.DOT, ".", startPos);
            case '?': advance(); return new Token(TokenType.QUESTION, "?", startPos);
            case ':': advance(); return new Token(TokenType.COLON, ":", startPos);
            case '+':
                advance();
                if (pos < src.length() && src.charAt(pos) == '+') {
                    advance();
                    return new Token(TokenType.PLUS_PLUS, "++", startPos);
                }
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.PLUS_EQ, "+=", startPos);
                }
                return new Token(TokenType.PLUS, "+", startPos);
            case '-':
                advance();
                if (pos < src.length() && src.charAt(pos) == '-') {
                    advance();
                    return new Token(TokenType.MINUS_MINUS, "--", startPos);
                }
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.MINUS_EQ, "-=", startPos);
                }
                return new Token(TokenType.MINUS, "-", startPos);
            case '*':
                advance();
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.STAR_EQ, "*=", startPos);
                }
                return new Token(TokenType.STAR, "*", startPos);
            case '/':
                advance();
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.SLASH_EQ, "/=", startPos);
                }
                return new Token(TokenType.SLASH, "/", startPos);
            case '%':
                advance();
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.PERCENT_EQ, "%=", startPos);
                }
                return new Token(TokenType.PERCENT, "%", startPos);
            case '=':
                advance();
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.EQ, "==", startPos);
                }
                return new Token(TokenType.ASSIGN, "=", startPos);
            case '!':
                advance();
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.NEQ, "!=", startPos);
                }
                return new Token(TokenType.BANG, "!", startPos);
            case '<':
                advance();
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.LE, "<=", startPos);
                }
                return new Token(TokenType.LT, "<", startPos);
            case '>':
                advance();
                if (pos < src.length() && src.charAt(pos) == '=') {
                    advance();
                    return new Token(TokenType.GE, ">=", startPos);
                }
                return new Token(TokenType.GT, ">", startPos);
            case '&':
                if (pos + 1 < src.length() && src.charAt(pos + 1) == '&') {
                    advance();
                    advance();
                    return new Token(TokenType.AND, "&&", startPos);
                }
                throw new CompileError("lex", startPos, "unexpected character '&' (did you mean '&&'?)");
            case '|':
                if (pos + 1 < src.length() && src.charAt(pos + 1) == '|') {
                    advance();
                    advance();
                    return new Token(TokenType.OR, "||", startPos);
                }
                throw new CompileError("lex", startPos, "unexpected character '|' (did you mean '||'?)");
            default:
                throw new CompileError("lex", startPos, "unexpected character '" + c + "'");
        }
    }

    private void advance() {
        pos++;
        col++;
    }

    private static boolean isIdentStart(char c) {
        return (c >= 'A' && c <= 'Z') || (c >= 'a' && c <= 'z') || c == '_';
    }

    private static boolean isIdentPart(char c) {
        return isIdentStart(c) || (c >= '0' && c <= '9');
    }
}
