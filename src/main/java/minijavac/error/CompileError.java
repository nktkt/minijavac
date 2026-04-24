package minijavac.error;

public class CompileError extends RuntimeException {
    private final SourcePos pos;
    private final String phase;
    private final String rawMessage;

    public CompileError(String phase, SourcePos pos, String message) {
        super("[" + phase + "] " + pos + ": " + message);
        this.phase = phase;
        this.pos = pos;
        this.rawMessage = message;
    }

    public SourcePos pos() { return pos; }
    public String phase() { return phase; }
    public String rawMessage() { return rawMessage; }
}
