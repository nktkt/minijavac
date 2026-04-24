package minijavac.error;

public record SourcePos(int line, int col) {
    public static final SourcePos UNKNOWN = new SourcePos(-1, -1);

    @Override
    public String toString() {
        if (line < 0) return "(?:?)";
        return line + ":" + col;
    }
}
