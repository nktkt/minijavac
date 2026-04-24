package minijavac.parser;

import minijavac.ast.Ast;
import minijavac.ast.BinOperator;
import minijavac.ast.Type;
import minijavac.ast.UnaryOperator;
import minijavac.error.CompileError;
import minijavac.error.SourcePos;
import minijavac.lexer.Token;
import minijavac.lexer.TokenType;

import java.util.ArrayList;
import java.util.List;

/**
 * Recursive-descent parser for MiniJava.
 *
 * Consumes a flat List<Token> produced by the lexer (ending in EOF) and
 * produces an {@link Ast.Program}. On the first syntax error, throws a
 * {@link CompileError} with phase "parse"; no error recovery is performed.
 */
public final class Parser {
    private final List<Token> tokens;
    private int index;

    public Parser(List<Token> tokens) {
        this.tokens = tokens;
        this.index = 0;
    }

    // =========================================================================
    // Public entry point
    // =========================================================================

    public Ast.Program parseProgram() {
        SourcePos pos = peek().pos();
        Ast.ClassDecl cls = parseClassDecl();
        if (peek().type() != TokenType.EOF) {
            throw error("expected end of input but found '" + peek().lexeme() + "'");
        }
        return new Ast.Program(cls, pos);
    }

    // =========================================================================
    // Token utilities
    // =========================================================================

    private Token peek() {
        return tokens.get(index);
    }

    private Token peekAt(int offset) {
        int i = index + offset;
        if (i >= tokens.size()) {
            return tokens.get(tokens.size() - 1);
        }
        return tokens.get(i);
    }

    private Token consume() {
        Token t = tokens.get(index);
        if (t.type() != TokenType.EOF) {
            index++;
        }
        return t;
    }

    private boolean check(TokenType type) {
        return peek().type() == type;
    }

    private boolean match(TokenType... types) {
        for (TokenType t : types) {
            if (peek().type() == t) {
                consume();
                return true;
            }
        }
        return false;
    }

    private Token expect(TokenType type, String what) {
        if (peek().type() != type) {
            throw error("expected " + what + " but found '" + peek().lexeme() + "'");
        }
        return consume();
    }

    private CompileError error(String msg) {
        return new CompileError("parse", peek().pos(), msg);
    }

    // =========================================================================
    // Top-level: class & method declarations
    // =========================================================================

    private Ast.ClassDecl parseClassDecl() {
        SourcePos pos = peek().pos();
        expect(TokenType.CLASS, "'class'");
        Token name = expect(TokenType.IDENT, "class name");
        expect(TokenType.LBRACE, "'{'");
        List<Ast.MethodDecl> methods = new ArrayList<>();
        while (!check(TokenType.RBRACE) && !check(TokenType.EOF)) {
            methods.add(parseMethodDecl());
        }
        expect(TokenType.RBRACE, "'}'");
        return new Ast.ClassDecl(name.lexeme(), methods, pos);
    }

    private Ast.MethodDecl parseMethodDecl() {
        SourcePos pos = peek().pos();
        boolean isPublic = match(TokenType.PUBLIC);
        expect(TokenType.STATIC, "'static'");
        Type returnType = parseReturnType();
        Token name = expect(TokenType.IDENT, "method name");
        expect(TokenType.LPAREN, "'('");
        List<Ast.Param> params = new ArrayList<>();
        if (!check(TokenType.RPAREN)) {
            params.add(parseParam());
            while (match(TokenType.COMMA)) {
                params.add(parseParam());
            }
        }
        expect(TokenType.RPAREN, "')'");
        Ast.Block body = parseBlock();
        return new Ast.MethodDecl(name.lexeme(), returnType, params, body, true, isPublic, pos);
    }

    private Type parseReturnType() {
        Token t = peek();
        return switch (t.type()) {
            case INT -> { consume(); yield Type.INT; }
            case BOOLEAN -> { consume(); yield Type.BOOLEAN; }
            case VOID -> { consume(); yield Type.VOID; }
            default -> throw error("expected return type (int, boolean, or void) but found '" + t.lexeme() + "'");
        };
    }

    private Ast.Param parseParam() {
        SourcePos pos = peek().pos();
        Type type = parseParamType();
        Token name = expect(TokenType.IDENT, "parameter name");
        return new Ast.Param(type, name.lexeme(), pos);
    }

