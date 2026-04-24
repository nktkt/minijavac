package minijavac.ast;

public enum UnaryOperator {
    NEG("-"),   // -expr  (int only)
    NOT("!");   // !expr  (boolean only)

    public final String symbol;
    UnaryOperator(String s) { this.symbol = s; }
}
