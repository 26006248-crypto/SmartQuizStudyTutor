package storage;

/**
 * Converts between a row of fields and one line of a .txt data file.
 * Fields are separated by '|'. Inside a field, '\' is written as "\\", '|' as "\p",
 * a new line as "\n" and a carriage return as "\r", so any text can be stored safely.
 */
public final class TextCodec {
    public static final char SEPARATOR = '|';

    private TextCodec() { }

    /** Joins the fields into one escaped line. */
    public static String encode(String[] fields) {
        StringBuilder line = new StringBuilder();
        for (int i = 0; i < fields.length; i++) {
            if (i > 0) line.append(SEPARATOR);
            line.append(escape(fields[i] == null ? "" : fields[i]));
        }
        return line.toString();
    }

    /** Splits an escaped line back into its fields. */
    public static String[] decode(String line) {
        int fieldCount = 1;
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == '\\') i++;
            else if (c == SEPARATOR) fieldCount++;
        }
        String[] fields = new String[fieldCount];
        int next = 0;
        StringBuilder current = new StringBuilder();
        for (int i = 0; i < line.length(); i++) {
            char c = line.charAt(i);
            if (c == SEPARATOR) {
                fields[next++] = current.toString();
                current.setLength(0);
            } else if (c == '\\' && i + 1 < line.length()) {
                char code = line.charAt(++i);
                if (code == 'p') current.append('|');
                else if (code == 'n') current.append('\n');
                else if (code == 'r') current.append('\r');
                else current.append(code);
            } else {
                current.append(c);
            }
        }
        fields[next] = current.toString();
        return fields;
    }

    private static String escape(String value) {
        StringBuilder result = new StringBuilder();
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '\\': result.append("\\\\"); break;
                case '|': result.append("\\p"); break;
                case '\n': result.append("\\n"); break;
                case '\r': result.append("\\r"); break;
                default: result.append(c);
            }
        }
        return result.toString();
    }
}