    private Type parseParamType() {
        Token t = peek();
        switch (t.type()) {
            case INT -> {
                consume();
                if (match(TokenType.LBRACKET)) {
                    expect(TokenType.RBRACKET, "']'");
                    return Type.INT_ARRAY;
                }
                return Type.INT;
            }
            case BOOLEAN -> { consume(); return Type.BOOLEAN; }
            case STRING -> {
                consume();
                expect(TokenType.LBRACKET, "'['");
                expect(TokenType.RBRACKET, "']'");
                return Type.STRING_ARRAY;
            }
            default -> throw error("expected parameter type (int, int[], boolean, or String[]) but found '" + t.lexeme() + "'");
        }
    }

    // =========================================================================
    // Statements
    // =========================================================================

    private Ast.Block parseBlock() {
        SourcePos pos = peek().pos();
        expect(TokenType.LBRACE, "'{'");
        List<Ast.Stmt> stmts = new ArrayList<>();
        while (!check(TokenType.RBRACE) && !check(TokenType.EOF)) {
            stmts.add(parseStatement());
        }
        expect(TokenType.RBRACE, "'}'");
        return new Ast.Block(stmts, pos);
    }

    private Ast.Stmt parseStatement() {
        Token t = peek();
        return switch (t.type()) {
            case LBRACE -> parseBlock();
            case INT, BOOLEAN, STRING -> parseVarDecl();
            case IF -> parseIf();
            case WHILE -> parseWhile();
            case DO -> parseDoWhile();
            case FOR -> parseFor();
            case BREAK -> parseBreak();
            case CONTINUE -> parseContinue();
            case RETURN -> parseReturn();
            case SYSTEM -> parsePrint();
            default -> parseExprOrAssignStmt();
        };
    }

    private Ast.Stmt parseBreak() {
        SourcePos pos = peek().pos();
        expect(TokenType.BREAK, "'break'");
        expect(TokenType.SEMI, "';'");
        return new Ast.Break(pos);
    }

    private Ast.Stmt parseContinue() {
        SourcePos pos = peek().pos();
        expect(TokenType.CONTINUE, "'continue'");
        expect(TokenType.SEMI, "';'");
        return new Ast.Continue(pos);
    }

    private Ast.Stmt parseVarDecl() {
        SourcePos pos = peek().pos();
        Type type;
        if (match(TokenType.INT)) {
            if (match(TokenType.LBRACKET)) {
                expect(TokenType.RBRACKET, "']'");
                type = Type.INT_ARRAY;
            } else {
                type = Type.INT;
            }
        } else if (match(TokenType.BOOLEAN)) {
            type = Type.BOOLEAN;
        } else if (match(TokenType.STRING)) {
            type = Type.STRING;
        } else {
            throw error("expected 'int', 'int[]', 'boolean', or 'String' in variable declaration but found '" + peek().lexeme() + "'");
        }
        Token name = expect(TokenType.IDENT, "variable name");
        Ast.Expr init = null;
        if (match(TokenType.ASSIGN)) {
            init = parseExpr();
        }
        expect(TokenType.SEMI, "';'");
        return new Ast.VarDecl(type, name.lexeme(), init, pos);
    }

    private Ast.Stmt parseIf() {
        SourcePos pos = peek().pos();
        expect(TokenType.IF, "'if'");
        expect(TokenType.LPAREN, "'('");
        Ast.Expr cond = parseExpr();
        expect(TokenType.RPAREN, "')'");
        Ast.Stmt thenBody = parseStatement();
        Ast.Stmt elseBody = null;
        if (match(TokenType.ELSE)) {
            elseBody = parseStatement();
        }
        return new Ast.If(cond, thenBody, elseBody, pos);
    }

    private Ast.Stmt parseWhile() {
        SourcePos pos = peek().pos();
        expect(TokenType.WHILE, "'while'");
        expect(TokenType.LPAREN, "'('");
        Ast.Expr cond = parseExpr();
        expect(TokenType.RPAREN, "')'");
        Ast.Stmt body = parseStatement();
        return new Ast.While(cond, body, pos);
    }

    private Ast.Stmt parseDoWhile() {
        SourcePos pos = peek().pos();
        expect(TokenType.DO, "'do'");
        Ast.Stmt body = parseStatement();
        expect(TokenType.WHILE, "'while'");
        expect(TokenType.LPAREN, "'('");
        Ast.Expr cond = parseExpr();
        expect(TokenType.RPAREN, "')'");
        expect(TokenType.SEMI, "';'");
        return new Ast.DoWhile(body, cond, pos);
    }

