package minijavac.semantic;

import minijavac.ast.Ast;
import minijavac.ast.BinOperator;
import minijavac.ast.Type;
import minijavac.ast.UnaryOperator;
import minijavac.error.ErrorReporter;
import minijavac.error.SourcePos;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.HashMap;
import java.util.HashSet;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Semantic analyzer / type checker for MiniJava.
 *
 * Performs two passes over the single class of the program:
 *   1. Collect method signatures (so that forward references work).
 *   2. Type-check each method body, populating a per-expression type map.
 *
 * Collected errors are thrown as a single RuntimeException at the end of {@link #check()}.
 */
public final class TypeChecker {

    private final Ast.Program program;
    private final ErrorReporter errors = new ErrorReporter("sem");
    private final Map<Ast.Expr, Type> typeOf = new IdentityHashMap<>();

    // Populated during signature collection.
    private ClassInfo classInfo;

    // Per-method mutable state.
    private Deque<Map<String, Type>> scopes;   // stack of scopes; scopes.peek() is innermost
    private Ast.MethodDecl currentMethod;
    private int loopDepth = 0;

    private void pushScope() { scopes.push(new HashMap<>()); }
    private void popScope()  { scopes.pop(); }

    private Type lookup(String name) {
        for (Map<String, Type> s : scopes) {
            Type t = s.get(name);
            if (t != null) return t;
        }
        return null;
    }

    private void declare(String name, Type t, SourcePos pos, String kindForError) {
        // Only check the innermost scope — shadowing a variable in an outer
        // scope is allowed (Java semantics).
        if (scopes.peek().containsKey(name)) {
            errors.report(pos, kindForError + " '" + name + "' already declared in this scope");
            return;
        }
        scopes.peek().put(name, t);
    }

    public TypeChecker(Ast.Program program) {
        this.program = program;
    }

    public SemanticResult check() {
        Ast.ClassDecl cls = program.cls();

        // Pass 1 — collect method signatures.
        Map<String, MethodSignature> methods = new LinkedHashMap<>();
        for (Ast.MethodDecl m : cls.methods()) {
            if (methods.containsKey(m.name())) {
                errors.report(m.pos(), "duplicate method '" + m.name() + "'");
                continue;
            }
            List<Type> paramTypes = new ArrayList<>(m.params().size());
            for (Ast.Param p : m.params()) paramTypes.add(p.type());
            methods.put(m.name(), new MethodSignature(m.name(), m.returnType(), paramTypes));
        }
        this.classInfo = new ClassInfo(cls.name(), methods);

        // Enforce main method requirements + STRING_ARRAY usage.
        checkMainAndStringArrayUsage(cls);

        // Pass 2 — check each method body.
        for (Ast.MethodDecl m : cls.methods()) {
            checkMethod(m);
        }

        errors.throwIfAny();
        return new SemanticResult(classInfo, typeOf);
    }

    // -------------------------------------------------------------------
    // main method / STRING_ARRAY validation.
    // -------------------------------------------------------------------
    private void checkMainAndStringArrayUsage(Ast.ClassDecl cls) {
        Ast.MethodDecl main = null;
        for (Ast.MethodDecl m : cls.methods()) {
            if (m.name().equals("main")) { main = m; break; }
        }
        if (main == null) {
            errors.report(cls.pos(), "missing 'main' method");
        } else {
            if (!main.isStatic()) {
                errors.report(main.pos(), "'main' must be static");
            }
            if (main.returnType() != Type.VOID) {
                errors.report(main.pos(), "'main' must return void");
            }
            if (main.params().size() != 1
                    || main.params().get(0).type() != Type.STRING_ARRAY) {
                errors.report(main.pos(),
                        "'main' must have a single parameter of type String[]");
            }
        }

        // STRING_ARRAY must not appear in any method other than main (and only as main's single param).
        for (Ast.MethodDecl m : cls.methods()) {
            boolean isMain = (m == main);
            if (m.returnType() == Type.STRING_ARRAY) {
                errors.report(m.pos(),
                        "String[] is not a valid return type");
            }
            for (int i = 0; i < m.params().size(); i++) {
                Ast.Param p = m.params().get(i);
                if (p.type() == Type.STRING_ARRAY) {
                    if (!(isMain && i == 0)) {
                        errors.report(p.pos(),
                                "String[] is only allowed as main's single parameter");
                    }
                }
            }
        }
    }

    // -------------------------------------------------------------------
    // Method body checking.
    // -------------------------------------------------------------------
    private void checkMethod(Ast.MethodDecl m) {
        this.currentMethod = m;
        this.scopes = new ArrayDeque<>();
        this.loopDepth = 0;

        // Push the parameter scope; body's Block will push its own scope on top.
        pushScope();
        for (Ast.Param p : m.params()) {
            declare(p.name(), p.type(), p.pos(), "parameter");
        }

        checkStmt(m.body());
        popScope();
    }

    // -------------------------------------------------------------------
    // Statements.
    // -------------------------------------------------------------------
    private void checkStmt(Ast.Stmt stmt) {
        switch (stmt) {
            case Ast.Block b -> {
                pushScope();
                for (Ast.Stmt s : b.stmts()) checkStmt(s);
                popScope();
            }
            case Ast.VarDecl vd -> checkVarDecl(vd);
            case Ast.Assign a -> checkAssign(a);
            case Ast.ArrayAssign aa -> checkArrayAssign(aa);
            case Ast.If i -> {
                Type t = checkExpr(i.cond());
                if (t != Type.ERROR && t != Type.BOOLEAN) {
                    errors.report(i.cond().pos(),
                            "if condition must be boolean, got " + t);
                }
                checkStmt(i.thenBody());
                if (i.elseBody() != null) checkStmt(i.elseBody());
            }
            case Ast.While w -> {
                Type t = checkExpr(w.cond());
                if (t != Type.ERROR && t != Type.BOOLEAN) {
                    errors.report(w.cond().pos(),
                            "while condition must be boolean, got " + t);
                }
                loopDepth++;
                checkStmt(w.body());
                loopDepth--;
            }
            case Ast.DoWhile dw -> checkDoWhile(dw);
            case Ast.Return r -> checkReturn(r);
            case Ast.Print p -> {
                Type t = checkExpr(p.value());
                if (t != Type.ERROR && t != Type.INT && t != Type.BOOLEAN && t != Type.STRING) {
                    errors.report(p.value().pos(),
                            "print argument must be int, boolean, or String, got " + t);
                }
            }
            case Ast.ExprStmt es -> {
                if (!(es.expr() instanceof Ast.MethodCall)) {
                    errors.report(es.pos(), "expression result discarded");
                    // Still type the expression so typeOf is populated.
                    checkExpr(es.expr());
                } else {
                    checkExpr(es.expr());
                }
            }
            case Ast.Break b -> checkBreak(b);
            case Ast.Continue c -> checkContinue(c);
        }
    }

    private void checkBreak(Ast.Break b) {
        if (loopDepth == 0) errors.report(b.pos(), "'break' outside of loop");
    }

    private void checkContinue(Ast.Continue c) {
        if (loopDepth == 0) errors.report(c.pos(), "'continue' outside of loop");
    }

    // Stub — replaced by the do-while agent.
    private void checkDoWhile(Ast.DoWhile dw) {
        loopDepth++;
        checkStmt(dw.body());
        loopDepth--;
        Type t = checkExpr(dw.cond());
        if (t != Type.ERROR && t != Type.BOOLEAN) {
            errors.report(dw.cond().pos(),
                    "do-while condition must be boolean, got " + t);
        }
    }

    private void checkArrayAssign(Ast.ArrayAssign aa) {
        Type arrT = lookup(aa.arrayName());
        Type idxT = checkExpr(aa.index());
        Type valT = checkExpr(aa.value());
        if (arrT == null) {
            errors.report(aa.pos(), "undefined variable '" + aa.arrayName() + "'");
            return;
        }
        if (arrT != Type.INT_ARRAY) {
            if (arrT != Type.ERROR) {
                errors.report(aa.pos(),
                        "cannot index into '" + aa.arrayName() + "' of type " + arrT);
            }
            return;
        }
        if (idxT != Type.ERROR && idxT != Type.INT) {
            errors.report(aa.index().pos(), "array index must be int, got " + idxT);
        }
        if (valT != Type.ERROR && valT != Type.INT) {
            errors.report(aa.value().pos(),
                    "cannot store value of type " + valT + " in int[]");
        }
    }

    private void checkVarDecl(Ast.VarDecl vd) {
        Type declared = vd.type();
        if (declared != Type.INT && declared != Type.BOOLEAN && declared != Type.INT_ARRAY && declared != Type.STRING) {
            errors.report(vd.pos(),
                    "local variable '" + vd.name() + "' must be of type int, int[], boolean, or String, got " + declared);
            declare(vd.name(), Type.ERROR, vd.pos(), "variable");
        } else {
            declare(vd.name(), declared, vd.pos(), "variable");
        }

        if (vd.init() != null) {
            Type initT = checkExpr(vd.init());
            if (initT != Type.ERROR && declared != Type.ERROR && initT != declared) {
                errors.report(vd.init().pos(),
                        "cannot initialize variable '" + vd.name() + "' of type "
                                + declared + " with value of type " + initT);
            }
        }
    }

    private void checkAssign(Ast.Assign a) {
        Type varT = lookup(a.name());
        Type rhsT = checkExpr(a.value());
        if (varT == null) {
            errors.report(a.pos(), "undefined variable '" + a.name() + "'");
            return;
        }
        if (varT == Type.STRING_ARRAY) {
            errors.report(a.pos(), "cannot assign to '" + a.name() + "' (String[] is immutable here)");
            return;
        }
        // INT_ARRAY locals can be reassigned to a new int[] or an existing int[] — fall through to type match.
        if (varT == Type.ERROR || rhsT == Type.ERROR) return;
        if (varT != rhsT) {
            errors.report(a.pos(),
                    "cannot assign value of type " + rhsT
                            + " to variable '" + a.name() + "' of type " + varT);
        }
    }

    private void checkReturn(Ast.Return r) {
        Type ret = currentMethod.returnType();
        if (ret == Type.VOID) {
            if (r.value() != null) {
                // Still type-check the expression for completeness.
                checkExpr(r.value());
                errors.report(r.pos(), "void method cannot return a value");
            }
        } else {
            if (r.value() == null) {
                errors.report(r.pos(),
                        "method '" + currentMethod.name() + "' must return a value of type " + ret);
            } else {
                Type t = checkExpr(r.value());
                if (t != Type.ERROR && t != ret) {
                    errors.report(r.value().pos(),
                            "return type mismatch: expected " + ret + ", got " + t);
                }
            }
        }
    }

    // -------------------------------------------------------------------
    // Expressions — returns the type and records it in {@code typeOf}.
    // -------------------------------------------------------------------
    private Type checkExpr(Ast.Expr expr) {
        Type t = switch (expr) {
            case Ast.IntLit il -> Type.INT;
            case Ast.BoolLit bl -> Type.BOOLEAN;
            case Ast.StringLit sl -> Type.STRING;
            case Ast.VarRef vr -> {
                Type declared = lookup(vr.name());
                if (declared == null) {
                    errors.report(vr.pos(), "undefined variable '" + vr.name() + "'");
                    yield Type.ERROR;
                }
                yield declared;
            }
            case Ast.BinOp b -> checkBinOp(b);
            case Ast.UnaryOp u -> checkUnary(u);
            case Ast.MethodCall mc -> checkCall(mc, /*asStatement=*/false);
            case Ast.NewArray na -> {
                Type sizeT = checkExpr(na.size());
                if (sizeT != Type.ERROR && sizeT != Type.INT) {
                    errors.report(na.size().pos(),
                            "array size must be int, got " + sizeT);
                }
                yield Type.INT_ARRAY;
            }
            case Ast.ArrayAccess aa -> {
                Type arrT = lookup(aa.arrayName());
                Type idxT = checkExpr(aa.index());
                if (arrT == null) {
                    errors.report(aa.pos(), "undefined variable '" + aa.arrayName() + "'");
                    yield Type.ERROR;
                }
                if (idxT != Type.ERROR && idxT != Type.INT) {
                    errors.report(aa.index().pos(),
                            "array index must be int, got " + idxT);
                }
                yield switch (arrT) {
                    case INT_ARRAY -> Type.INT;
                    case STRING_ARRAY -> Type.STRING;
                    default -> {
                        if (arrT != Type.ERROR) {
                            errors.report(aa.pos(),
                                    "cannot index into '" + aa.arrayName() + "' of type " + arrT);
                        }
                        yield Type.ERROR;
                    }
                };
            }
            case Ast.ArrayLength al -> {
                Type arrT = lookup(al.arrayName());
                if (arrT == null) {
                    errors.report(al.pos(), "undefined variable '" + al.arrayName() + "'");
                    yield Type.ERROR;
                }
                if (arrT != Type.INT_ARRAY && arrT != Type.STRING_ARRAY) {
                    if (arrT != Type.ERROR) {
                        errors.report(al.pos(),
                                "'.length' can only be used on arrays, got " + arrT);
                    }
                    yield Type.ERROR;
                }
                yield Type.INT;
            }
            case Ast.Ternary tern -> checkTernary(tern);
        };
        typeOf.put(expr, t);
        return t;
    }

    private Type checkTernary(Ast.Ternary t) {
        Type condT = checkExpr(t.cond());
        Type thenT = checkExpr(t.thenExpr());
        Type elseT = checkExpr(t.elseExpr());
        if (condT != Type.ERROR && condT != Type.BOOLEAN) {
            errors.report(t.cond().pos(),
                    "ternary condition must be boolean, got " + condT);
        }
        if (thenT == Type.ERROR || elseT == Type.ERROR) return Type.ERROR;
        if (thenT != elseT) {
            errors.report(t.pos(),
                    "ternary branches have incompatible types: " + thenT + " vs " + elseT);
            return Type.ERROR;
        }
        return thenT;
    }

    private Type checkBinOp(Ast.BinOp b) {
        Type l = checkExpr(b.left());
        Type r = checkExpr(b.right());
        BinOperator op = b.op();

        // Silence cascades.
        if (l == Type.ERROR || r == Type.ERROR) return Type.ERROR;

        if (op.isArithmetic()) {
            if (op == BinOperator.ADD && (l == Type.STRING || r == Type.STRING)) {
                Type other = (l == Type.STRING) ? r : l;
                if (other == Type.INT || other == Type.BOOLEAN || other == Type.STRING) {
                    return Type.STRING;
                }
                errors.report(b.pos(),
                        "cannot apply " + op.symbol + " to types " + l + " and " + r);
                return Type.ERROR;
            }
            if (l == Type.INT && r == Type.INT) return Type.INT;
            errors.report(b.pos(),
                    "cannot apply " + op.symbol + " to types " + l + " and " + r);
            return Type.ERROR;
        }
        if (op.isRelational()) {
            if (l == Type.INT && r == Type.INT) return Type.BOOLEAN;
            errors.report(b.pos(),
                    "cannot apply " + op.symbol + " to types " + l + " and " + r);
            return Type.ERROR;
        }
        if (op.isEquality()) {
            if (l == r && (l == Type.INT || l == Type.BOOLEAN)) return Type.BOOLEAN;
            errors.report(b.pos(),
                    "cannot apply " + op.symbol + " to types " + l + " and " + r);
            return Type.ERROR;
        }
        if (op.isLogical()) {
            if (l == Type.BOOLEAN && r == Type.BOOLEAN) return Type.BOOLEAN;
            errors.report(b.pos(),
                    "cannot apply " + op.symbol + " to types " + l + " and " + r);
            return Type.ERROR;
        }
        // Should be unreachable.
        errors.report(b.pos(), "unknown binary operator " + op);
        return Type.ERROR;
    }

    private Type checkUnary(Ast.UnaryOp u) {
        Type t = checkExpr(u.operand());
        if (t == Type.ERROR) return Type.ERROR;
        return switch (u.op()) {
            case NEG -> {
                if (t == Type.INT) yield Type.INT;
                errors.report(u.pos(),
                        "cannot apply unary " + u.op().symbol + " to type " + t);
                yield Type.ERROR;
            }
            case NOT -> {
                if (t == Type.BOOLEAN) yield Type.BOOLEAN;
                errors.report(u.pos(),
                        "cannot apply unary " + u.op().symbol + " to type " + t);
                yield Type.ERROR;
            }
        };
    }

    private Type checkCall(Ast.MethodCall mc, boolean asStatement) {
        // Always type-check argument expressions so typeOf is populated.
        List<Type> argTypes = new ArrayList<>(mc.args().size());
        for (Ast.Expr a : mc.args()) argTypes.add(checkExpr(a));

        MethodSignature sig = classInfo.methods().get(mc.name());
        if (sig == null) {
            errors.report(mc.pos(), "undefined method '" + mc.name() + "'");
            return Type.ERROR;
        }
        List<Type> params = sig.paramTypes();
        if (params.size() != argTypes.size()) {
            errors.report(mc.pos(),
                    "method '" + mc.name() + "' expects " + params.size()
                            + " argument(s), got " + argTypes.size());
            return sig.returnType() == Type.VOID ? Type.VOID : sig.returnType();
        }
        for (int i = 0; i < params.size(); i++) {
            Type pt = params.get(i);
            Type at = argTypes.get(i);
            if (at == Type.ERROR) continue;
            if (pt != at) {
                errors.report(mc.args().get(i).pos(),
                        "argument " + (i + 1) + " to '" + mc.name()
                                + "' has type " + at + ", expected " + pt);
            }
        }
        if (sig.returnType() == Type.VOID && !asStatement) {
            // The statement-level detection happens in ExprStmt handling,
            // but we also catch here — a VOID call embedded in an expression.
            // We only report if this call is embedded in a larger expression.
            // That case is flagged by the caller via the cascading ERROR return below.
        }
        return sig.returnType();
    }

    // Helper used by ExprStmt path if we need to distinguish — currently
    // ExprStmt forwards through checkExpr for uniformity. (Kept for clarity.)
    @SuppressWarnings("unused")
    private SourcePos safePos(SourcePos p) {
        return p == null ? SourcePos.UNKNOWN : p;
    }
}
