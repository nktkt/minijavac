package minijavac.error;

import java.util.ArrayList;
import java.util.List;

public class ErrorReporter {
    private final List<CompileError> errors = new ArrayList<>();
    private final String phase;

    public ErrorReporter(String phase) {
        this.phase = phase;
    }

    public void report(SourcePos pos, String message) {
        errors.add(new CompileError(phase, pos, message));
    }

    public void report(CompileError err) {
        errors.add(err);
    }

    public boolean hasErrors() { return !errors.isEmpty(); }
    public List<CompileError> errors() { return List.copyOf(errors); }

    public void throwIfAny() {
        if (hasErrors()) {
            throw new MultiCompileError(List.copyOf(errors));
        }
    }

    public static final class MultiCompileError extends RuntimeException {
        private final List<CompileError> errors;

        public MultiCompileError(List<CompileError> errors) {
            super(buildSummary(errors));
            this.errors = errors;
        }

        public List<CompileError> errors() { return errors; }

        private static String buildSummary(List<CompileError> errors) {
            StringBuilder sb = new StringBuilder();
            for (CompileError e : errors) {
                if (sb.length() > 0) sb.append('\n');
                sb.append(e.getMessage());
            }
            return sb.toString();
        }
    }
}
