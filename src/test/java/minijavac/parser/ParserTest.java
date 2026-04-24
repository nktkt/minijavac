package minijavac.parser;

import minijavac.ast.Ast;
import minijavac.ast.BinOperator;
import minijavac.error.CompileError;
import minijavac.lexer.Lexer;
import minijavac.lexer.Token;
import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

public class ParserTest {

    private static Ast.Program parse(String src) {
        List<Token> tokens = new Lexer(src).tokenize();
        return new Parser(tokens).parseProgram();
    }

    @Test
    void parsesSimpleClass() {
        Ast.Program p = parse(
                "class Foo { public static void main(String[] args) { int x = 1; } }");
        Ast.ClassDecl cls = p.cls();
        assertEquals("Foo", cls.name());
        assertEquals(1, cls.methods().size());
        Ast.MethodDecl m = cls.methods().get(0);
        assertEquals("main", m.name());
        List<Ast.Stmt> stmts = m.body().stmts();
        assertEquals(1, stmts.size());
        assertInstanceOf(Ast.VarDecl.class, stmts.get(0));
        Ast.VarDecl vd = (Ast.VarDecl) stmts.get(0);
        assertEquals("x", vd.name());
    }

    @Test
    void parsesOperatorPrecedence() {
        // Wrap the expression in a class that has a main; pull out the return expression.
        Ast.Program p = parse(
                "class C { "
                + "  public static int f() { return 1 + 2 * 3; } "
                + "  public static void main(String[] args) {} "
                + "}");
        Ast.MethodDecl f = p.cls().methods().get(0);
        assertEquals("f", f.name());
        Ast.Stmt s = f.body().stmts().get(0);
        Ast.Return ret = (Ast.Return) s;
        Ast.Expr e = ret.value();
        // Expect BinOp(ADD, 1, BinOp(MUL, 2, 3)).
        Ast.BinOp top = assertInstanceOf(Ast.BinOp.class, e);
        assertEquals(BinOperator.ADD, top.op());
        assertEquals(1, ((Ast.IntLit) top.left()).value());
        Ast.BinOp right = assertInstanceOf(Ast.BinOp.class, top.right());
        assertEquals(BinOperator.MUL, right.op());
        assertEquals(2, ((Ast.IntLit) right.left()).value());
        assertEquals(3, ((Ast.IntLit) right.right()).value());
    }

    @Test
    void parsesTernaryRightAssociative() {
        // Wrap in a method body's expression — embed inside a return of a method returning int.
        // But `a,b,c,d,e` need to be declared. Easiest: declare them then return a ternary.
        Ast.Program p = parse(
                "class C { "
                + "  public static int f(boolean a, int b, boolean c, int d, int e) { "
                + "    return a ? b : c ? d : e; "
                + "  } "
                + "  public static void main(String[] args) {} "
                + "}");
        Ast.MethodDecl f = p.cls().methods().get(0);
        Ast.Return ret = (Ast.Return) f.body().stmts().get(0);
        Ast.Ternary outer = assertInstanceOf(Ast.Ternary.class, ret.value());
        // outer.cond = a, outer.thenExpr = b, outer.elseExpr = Ternary(c, d, e)
        assertEquals("a", ((Ast.VarRef) outer.cond()).name());
        assertEquals("b", ((Ast.VarRef) outer.thenExpr()).name());
        Ast.Ternary inner = assertInstanceOf(Ast.Ternary.class, outer.elseExpr());
        assertEquals("c", ((Ast.VarRef) inner.cond()).name());
        assertEquals("d", ((Ast.VarRef) inner.thenExpr()).name());
        assertEquals("e", ((Ast.VarRef) inner.elseExpr()).name());
    }

    @Test
    void reportsUnexpectedToken() {
        CompileError err = assertThrows(CompileError.class,
                () -> parse("class Foo { public static void main(String[] args) { int = 3; } }"));
        assertEquals("parse", err.phase());
    }
}