    private Ast.Stmt parseFor() {
        SourcePos pos = peek().pos();
        expect(TokenType.FOR, "'for'");
        expect(TokenType.LPAREN, "'('");
        Ast.Stmt init = parseForInit();
        expect(TokenType.SEMI, "';'");
        Ast.Expr cond = null;
        if (!check(TokenType.SEMI)) {
            cond = parseExpr();
        }
        expect(TokenType.SEMI, "';'");
        Ast.Stmt update = parseForUpdate();
        expect(TokenType.RPAREN, "')'");
        Ast.Stmt body = parseStatement();

        if (cond == null) {
            cond = new Ast.BoolLit(true, pos);
        }
        List<Ast.Stmt> innerStmts = new ArrayList<>();
        innerStmts.add(body);
        if (update != null) {
            innerStmts.add(update);
        }
        Ast.Block innerBlock = new Ast.Block(List.copyOf(innerStmts), pos);
        Ast.While whileStmt = new Ast.While(cond, innerBlock, pos);

        List<Ast.Stmt> outerStmts = new ArrayList<>();
        if (init != null) {
            outerStmts.add(init);
        }
        outerStmts.add(whileStmt);
        return new Ast.Block(List.copyOf(outerStmts), pos);
    }

    private Ast.Stmt parseForInit() {
        if (check(TokenType.SEMI)) {
            return null;
        }
        SourcePos pos = peek().pos();
        if (check(TokenType.INT) || check(TokenType.BOOLEAN)) {
            Type type;
            if (match(TokenType.INT)) {
                type = Type.INT;
            } else {
                consume(); // BOOLEAN
                type = Type.BOOLEAN;
            }
            Token name = expect(TokenType.IDENT, "variable name");
            Ast.Expr init = null;
            if (match(TokenType.ASSIGN)) {
                init = parseExpr();
            }
            return new Ast.VarDecl(type, name.lexeme(), init, pos);
        }
        if (check(TokenType.IDENT) && isAssignLikeOp(peekAt(1).type())) {
            return parseAssignOrCompound(false);
        }
        throw error("expected variable declaration, assignment, or ';' in for-init but found '" + peek().lexeme() + "'");
    }

    private Ast.Stmt parseForUpdate() {
        if (check(TokenType.RPAREN)) {
            return null;
        }
        if (check(TokenType.IDENT) && isAssignLikeOp(peekAt(1).type())) {
            return parseAssignOrCompound(false);
        }
        throw error("expected assignment in for-update or ')' but found '" + peek().lexeme() + "'");
    }

    private Ast.Stmt parseReturn() {
        SourcePos pos = peek().pos();
        expect(TokenType.RETURN, "'return'");
        Ast.Expr value = null;
        if (!check(TokenType.SEMI)) {
            value = parseExpr();
        }
        expect(TokenType.SEMI, "';'");
        return new Ast.Return(value, pos);
    }

    private Ast.Stmt parsePrint() {
        SourcePos pos = peek().pos();
        expect(TokenType.SYSTEM, "'System'");
        expect(TokenType.DOT, "'.'");
        Token out = expect(TokenType.IDENT, "'out'");
        if (!out.lexeme().equals("out")) {
            throw new CompileError("parse", out.pos(),
                    "expected 'out' but found '" + out.lexeme() + "'");
        }
        expect(TokenType.DOT, "'.'");
        Token println = expect(TokenType.IDENT, "'println'");
        if (!println.lexeme().equals("println")) {
            throw new CompileError("parse", println.pos(),
                    "expected 'println' but found '" + println.lexeme() + "'");
        }
        expect(TokenType.LPAREN, "'('");
        Ast.Expr value = parseExpr();
        expect(TokenType.RPAREN, "')'");
        expect(TokenType.SEMI, "';'");
        return new Ast.Print(value, pos);
    }

    private Ast.Stmt parseExprOrAssignStmt() {
        SourcePos pos = peek().pos();
        if (check(TokenType.IDENT) && peekAt(1).type() == TokenType.LBRACKET) {
            Token name = consume();
            consume(); // '['
            Ast.Expr index = parseExpr();
            expect(TokenType.RBRACKET, "']'");
            expect(TokenType.ASSIGN, "'='");
            Ast.Expr value = parseExpr();
            expect(TokenType.SEMI, "';'");
            return new Ast.ArrayAssign(name.lexeme(), index, value, pos);
        }
        if (check(TokenType.IDENT) && isAssignLikeOp(peekAt(1).type())) {
            return parseAssignOrCompound(true);
        }
        Ast.Expr expr = parseExpr();
        expect(TokenType.SEMI, "';'");
        return new Ast.ExprStmt(expr, pos);
    }

