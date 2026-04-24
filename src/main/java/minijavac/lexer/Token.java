package minijavac.lexer;

import minijavac.error.SourcePos;

public record Token(TokenType type, String lexeme, SourcePos pos) {
    @Override
    public String toString() {
        return type + "(" + lexeme + ")@" + pos;
    }
}
