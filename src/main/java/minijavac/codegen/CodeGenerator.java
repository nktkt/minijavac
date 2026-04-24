package minijavac.codegen;

import minijavac.ast.Ast;
import minijavac.ast.BinOperator;
import minijavac.ast.Type;
import minijavac.ast.UnaryOperator;
import minijavac.semantic.MethodSignature;
import minijavac.semantic.SemanticResult;

import org.objectweb.asm.ClassWriter;
import org.objectweb.asm.Label;
import org.objectweb.asm.MethodVisitor;

import java.util.ArrayDeque;
import java.util.Deque;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.objectweb.asm.Opcodes.*;

/**
 * Code generator for MiniJava -> JVM .class bytes.
 *
 * Produces a single public class with a no-arg constructor and one JVM method
 * per MethodDecl. Relies on SemanticResult for expression types and method
 * signatures. Uses ASM's COMPUTE_FRAMES | COMPUTE_MAXS so stack map frames and
 * max stack/locals are computed automatically.
 */
public final class CodeGenerator {

    private final Ast.Program program;
    private final SemanticResult sem;
    private final String className;

    // Per-method state (reset for each method we emit).
    // slotStack/typeStack are parallel scope stacks: slotStack.peek() is the innermost
    // scope's name→slot map; typeStack.peek() is the matching name→type map.
    // Lookups walk from innermost outward so shadowed outer names remain reachable
    // after the inner scope pops.
    private MethodVisitor mv;
    private Deque<Map<String, Integer>> slotStack;
    private Deque<Map<String, Type>> typeStack;
    private int nextSlot;

    private record LoopLabels(Label breakLbl, Label continueLbl) {}
    private Deque<LoopLabels> loopLabelStack;

    public CodeGenerator(Ast.Program program, SemanticResult sem) {
        this.program = program;
        this.sem = sem;
        this.className = program.cls().name();
    }

    public String className() {
        return className;
    }

    public byte[] generate() {
        ClassWriter cw = new ClassWriter(ClassWriter.COMPUTE_FRAMES | ClassWriter.COMPUTE_MAXS);
        cw.visit(V21, ACC_PUBLIC | ACC_SUPER, className, null, "java/lang/Object", null);

        // Default no-arg constructor.
        MethodVisitor init = cw.visitMethod(ACC_PUBLIC, "<init>", "()V", null, null);
        init.visitCode();
        init.visitVarInsn(ALOAD, 0);
        init.visitMethodInsn(INVOKESPECIAL, "java/lang/Object", "<init>", "()V", false);
        init.visitInsn(RETURN);
        init.visitMaxs(0, 0);
        init.visitEnd();

        // User methods.
        for (Ast.MethodDecl m : program.cls().methods()) {
            emitMethod(cw, m);
        }

        cw.visitEnd();
        return cw.toByteArray();
    }

    // -------------------- method --------------------

    private void emitMethod(ClassWriter cw, Ast.MethodDecl m) {
        MethodSignature sig = sem.classInfo().methods().get(m.name());
        int access = ACC_PUBLIC;
        if (m.isStatic()) access |= ACC_STATIC;

        this.mv = cw.visitMethod(access, m.name(), sig.jvmDescriptor(), null, null);
        this.slotStack = new ArrayDeque<>();
        this.typeStack = new ArrayDeque<>();
        this.loopLabelStack = new ArrayDeque<>();
        this.nextSlot = 0;

        // Outermost scope holds the parameters. The method body Block pushes
        // its own scope on top.
        pushScope();
        for (Ast.Param p : m.params()) {
            addLocal(p.name(), p.type());
        }

        mv.visitCode();
        emitStmt(m.body());
        popScope();

        // Defensive trailing return to keep the verifier happy if control
        // could fall off the end.
        emitTrailingReturn(m.returnType());

        mv.visitMaxs(0, 0);
        mv.visitEnd();

        this.mv = null;
        this.slotStack = null;
        this.typeStack = null;
        this.loopLabelStack = null;
    }

    private void pushScope() {
        slotStack.push(new HashMap<>());
        typeStack.push(new HashMap<>());
    }

    private void popScope() {
        slotStack.pop();
        typeStack.pop();
    }

    private void addLocal(String name, Type t) {
        slotStack.peek().put(name, nextSlot);
        typeStack.peek().put(name, t);
        nextSlot += slotSize(t);
    }

