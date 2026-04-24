package minijavac.lexer;

public enum TokenType {
    // Literals & identifiers
    INT_LIT, STRING_LIT, IDENT,

    // Keywords
    CLASS, PUBLIC, STATIC, INT, BOOLEAN, VOID, STRING,
    IF, ELSE, WHILE, FOR, DO, RETURN, TRUE, FALSE, SYSTEM,
    NEW, BREAK, CONTINUE,

    // Punctuation
    LBRACE, RBRACE,        // { }
    LPAREN, RPAREN,        // ( )
    LBRACKET, RBRACKET,    // [ ]
    SEMI, COMMA, DOT,      // ; , .

    // Operators
    ASSIGN,                // =
    EQ, NEQ,               // == !=
    LT, LE, GT, GE,        // < <= > >=
    PLUS, MINUS, STAR, SLASH, PERCENT,  // + - * / %
    BANG, AND, OR,         // ! && ||
    QUESTION, COLON,       // ? : (ternary)

    // Compound assignment & increment/decrement
    PLUS_EQ, MINUS_EQ, STAR_EQ, SLASH_EQ, PERCENT_EQ,  // += -= *= /= %=
    PLUS_PLUS, MINUS_MINUS,                             // ++ --

    EOF
}
