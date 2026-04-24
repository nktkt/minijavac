package minijavac.semantic;

import minijavac.ast.Ast;
import minijavac.ast.Type;

import java.util.Map;

/**
 * Output of the semantic analyzer, consumed by the code generator.
 *
 * <ul>
 *   <li>{@code classInfo} — class name + method signatures, used for resolving calls.</li>
 *   <li>{@code typeOf} — type of every {@link Ast.Expr} in the program (keyed by identity).</li>
 * </ul>
 *
 * IdentityHashMap is used for {@code typeOf} because two distinct AST nodes may be
 * equal-by-value (same record content) but should still be tracked separately.
 */
public record SemanticResult(
        ClassInfo classInfo,
        Map<Ast.Expr, Type> typeOf) {}
