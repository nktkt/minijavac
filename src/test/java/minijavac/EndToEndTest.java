package minijavac;

import minijavac.codegen.CodeGenerator;
import minijavac.lexer.Lexer;
import minijavac.parser.Parser;
import minijavac.semantic.SemanticResult;
import minijavac.semantic.TypeChecker;
import org.junit.jupiter.api.Test;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

public class EndToEndTest {

    /**
     * Compiles {@code source} into a .class in a temp dir and runs it; returns
     * stdout (without trailing newline).
     */
    static String compileAndRun(String source) throws Exception {
        Path tmp = Files.createTempDirectory("mj-e2e-");
        try {
            // 1. Lex + parse + check + codegen directly (no subprocess for the compiler).
            var tokens = new Lexer(source).tokenize();
            var program = new Parser(tokens).parseProgram();
            SemanticResult sem = new TypeChecker(program).check();
            CodeGenerator gen = new CodeGenerator(program, sem);
            byte[] bytes = gen.generate();
            Path classFile = tmp.resolve(gen.className() + ".class");
            Files.write(classFile, bytes);

            // 2. Run via `java` as a subprocess — use the current JVM's java binary.
            String javaHome = System.getProperty("java.home");
            Path javaExe = Path.of(javaHome, "bin", "java");

            ProcessBuilder pb = new ProcessBuilder(
                    javaExe.toString(), "-cp", tmp.toString(), gen.className());
            pb.redirectErrorStream(true);
            Process p = pb.start();
            String stdout = new String(p.getInputStream().readAllBytes());
            int exit = p.waitFor();
            if (exit != 0) {
                throw new RuntimeException("Program exited " + exit + ":\n" + stdout);
            }
            return stdout.stripTrailing();
        } finally {
            // Best-effort cleanup.
            try (var s = Files.walk(tmp)) {
                s.sorted(java.util.Comparator.reverseOrder()).forEach(path -> {
                    try { Files.delete(path); } catch (Exception ignore) {}
                });
            } catch (Exception ignore) {}
        }
    }

    @Test
    void hello() throws Exception {
        String out = compileAndRun(
                "class T { public static void main(String[] args) { "
                + "  System.out.println(42); "
                + "} }");
        assertEquals("42", out);
    }

    @Test
    void arithmetic() throws Exception {
        String out = compileAndRun(
                "class T { public static void main(String[] args) { "
                + "  System.out.println(1 + 2 * 3); "
                + "} }");
        assertEquals("7", out);
    }

    @Test
    void forLoopAndArrays() throws Exception {
        String out = compileAndRun(
                "class T { public static void main(String[] args) { "
                + "  int[] a = new int[5]; "
                + "  int sum = 0; "
                + "  for (int i = 0; i < a.length; i++) { a[i] = i * i; sum += a[i]; } "
                + "  System.out.println(sum); "
                + "} }");
        assertEquals("30", out);
    }

    @Test
    void recursiveFactorial() throws Exception {
        String out = compileAndRun(
                "class T { "
                + "  public static int fact(int n) { "
                + "    if (n <= 1) { return 1; } "
                + "    return n * fact(n - 1); "
                + "  } "
                + "  public static void main(String[] args) { "
                + "    System.out.println(fact(6)); "
                + "  } "
                + "}");
        assertEquals("720", out);
    }

    @Test
    void ternaryAndConcat() throws Exception {
        String out = compileAndRun(
                "class T { public static void main(String[] args) { "
                + "  System.out.println(\"n=\" + (1 < 2 ? 10 : 20)); "
                + "} }");
        assertEquals("n=10", out);
    }

    @Test
    void breakAndContinue() throws Exception {
        // Print 1,2,4 — skip 3 via continue, stop at 5 via break.
        String out = compileAndRun(
                "class T { public static void main(String[] args) { "
                + "  int i = 0; "
                + "  while (i < 10) { "
                + "    i = i + 1; "
                + "    if (i == 3) { continue; } "
                + "    if (i == 5) { break; } "
                + "    System.out.println(i); "
                + "  } "
                + "} }");
        assertEquals("1\n2\n4", out);
    }

    @Test
    void stringEscapes() throws Exception {
        String out = compileAndRun(
                "class T { public static void main(String[] args) { "
                + "  System.out.println(\"a\\tb\\nc\"); "
                + "} }");
        assertEquals("a\tb\nc", out);
    }
}
