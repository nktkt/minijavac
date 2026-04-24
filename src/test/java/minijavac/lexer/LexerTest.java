package minijavac.lexer;

import minijavac.error.CompileError;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class LexerTest {

    @Test
    void tokenizesKeywordsAndIdentifiers() {
        List<Token> tokens = new Lexer("class X { int y; }").tokenize();
        TokenType[] expectedTypes = {
                TokenType.CLASS,
                TokenType.IDENT,
                TokenType.LBRACE,
                TokenType.INT,
                TokenType.IDENT,
                TokenType.SEMI,
                TokenType.RBRACE,
                TokenType.EOF,
        };
        assertEquals(expectedTypes.length, tokens.size(),
                "token count mismatch: " + tokens);
        for (int i = 0; i < expectedTypes.length; i++) {
            assertEquals(expectedTypes[i], tokens.get(i).type(),
                    "token " + i + " type mismatch");
        }
        assertEquals("X", tokens.get(1).lexeme());
        assertEquals("y", tokens.get(4).lexeme());
    }

    @Test
    void tokenizesOperators() {
        List<Token> t1 = new Lexer("a += b").tokenize();
        assertEquals(TokenType.IDENT, t1.get(0).type());
        assertEquals(TokenType.PLUS_EQ, t1.get(1).type());
        assertEquals(TokenType.IDENT, t1.get(2).type());

        List<Token> t2 = new Lexer("x++").tokenize();
        assertEquals(TokenType.IDENT, t2.get(0).type());
        assertEquals(TokenType.PLUS_PLUS, t2.get(1).type());
    }

    @Test
    void tokenizesStringLiteralWithEscapes() {
        List<Token> tokens = new Lexer("\"hello\\n\\tworld\"").tokenize();
        assertEquals(TokenType.STRING_LIT, tokens.get(0).type());
        assertEquals("hello\n\tworld", tokens.get(0).lexeme());
        assertEquals(TokenType.EOF, tokens.get(1).type());
    }

    @Test
    void reportsUnterminatedStringLiteral() {
        CompileError err = assertThrows(CompileError.class,
                () -> new Lexer("\"oops").tokenize());
        assertEquals("lex", err.phase());
    }

    @Test
    void tracksLineAndColumn() {
        String src = "class Foo {\n    int y;\n}";
        List<Token> tokens = new Lexer(src).tokenize();
        // Find IDENT "y" — its source pos should be line 2.
        Token yTok = null;
        for (Token t : tokens) {
            if (t.type() == TokenType.IDENT && t.lexeme().equals("y")) {
                yTok = t;
                break;
            }
        }
        assertNotNull(yTok, "did not find 'y' token");
        assertEquals(2, yTok.pos().line(), "y should be on line 2");
        // Column of 'y' after "    int " — "    int " is 8 chars; 'y' at col 9.
        assertEquals(9, yTok.pos().col(), "y should be at column 9");
    }
}