    // Pre-condition: peek() is IDENT, peekAt(1) is ASSIGN, PLUS_EQ, MINUS_EQ,
    // STAR_EQ, SLASH_EQ, PERCENT_EQ, PLUS_PLUS, or MINUS_MINUS.
    // If expectSemi is true, the method ALSO consumes the trailing ';'.
    private Ast.Stmt parseAssignOrCompound(boolean expectSemi) {
        SourcePos pos = peek().pos();
        Token name = consume();                           // IDENT
        TokenType op = peek().type();
        Ast.Expr value;
        if (op == TokenType.ASSIGN) {
            consume();
            value = parseExpr();
        } else if (op == TokenType.PLUS_PLUS || op == TokenType.MINUS_MINUS) {
            consume();
            BinOperator b = (op == TokenType.PLUS_PLUS) ? BinOperator.ADD : BinOperator.SUB;
            value = new Ast.BinOp(b,
                    new Ast.VarRef(name.lexeme(), pos),
                    new Ast.IntLit(1, pos),
                    pos);
        } else {
            BinOperator b = compoundOp(op);
            consume();
            Ast.Expr rhs = parseExpr();
            value = new Ast.BinOp(b,
                    new Ast.VarRef(name.lexeme(), pos),
                    rhs,
                    pos);
        }
        if (expectSemi) expect(TokenType.SEMI, "';'");
        return new Ast.Assign(name.lexeme(), value, pos);
    }

    private BinOperator compoundOp(TokenType t) {
        return switch (t) {
            case PLUS_EQ    -> BinOperator.ADD;
            case MINUS_EQ   -> BinOperator.SUB;
            case STAR_EQ    -> BinOperator.MUL;
            case SLASH_EQ   -> BinOperator.DIV;
            case PERCENT_EQ -> BinOperator.MOD;
            default -> throw error("expected assignment operator");
        };
    }

    private static boolean isAssignLikeOp(TokenType t) {
        return switch (t) {
            case ASSIGN, PLUS_EQ, MINUS_EQ, STAR_EQ, SLASH_EQ, PERCENT_EQ,
                 PLUS_PLUS, MINUS_MINUS -> true;
            default -> false;
        };
    }

    // =========================================================================
    // Expressions (left-associative precedence climbing)
    // =========================================================================

    private Ast.Expr parseExpr() {
        return parseTernary();
    }

    private Ast.Expr parseTernary() {
        SourcePos pos = peek().pos();
        Ast.Expr cond = parseOr();
        if (match(TokenType.QUESTION)) {
            Ast.Expr thenE = parseExpr();           // allow nested ternary in 'then'
            expect(TokenType.COLON, "':'");
            Ast.Expr elseE = parseTernary();        // right-associative
            return new Ast.Ternary(cond, thenE, elseE, pos);
        }
        return cond;
    }

    private Ast.Expr parseOr() {
        SourcePos pos = peek().pos();
        Ast.Expr left = parseAnd();
        while (match(TokenType.OR)) {
            Ast.Expr right = parseAnd();
            left = new Ast.BinOp(BinOperator.OR, left, right, pos);
        }
        return left;
    }

    private Ast.Expr parseAnd() {
        SourcePos pos = peek().pos();
        Ast.Expr left = parseEq();
        while (match(TokenType.AND)) {
            Ast.Expr right = parseEq();
            left = new Ast.BinOp(BinOperator.AND, left, right, pos);
        }
        return left;
    }

    private Ast.Expr parseEq() {
        SourcePos pos = peek().pos();
        Ast.Expr left = parseRel();
        while (true) {
            BinOperator op;
            if (match(TokenType.EQ)) op = BinOperator.EQ;
            else if (match(TokenType.NEQ)) op = BinOperator.NEQ;
            else break;
            Ast.Expr right = parseRel();
            left = new Ast.BinOp(op, left, right, pos);
        }
        return left;
    }