    private int slotOf(String name) {
        for (Map<String, Integer> s : slotStack) {
            Integer v = s.get(name);
            if (v != null) return v;
        }
        throw new IllegalStateException("no slot for local '" + name + "'");
    }

    private Type typeOf(String name) {
        for (Map<String, Type> s : typeStack) {
            Type t = s.get(name);
            if (t != null) return t;
        }
        return null;
    }

    private static int slotSize(Type t) {
        // No long/double in MiniJava; every local (including String[]) takes 1 slot.
        return 1;
    }

    private void emitTrailingReturn(Type returnType) {
        switch (returnType) {
            case VOID -> mv.visitInsn(RETURN);
            case INT, BOOLEAN -> {
                mv.visitInsn(ICONST_0);
                mv.visitInsn(IRETURN);
            }
            default -> mv.visitInsn(RETURN);
        }
    }

    // -------------------- statements --------------------

    private void emitStmt(Ast.Stmt s) {
        switch (s) {
            case Ast.Block b -> {
                pushScope();
                for (Ast.Stmt x : b.stmts()) emitStmt(x);
                popScope();
            }
            case Ast.VarDecl v -> emitVarDecl(v);
            case Ast.Assign a -> {
                emitExpr(a.value());
                mv.visitVarInsn(storeOpcode(typeOf(a.name())), slotOf(a.name()));
            }
            case Ast.ArrayAssign aa -> emitArrayAssign(aa);
            case Ast.If ifs -> emitIf(ifs);
            case Ast.While w -> emitWhile(w);
            case Ast.DoWhile dw -> emitDoWhile(dw);
            case Ast.Return r -> {
                if (r.value() == null) {
                    mv.visitInsn(RETURN);
                } else {
                    emitExpr(r.value());
                    mv.visitInsn(IRETURN);
                }
            }
            case Ast.Print p -> emitPrint(p);
            case Ast.ExprStmt es -> emitExprStmt(es);
            case Ast.Break b -> emitBreak(b);
            case Ast.Continue c -> emitContinue(c);
        }
    }

    private void emitDoWhile(Ast.DoWhile dw) {
        Label lStart = new Label();
        Label lCond  = new Label();
        Label lEnd   = new Label();
        loopLabelStack.push(new LoopLabels(lEnd, lCond));  // break → lEnd, continue → lCond
        mv.visitLabel(lStart);
        emitStmt(dw.body());
        mv.visitLabel(lCond);
        emitExpr(dw.cond());
        mv.visitJumpInsn(IFNE, lStart);
        mv.visitLabel(lEnd);
        loopLabelStack.pop();
    }

    private void emitBreak(Ast.Break b) {
        if (loopLabelStack.isEmpty()) return;  // TypeChecker already reported; emit nothing
        mv.visitJumpInsn(GOTO, loopLabelStack.peek().breakLbl());
    }

    private void emitContinue(Ast.Continue c) {
        if (loopLabelStack.isEmpty()) return;  // TypeChecker already reported; emit nothing
        mv.visitJumpInsn(GOTO, loopLabelStack.peek().continueLbl());
    }

    private void emitArrayAssign(Ast.ArrayAssign aa) {
        mv.visitVarInsn(ALOAD, slotOf(aa.arrayName()));
        emitExpr(aa.index());
        emitExpr(aa.value());
        mv.visitInsn(IASTORE);
    }

    private static int loadOpcode(Type t) {
        return (t != null && t.isReference()) ? ALOAD : ILOAD;
    }

    private static int storeOpcode(Type t) {
        return (t != null && t.isReference()) ? ASTORE : ISTORE;
    }

    private void emitVarDecl(Ast.VarDecl v) {
        addLocal(v.name(), v.type());
        if (v.init() != null) {
            emitExpr(v.init());
            mv.visitVarInsn(storeOpcode(v.type()), slotOf(v.name()));
        }
    }

    private void emitIf(Ast.If ifs) {
        emitExpr(ifs.cond());
        Label lElse = new Label();
        Label lEnd = new Label();
        if (ifs.elseBody() == null) {
            mv.visitJumpInsn(IFEQ, lEnd);
            emitStmt(ifs.thenBody());
            mv.visitLabel(lEnd);
        } else {
            mv.visitJumpInsn(IFEQ, lElse);
            emitStmt(ifs.thenBody());
            mv.visitJumpInsn(GOTO, lEnd);
            mv.visitLabel(lElse);
            emitStmt(ifs.elseBody());
            mv.visitLabel(lEnd);
        }
    }

