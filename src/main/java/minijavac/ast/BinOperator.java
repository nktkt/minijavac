package minijavac.ast;

public enum BinOperator {
    ADD("+"), SUB("-"), MUL("*"), DIV("/"), MOD("%"),
    EQ("=="), NEQ("!="),
    LT("<"), LE("<="), GT(">"), GE(">="),
    AND("&&"), OR("||");

    public final String symbol;
    BinOperator(String s) { this.symbol = s; }

    public boolean isArithmetic() {
        return this == ADD || this == SUB || this == MUL || this == DIV || this == MOD;
    }

    public boolean isRelational() {
        return this == LT || this == LE || this == GT || this == GE;
    }

    public boolean isEquality() {
        return this == EQ || this == NEQ;
    }

    public boolean isLogical() {
        return this == AND || this == OR;
    }
}
