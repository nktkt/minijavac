package minijavac.ast;

import minijavac.error.SourcePos;

import java.util.List;

/**
 * All AST node definitions as sealed interfaces and records.
 *
 * A {@link Program} contains exactly one {@link ClassDecl}. A class contains
 * a list of {@link MethodDecl}s. Statements and expressions are sealed hierarchies.
 *
 * Semantic information (resolved types, resolved methods) is stored outside the
 * AST in SemanticResult — the AST itself is immutable.
 */
public final class Ast {
    private Ast() {}

    public record Program(ClassDecl cls, SourcePos pos) {}

    public record ClassDecl(String name, List<MethodDecl> methods, SourcePos pos) {}

    public record MethodDecl(
            String name,
            Type returnType,
            List<Param> params,
            Block body,
            boolean isStatic,
            boolean isPublic,
            SourcePos pos) {}

    public record Param(Type type, String name, SourcePos pos) {}

    // ---------------- Statements ----------------
    public sealed interface Stmt permits
            Block, VarDecl, Assign, ArrayAssign, If, While, DoWhile, Return, Print, ExprStmt,
            Break, Continue {
        SourcePos pos();
    }

    public record Block(List<Stmt> stmts, SourcePos pos) implements Stmt {}

    public record VarDecl(Type type, String name, Expr init /* nullable */, SourcePos pos) implements Stmt {}

    public record Assign(String name, Expr value, SourcePos pos) implements Stmt {}

    public record ArrayAssign(String arrayName, Expr index, Expr value, SourcePos pos) implements Stmt {}

    public record If(Expr cond, Stmt thenBody, Stmt elseBody /* nullable */, SourcePos pos) implements Stmt {}

    public record While(Expr cond, Stmt body, SourcePos pos) implements Stmt {}

    public record DoWhile(Stmt body, Expr cond, SourcePos pos) implements Stmt {}

    public record Return(Expr value /* nullable */, SourcePos pos) implements Stmt {}

    public record Print(Expr value, SourcePos pos) implements Stmt {}

    public record ExprStmt(Expr expr, SourcePos pos) implements Stmt {}

    public record Break(SourcePos pos) implements Stmt {}

    public record Continue(SourcePos pos) implements Stmt {}

    // ---------------- Expressions ----------------
    public sealed interface Expr permits
            IntLit, BoolLit, StringLit, VarRef, BinOp, UnaryOp, MethodCall,
            NewArray, ArrayAccess, ArrayLength, Ternary {
        SourcePos pos();
    }

    /** {@code cond ? thenExpr : elseExpr}. Both branches must have the same type. */
    public record Ternary(Expr cond, Expr thenExpr, Expr elseExpr, SourcePos pos) implements Expr {}

    /** {@code new int[size]} — allocate an array of {@code elementType}. */
    public record NewArray(Type elementType, Expr size, SourcePos pos) implements Expr {}

    /** {@code arr[index]} — read element. */
    public record ArrayAccess(String arrayName, Expr index, SourcePos pos) implements Expr {}

    /** {@code arr.length} — get length. */
    public record ArrayLength(String arrayName, SourcePos pos) implements Expr {}

    public record IntLit(int value, SourcePos pos) implements Expr {}

    public record BoolLit(boolean value, SourcePos pos) implements Expr {}

    public record StringLit(String value, SourcePos pos) implements Expr {}

    public record VarRef(String name, SourcePos pos) implements Expr {}

    public record BinOp(BinOperator op, Expr left, Expr right, SourcePos pos) implements Expr {}

    public record UnaryOp(UnaryOperator op, Expr operand, SourcePos pos) implements Expr {}

    public record MethodCall(String name, List<Expr> args, SourcePos pos) implements Expr {}
}
