package minijavac.error;

public final class ErrorFormatter {
    private ErrorFormatter() {}

    public static String format(String sourceName, String source, String phase, SourcePos pos, String message) {
        StringBuilder sb = new StringBuilder();
        String location;
        if (pos == null || pos.line() < 0) {
            location = (sourceName != null ? sourceName : "<unknown>") + ":?:?";
        } else {
            location = (sourceName != null ? sourceName : "<unknown>") + ":" + pos.line() + ":" + pos.col();
        }
        sb.append("error[").append(phase).append("] ").append(location).append(": ").append(message);

        if (source == null || pos == null || pos.line() < 0) {
            return sb.toString();
        }

        String line = getLine(source, pos.line());
        if (line == null) {
            return sb.toString();
        }

        String rendered = line.replace('\t', ' ');
        String lineNumStr = Integer.toString(pos.line());
        int gutter = lineNumStr.length();
        String padSpaces = repeat(' ', gutter);

        sb.append('\n').append(padSpaces).append(" |");
        sb.append('\n').append(lineNumStr).append(" | ").append(rendered);
        int col = pos.col();
        if (col < 1) col = 1;
        sb.append('\n').append(padSpaces).append(" | ").append(repeat(' ', col - 1)).append('^');

        return sb.toString();
    }

    private static String getLine(String source, int line) {
        if (line < 1) return null;
        int current = 1;
        int start = 0;
        int len = source.length();
        for (int i = 0; i < len; i++) {
            if (current == line) {
                int end = i;
                while (end < len && source.charAt(end) != '\n' && source.charAt(end) != '\r') {
                    end++;
                }
                return source.substring(start, end);
            }
            char c = source.charAt(i);
            if (c == '\r') {
                if (i + 1 < len && source.charAt(i + 1) == '\n') i++;
                current++;
                start = i + 1;
            } else if (c == '\n') {
                current++;
                start = i + 1;
            }
        }
        if (current == line) {
            return source.substring(start);
        }
        return null;
    }

    private static String repeat(char c, int n) {
        if (n <= 0) return "";
        char[] chars = new char[n];
        java.util.Arrays.fill(chars, c);
        return new String(chars);
    }
}
