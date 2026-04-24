package minijavac;

import minijavac.ast.Ast;
import minijavac.codegen.CodeGenerator;
import minijavac.error.CompileError;
import minijavac.error.ErrorFormatter;
import minijavac.error.ErrorReporter;
import minijavac.lexer.Lexer;
import minijavac.lexer.Token;
import minijavac.parser.Parser;
import minijavac.semantic.SemanticResult;
import minijavac.semantic.TypeChecker;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;

public final class Main {
    public static void main(String[] args) throws Exception {
        if (args.length < 1) {
            System.err.println("usage: minijavac <source.mj> [-o <outdir>]");
            System.exit(2);
        }
        Path source = Path.of(args[0]);
        Path outDir = Path.of(".");
        for (int i = 1; i < args.length; i++) {
            if (args[i].equals("-o") && i + 1 < args.length) {
                outDir = Path.of(args[++i]);
            }
        }

        String src = null;
        String fileName = source.getFileName() != null ? source.getFileName().toString() : source.toString();

        try {
            src = Files.readString(source);
            List<Token> tokens = new Lexer(src).tokenize();
            Ast.Program program = new Parser(tokens).parseProgram();
            SemanticResult sem = new TypeChecker(program).check();
            CodeGenerator gen = new CodeGenerator(program, sem);
            byte[] bytes = gen.generate();

            Files.createDirectories(outDir);
            Path out = outDir.resolve(gen.className() + ".class");
            Files.write(out, bytes);
            System.out.println("wrote " + out.toAbsolutePath());
        } catch (CompileError e) {
            System.err.println(ErrorFormatter.format(fileName, src, e.phase(), e.pos(), e.rawMessage()));
            System.exit(1);
        } catch (ErrorReporter.MultiCompileError e) {
            StringBuilder sb = new StringBuilder();
            for (CompileError ce : e.errors()) {
                if (sb.length() > 0) sb.append("\n\n");
                sb.append(ErrorFormatter.format(fileName, src, ce.phase(), ce.pos(), ce.rawMessage()));
            }
            System.err.println(sb);
            System.exit(1);
        }
    }
}