    private void emitWhile(Ast.While w) {
        Label lStart = new Label();
        Label lEnd = new Label();
        mv.visitLabel(lStart);
        emitExpr(w.cond());
        mv.visitJumpInsn(IFEQ, lEnd);
        loopLabelStack.push(new LoopLabels(lEnd, lStart));
        emitStmt(w.body());
        loopLabelStack.pop();
        mv.visitJumpInsn(GOTO, lStart);
        mv.visitLabel(lEnd);
    }

    private void emitPrint(Ast.Print p) {
        mv.visitFieldInsn(GETSTATIC, "java/lang/System", "out", "Ljava/io/PrintStream;");
        emitExpr(p.value());
        Type t = sem.typeOf().get(p.value());
        String desc = switch (t) {
            case BOOLEAN -> "(Z)V";
            case STRING -> "(Ljava/lang/String;)V";
            default -> "(I)V";
        };
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/io/PrintStream", "println", desc, false);
    }

    private void emitExprStmt(Ast.ExprStmt es) {
        emitExpr(es.expr());
        // If the expression produced a value on the stack (non-void call used
        // as a statement), discard it.
        if (es.expr() instanceof Ast.MethodCall) {
            Type rt = sem.typeOf().get(es.expr());
            if (rt != null && rt != Type.VOID) {
                mv.visitInsn(POP);
            }
        }
    }

    // -------------------- expressions --------------------

    private void emitExpr(Ast.Expr e) {
        switch (e) {
            case Ast.IntLit i -> emitIntConst(i.value());
            case Ast.BoolLit b -> mv.visitInsn(b.value() ? ICONST_1 : ICONST_0);
            case Ast.StringLit s -> mv.visitLdcInsn(s.value());
            case Ast.VarRef v -> mv.visitVarInsn(loadOpcode(typeOf(v.name())), slotOf(v.name()));
            case Ast.UnaryOp u -> emitUnary(u);
            case Ast.BinOp b -> emitBinOp(b);
            case Ast.MethodCall c -> emitCall(c);
            case Ast.NewArray na -> {
                emitExpr(na.size());
                // T_INT = 10 (java/lang/reflect Array type codes)
                mv.visitIntInsn(NEWARRAY, T_INT);
            }
            case Ast.ArrayAccess aa -> {
                mv.visitVarInsn(ALOAD, slotOf(aa.arrayName()));
                emitExpr(aa.index());
                // For INT_ARRAY → IALOAD, for STRING_ARRAY → AALOAD (reading args[i] gives String)
                mv.visitInsn(typeOf(aa.arrayName()) == Type.STRING_ARRAY ? AALOAD : IALOAD);
            }
            case Ast.ArrayLength al -> {
                mv.visitVarInsn(ALOAD, slotOf(al.arrayName()));
                mv.visitInsn(ARRAYLENGTH);
            }
            case Ast.Ternary tern -> emitTernary(tern);
        }
    }

    private void emitTernary(Ast.Ternary t) {
        Label lElse = new Label();
        Label lEnd = new Label();
        emitExpr(t.cond());
        mv.visitJumpInsn(IFEQ, lElse);
        emitExpr(t.thenExpr());
        mv.visitJumpInsn(GOTO, lEnd);
        mv.visitLabel(lElse);
        emitExpr(t.elseExpr());
        mv.visitLabel(lEnd);
    }

    private void emitIntConst(int v) {
        if (v == -1) {
            mv.visitInsn(ICONST_M1);
        } else if (v >= 0 && v <= 5) {
            mv.visitInsn(ICONST_0 + v);
        } else if (v >= Byte.MIN_VALUE && v <= Byte.MAX_VALUE) {
            mv.visitIntInsn(BIPUSH, v);
        } else if (v >= Short.MIN_VALUE && v <= Short.MAX_VALUE) {
            mv.visitIntInsn(SIPUSH, v);
        } else {
            mv.visitLdcInsn(Integer.valueOf(v));
        }
    }

