package app;

import model.InvalidInputException;

/**
 * Minimal JSON support for the HTTP API, written with String methods (charAt, indexOf,
 * substring) and plain arrays - no external libraries and no collections.
 * Reading supports one flat object whose values are strings, numbers, booleans, null
 * or arrays of those. Writing uses the small Obj builder.
 */
public final class Json {
    private Json() { }

    /** Escapes text as a JSON string literal including the quotes. */
    public static String str(String value) {
        if (value == null) return "null";
        StringBuilder result = new StringBuilder("\"");
        for (int i = 0; i < value.length(); i++) {
            char c = value.charAt(i);
            switch (c) {
                case '"': result.append("\\\""); break;
                case '\\': result.append("\\\\"); break;
                case '\n': result.append("\\n"); break;
                case '\r': result.append("\\r"); break;
                case '\t': result.append("\\t"); break;
                default:
                    if (c < 32) result.append(String.format("\\u%04x", (int) c));
                    else result.append(c);
            }
        }
        return result.append('"').toString();
    }

    /** Joins already-encoded JSON values into an array. */
    public static String array(String[] items) {
        StringBuilder result = new StringBuilder("[");
        for (int i = 0; i < items.length; i++) {
            if (i > 0) result.append(',');
            result.append(items[i]);
        }
        return result.append(']').toString();
    }

    /** Encodes a String[] as a JSON array of strings. */
    public static String stringArray(String[] values) {
        String[] encoded = new String[values.length];
        for (int i = 0; i < values.length; i++) encoded[i] = str(values[i]);
        return array(encoded);
    }

    // ----------------------------------------------------------------- writer

    /** Builds one JSON object field by field. */
    public static final class Obj {
        private final StringBuilder text = new StringBuilder("{");
        private boolean empty = true;

        private Obj key(String name) {
            if (!empty) text.append(',');
            empty = false;
            text.append(str(name)).append(':');
            return this;
        }

        public Obj put(String name, String value) { key(name).text.append(str(value)); return this; }

        public Obj put(String name, long value) { key(name).text.append(value); return this; }

        public Obj put(String name, double value) {
            key(name).text.append(String.format(java.util.Locale.ROOT, "%.2f", value));
            return this;
        }

        public Obj put(String name, boolean value) { key(name).text.append(value); return this; }

        /** Adds a value that is already valid JSON (object or array). */
        public Obj raw(String name, String json) { key(name).text.append(json); return this; }

        @Override
        public String toString() { return text.toString() + "}"; }
    }

    // ----------------------------------------------------------------- reader

    /** Parsed request body: parallel arrays of keys, scalar values and array values. */
    public static final class Body {
        private final String[] keys = new String[64];
        private final String[] values = new String[64];
        private final String[][] arrays = new String[64][];
        private int count;

        private void add(String key, String value, String[] array) throws InvalidInputException {
            if (count == keys.length) throw new InvalidInputException("Too many fields in the request.");
            keys[count] = key;
            values[count] = value;
            arrays[count] = array;
            count++;
        }

        private int index(String key) {
            for (int i = 0; i < count; i++) if (keys[i].equals(key)) return i;
            return -1;
        }

        /** Text value, or "" when missing or null. Numbers and booleans are returned as text. */
        public String get(String key) {
            int i = index(key);
            return i < 0 || values[i] == null ? "" : values[i];
        }

        public boolean has(String key) { return index(key) >= 0; }

        /** Whole-number value, or the default when missing or blank. */
        public int getInt(String key, int defaultValue) throws InvalidInputException {
            String value = get(key).trim();
            if (value.isEmpty()) return defaultValue;
            try {
                return (int) Double.parseDouble(value);
            } catch (NumberFormatException bad) {
                throw new InvalidInputException(key + " must be a number.");
            }
        }

        public boolean getBoolean(String key) { return get(key).trim().equalsIgnoreCase("true"); }

        /** Array value; a single string is split on new lines. Missing gives an empty array. */
        public String[] getArray(String key) {
            int i = index(key);
            if (i < 0) return new String[0];
            if (arrays[i] != null) return arrays[i];
            String value = values[i] == null ? "" : values[i].trim();
            return value.isEmpty() ? new String[0] : value.split("\\r?\\n");
        }
    }

