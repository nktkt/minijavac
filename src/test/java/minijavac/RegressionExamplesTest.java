package minijavac;

import minijavac.codegen.CodeGenerator;
import minijavac.lexer.Lexer;
import minijavac.parser.Parser;
import minijavac.semantic.SemanticResult;
import minijavac.semantic.TypeChecker;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Comparator;
import java.util.stream.Stream;

import static org.junit.jupiter.api.Assertions.assertEquals;

/**
 * Iterates over every {@code .mj} file in {@code examples/} — compiles and runs
 * each one, asserting the program exits cleanly (exit code 0). A regression net.
 */
public class RegressionExamplesTest {

    private static Path examplesDir() {
        // Project root is Maven's current working directory when running tests.
        return Path.of("examples");
    }

    static Stream<Path> examplePaths() throws Exception {
        Path dir = examplesDir();
        if (!Files.isDirectory(dir)) {
            return Stream.empty();
        }
        try (var s = Files.list(dir)) {
            return s.filter(p -> p.getFileName().toString().endsWith(".mj"))
                    .sorted(Comparator.comparing(p -> p.getFileName().toString()))
                    .toList()
                    .stream();
        }
    }

    @ParameterizedTest(name = "{0}")
    @MethodSource("examplePaths")
    void compileAndRunExample(Path example) throws Exception {
        Assumptions.assumeTrue(Files.isRegularFile(example),
                "example missing: " + example);

        String source = Files.readString(example);
        Path tmp = Files.createTempDirectory("mj-reg-");
        try {
            var tokens = new Lexer(source).tokenize();
            var program = new Parser(tokens).parseProgram();
            SemanticResult sem = new TypeChecker(program).check();
            CodeGenerator gen = new CodeGenerator(program, sem);
            byte[] bytes = gen.generate();
            Path classFile = tmp.resolve(gen.className() + ".class");
            Files.write(classFile, bytes);

            String javaHome = System.getProperty("java.home");
            Path javaExe = Path.of(javaHome, "bin", "java");

            ProcessBuilder pb = new ProcessBuilder(
                    javaExe.toString(), "-cp", tmp.toString(), gen.className());
            pb.redirectErrorStream(true);
            Process p = pb.start();
            String stdout = new String(p.getInputStream().readAllBytes());
            int exit = p.waitFor();
            assertEquals(0, exit,
                    "example " + example.getFileName() + " exited non-zero:\n" + stdout);
        } finally {
            try (var s = Files.walk(tmp)) {
                s.sorted(Comparator.reverseOrder()).forEach(path -> {
                    try { Files.delete(path); } catch (Exception ignore) {}
                });
            } catch (Exception ignore) {}
        }
    }
}