    private void emitUnary(Ast.UnaryOp u) {
        emitExpr(u.operand());
        switch (u.op()) {
            case NEG -> mv.visitInsn(INEG);
            case NOT -> {
                mv.visitInsn(ICONST_1);
                mv.visitInsn(IXOR);
            }
        }
    }

    private void emitBinOp(Ast.BinOp b) {
        BinOperator op = b.op();
        if (op.isArithmetic()) {
            if (op == BinOperator.ADD && sem.typeOf().get(b) == Type.STRING) {
                emitStringConcat(b);
                return;
            }
            emitExpr(b.left());
            emitExpr(b.right());
            mv.visitInsn(switch (op) {
                case ADD -> IADD;
                case SUB -> ISUB;
                case MUL -> IMUL;
                case DIV -> IDIV;
                case MOD -> IREM;
                default -> throw new IllegalStateException();
            });
        } else if (op.isRelational() || op.isEquality()) {
            emitExpr(b.left());
            emitExpr(b.right());
            int cmp = switch (op) {
                case LT -> IF_ICMPLT;
                case LE -> IF_ICMPLE;
                case GT -> IF_ICMPGT;
                case GE -> IF_ICMPGE;
                case EQ -> IF_ICMPEQ;
                case NEQ -> IF_ICMPNE;
                default -> throw new IllegalStateException();
            };
            Label lTrue = new Label();
            Label lEnd = new Label();
            mv.visitJumpInsn(cmp, lTrue);
            mv.visitInsn(ICONST_0);
            mv.visitJumpInsn(GOTO, lEnd);
            mv.visitLabel(lTrue);
            mv.visitInsn(ICONST_1);
            mv.visitLabel(lEnd);
        } else if (op == BinOperator.AND) {
            Label lFalse = new Label();
            Label lEnd = new Label();
            emitExpr(b.left());
            mv.visitJumpInsn(IFEQ, lFalse);
            emitExpr(b.right());
            mv.visitJumpInsn(IFEQ, lFalse);
            mv.visitInsn(ICONST_1);
            mv.visitJumpInsn(GOTO, lEnd);
            mv.visitLabel(lFalse);
            mv.visitInsn(ICONST_0);
            mv.visitLabel(lEnd);
        } else if (op == BinOperator.OR) {
            Label lTrue = new Label();
            Label lEnd = new Label();
            emitExpr(b.left());
            mv.visitJumpInsn(IFNE, lTrue);
            emitExpr(b.right());
            mv.visitJumpInsn(IFNE, lTrue);
            mv.visitInsn(ICONST_0);
            mv.visitJumpInsn(GOTO, lEnd);
            mv.visitLabel(lTrue);
            mv.visitInsn(ICONST_1);
            mv.visitLabel(lEnd);
        } else {
            throw new IllegalStateException("unknown binary operator: " + op);
        }
    }

    private void emitStringConcat(Ast.BinOp b) {
        mv.visitTypeInsn(NEW, "java/lang/StringBuilder");
        mv.visitInsn(DUP);
        mv.visitMethodInsn(INVOKESPECIAL, "java/lang/StringBuilder", "<init>", "()V", false);
        Type leftType = sem.typeOf().get(b.left());
        emitExpr(b.left());
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "append", appendDesc(leftType), false);
        Type rightType = sem.typeOf().get(b.right());
        emitExpr(b.right());
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "append", appendDesc(rightType), false);
        mv.visitMethodInsn(INVOKEVIRTUAL, "java/lang/StringBuilder", "toString", "()Ljava/lang/String;", false);
    }

    private static String appendDesc(Type t) {
        return switch (t) {
            case INT -> "(I)Ljava/lang/StringBuilder;";
            case BOOLEAN -> "(Z)Ljava/lang/StringBuilder;";
            case STRING -> "(Ljava/lang/String;)Ljava/lang/StringBuilder;";
            default -> throw new IllegalStateException("unexpected operand type for string concat: " + t);
        };
    }

    private void emitCall(Ast.MethodCall c) {
        List<Ast.Expr> args = c.args();
        for (Ast.Expr a : args) emitExpr(a);
        MethodSignature sig = sem.classInfo().methods().get(c.name());
        mv.visitMethodInsn(INVOKESTATIC, className, c.name(), sig.jvmDescriptor(), false);
    }
}
