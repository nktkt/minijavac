package minijavac.semantic;

import minijavac.ast.Ast;
import minijavac.lexer.Lexer;
import minijavac.parser.Parser;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

public class TypeCheckerTest {

    private static Ast.Program parse(String src) {
        return new Parser(new Lexer(src).tokenize()).parseProgram();
    }

    private static SemanticResult check(String src) {
        return new TypeChecker(parse(src)).check();
    }

    private static String checkExpectingError(String src) {
        RuntimeException ex = assertThrows(RuntimeException.class, () -> check(src));
        return ex.getMessage();
    }

    @Test
    void acceptsWellTypedProgram() {
        SemanticResult r = check(
                "class T { public static void main(String[] args) { "
                + "  int x = 1; int y = x + 2; System.out.println(y); "
                + "} }");
        assertNotNull(r);
        assertEquals("T", r.classInfo().name());
    }

    @Test
    void reportsUndefinedVariable() {
        String msg = checkExpectingError(
                "class T { public static void main(String[] args) { System.out.println(zz); } }");
        assertTrue(msg.contains("undefined variable 'zz'"),
                "expected undefined variable message but got: " + msg);
    }

    @Test
    void reportsTypeMismatch() {
        String msg = checkExpectingError(
                "class T { public static void main(String[] args) { int x = true; } }");
        assertTrue(
                msg.contains("type INT with value of type BOOLEAN")
                        || (msg.contains("INT") && msg.contains("BOOLEAN")),
                "expected int vs boolean mismatch but got: " + msg);
    }

    @Test
    void reportsBreakOutsideLoop() {
        String msg = checkExpectingError(
                "class T { public static void main(String[] args) { break; } }");
        assertTrue(msg.contains("'break' outside of loop"),
                "expected break-outside-of-loop message but got: " + msg);
    }
}