    /** Parses a flat JSON object such as {"userId":"S001","count":5,"options":["a","b"]}. */
    public static Body parse(String text) throws InvalidInputException {
        Body body = new Body();
        if (text == null || text.trim().isEmpty()) return body;
        int[] pos = {0};
        skipSpace(text, pos);
        expect(text, pos, '{');
        skipSpace(text, pos);
        if (peek(text, pos) == '}') return body;
        while (true) {
            skipSpace(text, pos);
            String key = readString(text, pos);
            skipSpace(text, pos);
            expect(text, pos, ':');
            skipSpace(text, pos);
            if (peek(text, pos) == '[') {
                body.add(key, null, readArray(text, pos));
            } else {
                body.add(key, readScalar(text, pos), null);
            }
            skipSpace(text, pos);
            char next = peek(text, pos);
            pos[0]++;
            if (next == '}') return body;
            if (next != ',') throw new InvalidInputException("Request body is not valid JSON.");
        }
    }

    private static String[] readArray(String text, int[] pos) throws InvalidInputException {
        expect(text, pos, '[');
        String[] items = new String[16];
        int count = 0;
        skipSpace(text, pos);
        if (peek(text, pos) == ']') {
            pos[0]++;
            return new String[0];
        }
        while (true) {
            skipSpace(text, pos);
            if (count == items.length) throw new InvalidInputException("Arrays may hold at most 16 items.");
            items[count++] = readScalar(text, pos);
            skipSpace(text, pos);
            char next = peek(text, pos);
            pos[0]++;
            if (next == ']') break;
            if (next != ',') throw new InvalidInputException("Request body is not valid JSON.");
        }
        String[] result = new String[count];
        for (int i = 0; i < count; i++) result[i] = items[i];
        return result;
    }

    private static String readScalar(String text, int[] pos) throws InvalidInputException {
        char c = peek(text, pos);
        if (c == '"') return readString(text, pos);
        if (c == '{' || c == '[') throw new InvalidInputException("Nested objects are not supported in this request.");
        int start = pos[0];
        while (pos[0] < text.length() && ",}] \t\r\n".indexOf(text.charAt(pos[0])) < 0) pos[0]++;
        String word = text.substring(start, pos[0]);
        if (word.isEmpty()) throw new InvalidInputException("Request body is not valid JSON.");
        return word.equals("null") ? null : word;
    }

    private static String readString(String text, int[] pos) throws InvalidInputException {
        expect(text, pos, '"');
        StringBuilder value = new StringBuilder();
        while (pos[0] < text.length()) {
            char c = text.charAt(pos[0]++);
            if (c == '"') return value.toString();
            if (c != '\\') {
                value.append(c);
                continue;
            }
            if (pos[0] >= text.length()) break;
            char code = text.charAt(pos[0]++);
            if (code == 'n') value.append('\n');
            else if (code == 'r') value.append('\r');
            else if (code == 't') value.append('\t');
            else if (code == 'b') value.append('\b');
            else if (code == 'f') value.append('\f');
            else if (code == 'u') {
                if (pos[0] + 4 > text.length()) break;
                try {
                    value.append((char) Integer.parseInt(text.substring(pos[0], pos[0] + 4), 16));
                } catch (NumberFormatException bad) {
                    throw new InvalidInputException("Request body has an invalid \\u escape.");
                }
                pos[0] += 4;
            } else value.append(code);
        }
        throw new InvalidInputException("Request body has an unfinished string.");
    }

    private static void skipSpace(String text, int[] pos) {
        while (pos[0] < text.length() && Character.isWhitespace(text.charAt(pos[0]))) pos[0]++;
    }

    private static char peek(String text, int[] pos) {
        return pos[0] < text.length() ? text.charAt(pos[0]) : '\0';
    }

    private static void expect(String text, int[] pos, char wanted) throws InvalidInputException {
        if (peek(text, pos) != wanted) throw new InvalidInputException("Request body is not valid JSON.");
        pos[0]++;
    }
}
