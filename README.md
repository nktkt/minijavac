# minijavac

A compiler for a subset of Java, written in Java 21, targeting JVM bytecode
(`.class` files runnable by any standard `java` runtime).

It exists as a teaching project: each compilation pass is a separate, focused
module, and the language supported is rich enough to express real programs
(arrays, recursion, strings, control flow) while staying small enough to read
end-to-end in an afternoon.

## Language features

- **Types**: `int`, `boolean`, `int[]`, `String`, `String[]` (`main` parameter)
- **Control flow**: `if/else`, `while`, `do-while`, `for`, `break`, `continue`,
  `return`
- **Operators**: arithmetic (`+ - * / %`), comparison (`< <= > >= == !=`),
  logical `&& || !` with short-circuit, unary `-`, compound assignment
  (`+= -= *= /= %=`), post-`++`/`--`, ternary `? :`
- **Arrays**: `new int[n]`, indexing, `a.length`, pass/return across methods
- **Strings**: literals with escape sequences (`\n \t \r \\ \" \0`),
  concatenation with `+` (auto-converts `int`/`boolean`), `System.out.println`
- **Scoping**: Java-compatible block scoping — shadowing outer scopes is
  allowed, and the same name can be reused in sibling scopes
- **Methods**: static methods, mutual recursion

## Compiler features

- Four-phase pipeline: **lexer → parser → type checker → code generator**,
  each implemented as an independent module.
- Code generator emits real JVM bytecode via [ASM](https://asm.ow2.io/);
  output `.class` files run under any JDK.
- `rustc`-style error output with source excerpts and caret markers; multiple
  errors are collected and reported in a single run.
- Pattern-matching `switch` over sealed AST interfaces (Java 21 records +
  sealed types) so every pass is exhaustive by construction.

## Build

Requires Java 21+ and Maven.

```sh
mvn package
```

## Compile & run a program

```sh
# Build classpath once
CP="target/classes:$(mvn -q dependency:build-classpath -Dmdep.outputFile=/tmp/cp.txt && cat /tmp/cp.txt)"

# Compile a MiniJava source file
java -cp "$CP" minijavac.Main examples/Factorial.mj -o out

# Run the generated class with plain `java`
java -cp out Factorial
```

Output:
```
1
2
6
24
120
720
```

## Test

```sh
mvn test
```

37 JUnit 5 tests across the lexer, parser, type checker, end-to-end
compile-and-run, plus a regression pass over every `.mj` file under
`examples/`.

## Example

`examples/Showcase.mj` exercises most of the language — arrays, ternaries,
string concatenation, `for`, `while`, `break`, compound assignment, nested
methods:

```java
class Showcase {
    public static boolean isPrime(int n) {
        if (n < 2) { return false; }
        for (int d = 2; d * d <= n; d++) {
            if (n % d == 0) { return false; }
        }
        return true;
    }

    public static int collatzSteps(int n) {
        int steps = 0;
        while (n != 1) {
            if (n % 2 == 0) { n /= 2; } else { n = 3 * n + 1; }
            steps++;
            if (steps > 1000) { break; }
        }
        return steps;
    }

    public static void main(String[] args) {
        int limit = 20;
        int[] primes = new int[limit];
        int found = 0;
        for (int i = 2; found < limit; i++) {
            if (isPrime(i)) { primes[found] = i; found++; }
        }
        System.out.println("first " + limit + " primes:");
        for (int i = 0; i < primes.length; i++) {
            String tag = primes[i] % 10 == 3 ? " <- ends in 3" : "";
            System.out.println("  [" + i + "] " + primes[i] + tag);
        }
        System.out.println("collatz steps for 1..10:");
        for (int n = 1; n <= 10; n++) {
            System.out.println("  " + n + " -> " + collatzSteps(n));
        }
    }
}
```

## Error reporting

Invalid programs produce `rustc`-style diagnostics:

```
error[sem] te.mj:3:17: cannot initialize variable 'x' of type INT with value of type BOOLEAN
  |
3 |         int x = true;
  |                 ^

error[sem] te.mj:4:17: cannot apply + to types INT and BOOLEAN
  |
4 |         int y = x + false;
  |                 ^

error[sem] te.mj:5:13: if condition must be boolean, got INT
  |
5 |         if (x) { System.out.println(x); }
  |             ^
```

Multi-phase errors: `[lex]`, `[parse]`, and `[sem]` each carry a position and
a source excerpt.

## Architecture

| Phase          | Input                    | Output                    | Package               |
|----------------|--------------------------|---------------------------|-----------------------|
| Lexer          | source string            | `List<Token>`             | `minijavac.lexer`     |
| Parser         | `List<Token>`            | `Ast.Program`             | `minijavac.parser`    |
| Type checker   | `Ast.Program`            | `SemanticResult`          | `minijavac.semantic`  |
| Code generator | `Ast.Program` + types    | `byte[]` (JVM `.class`)   | `minijavac.codegen`   |

The AST lives in `minijavac.ast.Ast` as sealed interfaces `Stmt` and `Expr`
with record-based nodes. Every pass matches exhaustively via Java 21
pattern-switch.

### Source tree

```
src/main/java/minijavac/
├── Main.java                      CLI entry point
├── ast/                           AST records + sealed interfaces
├── codegen/CodeGenerator.java     ASM-based JVM bytecode emitter
├── error/                         CompileError, ErrorReporter, formatter
├── lexer/                         Token, TokenType, Lexer
├── parser/Parser.java             Recursive-descent parser
└── semantic/                      Type checker + SymbolTable / ClassInfo

src/test/java/minijavac/
├── EndToEndTest.java              compile → .class → `java` → assert stdout
├── RegressionExamplesTest.java    runs every examples/*.mj
├── lexer/LexerTest.java
├── parser/ParserTest.java
└── semantic/TypeCheckerTest.java

examples/                          17 sample .mj programs
```

## How it was built

`minijavac` was constructed incrementally through multiple rounds of parallel
sub-agent work. In each round, I defined the shared interfaces (tokens, AST
nodes, type system additions), then spawned focused sub-agents to implement
features on non-overlapping files in parallel — for example the first round
built the lexer, parser, type checker, and code generator simultaneously, and
later rounds parallelised additions like `for` loops, nested scoping,
`break`/`continue`, string concatenation, ternary, compound assignment,
do-while, and the JUnit test suite.

Across 5 rounds, 14 sub-agents collectively produced ~2.3k lines of compiler
code and ~440 lines of tests.