    private Ast.Expr parseRel() {
        SourcePos pos = peek().pos();
        Ast.Expr left = parseAdd();
        while (true) {
            BinOperator op;
            if (match(TokenType.LT)) op = BinOperator.LT;
            else if (match(TokenType.LE)) op = BinOperator.LE;
            else if (match(TokenType.GT)) op = BinOperator.GT;
            else if (match(TokenType.GE)) op = BinOperator.GE;
            else break;
            Ast.Expr right = parseAdd();
            left = new Ast.BinOp(op, left, right, pos);
        }
        return left;
    }

    private Ast.Expr parseAdd() {
        SourcePos pos = peek().pos();
        Ast.Expr left = parseMul();
        while (true) {
            BinOperator op;
            if (match(TokenType.PLUS)) op = BinOperator.ADD;
            else if (match(TokenType.MINUS)) op = BinOperator.SUB;
            else break;
            Ast.Expr right = parseMul();
            left = new Ast.BinOp(op, left, right, pos);
        }
        return left;
    }

    private Ast.Expr parseMul() {
        SourcePos pos = peek().pos();
        Ast.Expr left = parseUnary();
        while (true) {
            BinOperator op;
            if (match(TokenType.STAR)) op = BinOperator.MUL;
            else if (match(TokenType.SLASH)) op = BinOperator.DIV;
            else if (match(TokenType.PERCENT)) op = BinOperator.MOD;
            else break;
            Ast.Expr right = parseUnary();
            left = new Ast.BinOp(op, left, right, pos);
        }
        return left;
    }

    private Ast.Expr parseUnary() {
        SourcePos pos = peek().pos();
        if (match(TokenType.BANG)) {
            Ast.Expr operand = parseUnary();
            return new Ast.UnaryOp(UnaryOperator.NOT, operand, pos);
        }
        if (match(TokenType.MINUS)) {
            Ast.Expr operand = parseUnary();
            return new Ast.UnaryOp(UnaryOperator.NEG, operand, pos);
        }
        return parsePrimary();
    }

    private Ast.Expr parsePrimary() {
        Token t = peek();
        SourcePos pos = t.pos();
        switch (t.type()) {
            case INT_LIT -> {
                consume();
                int value;
                try {
                    value = Integer.parseInt(t.lexeme());
                } catch (NumberFormatException e) {
                    throw new CompileError("parse", pos,
                            "invalid integer literal '" + t.lexeme() + "'");
                }
                return new Ast.IntLit(value, pos);
            }
            case TRUE -> {
                consume();
                return new Ast.BoolLit(true, pos);
            }
            case FALSE -> {
                consume();
                return new Ast.BoolLit(false, pos);
            }
            case STRING_LIT -> {
                consume();
                return new Ast.StringLit(t.lexeme(), pos);
            }
            case IDENT -> {
                Token name = consume();
                if (match(TokenType.LPAREN)) {
                    List<Ast.Expr> args = new ArrayList<>();
                    if (!check(TokenType.RPAREN)) {
                        args.add(parseExpr());
                        while (match(TokenType.COMMA)) {
                            args.add(parseExpr());
                        }
                    }
                    expect(TokenType.RPAREN, "')'");
                    return new Ast.MethodCall(name.lexeme(), args, pos);
                }
                if (match(TokenType.LBRACKET)) {
                    Ast.Expr index = parseExpr();
                    expect(TokenType.RBRACKET, "']'");
                    return new Ast.ArrayAccess(name.lexeme(), index, pos);
                }
                if (match(TokenType.DOT)) {
                    Token field = expect(TokenType.IDENT, "'length'");
                    if (!field.lexeme().equals("length")) {
                        throw new CompileError("parse", field.pos(),
                                "expected 'length' but found '" + field.lexeme() + "'");
                    }
                    return new Ast.ArrayLength(name.lexeme(), pos);
                }
                return new Ast.VarRef(name.lexeme(), pos);
            }
            case NEW -> {
                consume();
                expect(TokenType.INT, "'int' (only int[] arrays are supported)");
                expect(TokenType.LBRACKET, "'['");
                Ast.Expr size = parseExpr();
                expect(TokenType.RBRACKET, "']'");
                return new Ast.NewArray(Type.INT, size, pos);
            }
            case LPAREN -> {
                consume();
                Ast.Expr e = parseExpr();
                expect(TokenType.RPAREN, "')'");
                return e;
            }
            default -> throw error("expected expression but found '" + t.lexeme() + "'");
        }
    }
}
