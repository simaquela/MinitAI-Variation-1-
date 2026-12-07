package minitai.service;

/**
 * Minimal JSON value model + recursive-descent parser and serializer
 * built ONLY on String, StringBuilder and plain arrays.
 * No java.util collections are used anywhere.
 */
public final class Json {

    // ---- Value types ----
    public static final int OBJECT = 0;
    public static final int ARRAY = 1;
    public static final int STRING = 2;
    public static final int NUMBER = 3;
    public static final int BOOL = 4;
    public static final int NULL = 5;

    private final int type;

    // Object fields (parallel arrays)
    private String[] keys;
    private Json[] values;
    private int entryCount;

    // Array fields
    private Json[] items;
    private int itemCount;

    // Scalar text (STRING / NUMBER / BOOL / NULL)
    private final String text;

    private Json(int type, String[] keys, Json[] values, int entryCount,
                 Json[] items, int itemCount, String text) {
        this.type = type;
        this.keys = keys;
        this.values = values;
        this.entryCount = entryCount;
        this.items = items;
        this.itemCount = itemCount;
        this.text = text;
    }

    public static Json newObject() { return new Json(OBJECT, new String[8], new Json[8], 0, null, 0, null); }
    public static Json newArray() { return new Json(ARRAY, null, null, 0, new Json[8], 0, null); }
    public static Json ofString(String s) { return new Json(STRING, null, null, 0, null, 0, s); }
    public static Json ofNumber(String s) { return new Json(NUMBER, null, null, 0, null, 0, s); }
    public static Json ofBool(boolean b) { return new Json(BOOL, null, null, 0, null, 0, b ? "true" : "false"); }
    public static Json ofNull() { return new Json(NULL, null, null, 0, null, 0, "null"); }

    public int getType() { return type; }
    public boolean isObject() { return type == OBJECT; }
    public boolean isArray() { return type == ARRAY; }
    public boolean isString() { return type == STRING; }

    /** Raw scalar text; returns null for objects/arrays. */
    public String getText() { return text; }

    /** Convenience: scalar value as a Java String. */
    public String asString() { return type == NULL ? null : text; }

    /** Convenience: scalar value as int (0 when missing/invalid). */
    public int asInt() {
        if (text == null) return 0;
        try {
            return (int) Double.parseDouble(text.trim());
        } catch (NumberFormatException e) {
            return 0;
        }
    }

    // ---- Object operations (manual array growth) ----

    public Json put(String key, Json value) {
        if (type != OBJECT) throw new IllegalStateException("Not an object");
        for (int i = 0; i < entryCount; i++) {
            if (keys[i].equals(key)) {
                values[i] = value;
                return this;
            }
        }
        if (entryCount == keys.length) {
            String[] nk = new String[keys.length * 2];
            Json[] nv = new Json[keys.length * 2];
            for (int i = 0; i < entryCount; i++) { nk[i] = keys[i]; nv[i] = values[i]; }
            keys = nk;
            values = nv;
        }
        keys[entryCount] = key;
        values[entryCount] = value;
        entryCount++;
        return this;
    }

    public Json put(String key, String value) {
        return put(key, value == null ? ofNull() : ofString(value));
    }

    public Json put(String key, int value) { return put(key, ofNumber(String.valueOf(value))); }

    public Json get(String key) {
        if (type != OBJECT) return null;
        for (int i = 0; i < entryCount; i++) {
            if (keys[i].equals(key)) return values[i];
        }
        return null;
    }

    public String getString(String key) {
        Json v = get(key);
        return v == null ? null : v.asString();
    }

    public int getInt(String key) {
        Json v = get(key);
        return v == null ? 0 : v.asInt();
    }

    public int getEntryCount() { return type == OBJECT ? entryCount : 0; }
    public String getKeyAt(int i) { return keys[i]; }
    public Json getValueAt(int i) { return values[i]; }

    // ---- Array operations (manual array growth) ----

    public Json add(Json item) {
        if (type != ARRAY) throw new IllegalStateException("Not an array");
        if (itemCount == items.length) {
            // Grow in place: callers keep the same Json reference, so the old
            // copy-into-new-object approach silently dropped the first item
            // added after growth and left a null hole for serialize().
            Json[] bigger = new Json[items.length * 2];
            for (int i = 0; i < itemCount; i++) bigger[i] = items[i];
            items = bigger;
        }
        items[itemCount] = item;
        itemCount++;
        return this;
    }

    public int length() { return type == ARRAY ? itemCount : 0; }
    public Json get(int index) { return items[index]; }

    // ---- Serialization ----

    public String serialize() {
        StringBuilder sb = new StringBuilder();
        write(sb);
        return sb.toString();
    }

    private void write(StringBuilder sb) {
        if (type == OBJECT) {
            sb.append('{');
            for (int i = 0; i < entryCount; i++) {
                if (i > 0) sb.append(',');
                writeString(sb, keys[i]);
                sb.append(':');
                values[i].write(sb);
            }
            sb.append('}');
        } else if (type == ARRAY) {
            sb.append('[');
            for (int i = 0; i < itemCount; i++) {
                if (i > 0) sb.append(',');
                items[i].write(sb);
            }
            sb.append(']');
        } else if (type == STRING) {
            if (text == null) sb.append("null");
            else writeString(sb, text);
        } else {
            sb.append(text);
        }
    }

    private static void writeString(StringBuilder sb, String s) {
        sb.append('"');
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '"') sb.append("\\\"");
            else if (c == '\\') sb.append("\\\\");
            else if (c == '\n') sb.append("\\n");
            else if (c == '\r') sb.append("\\r");
            else if (c == '\t') sb.append("\\t");
            else if (c < 0x20) {
                String hex = Integer.toHexString(c);
                sb.append("\\u").append("0000", 0, 4 - hex.length()).append(hex);
            }
            else sb.append(c);
        }
        sb.append('"');
    }

    // ---- Parsing ----

    private static final class Parser {
        private final String src;
        private int pos;

        Parser(String src) { this.src = src; }

        private void skipWhitespace() {
            while (pos < src.length()) {
                char c = src.charAt(pos);
                if (c == ' ' || c == '\n' || c == '\r' || c == '\t') pos++;
                else break;
            }
        }

        private char peek() { return pos < src.length() ? src.charAt(pos) : '\0'; }

        private boolean take(char c) {
            if (pos == src.length() || peek() != c) return false;
            pos++;
            return true;
        }

        private void expect(char c) {
            if (!take(c)) throw new IllegalArgumentException("Expected " + c);
        }

        private void literal(String value) {
            if (!src.startsWith(value, pos)) throw new IllegalArgumentException("Invalid JSON literal");
            pos += value.length();
        }

        Json parseValue(int depth) {
            if (depth > 64) throw new IllegalArgumentException("JSON nested too deeply");
            skipWhitespace();
            char c = peek();
            if (c == '{') return parseObject(depth);
            if (c == '[') return parseArray(depth);
            if (c == '"') return ofString(parseString());
            if (c == 't') { literal("true"); return ofBool(true); }
            if (c == 'f') { literal("false"); return ofBool(false); }
            if (c == 'n') { literal("null"); return ofNull(); }
            return parseNumber();
        }

        private Json parseObject(int depth) {
            Json obj = newObject();
            expect('{');
            skipWhitespace();
            if (take('}')) return obj;
            do {
                skipWhitespace();
                String key = parseString();
                skipWhitespace();
                expect(':');
                obj.put(key, parseValue(depth + 1));
                skipWhitespace();
            } while (take(','));
            expect('}');
            return obj;
        }

        private Json parseArray(int depth) {
            Json arr = newArray();
            expect('[');
            skipWhitespace();
            if (take(']')) return arr;
            do {
                arr.add(parseValue(depth + 1));
                skipWhitespace();
            } while (take(','));
            expect(']');
            return arr;
        }

        private String parseString() {
            StringBuilder sb = new StringBuilder();
            expect('"');
            while (pos < src.length()) {
                char c = src.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c < 0x20) throw new IllegalArgumentException("Unescaped control character");
                if (c != '\\') {
                    sb.append(c);
                    continue;
                }
                if (pos == src.length()) break;
                switch (src.charAt(pos++)) {
                    case '"': sb.append('"'); break;
                    case '\\': sb.append('\\'); break;
                    case '/': sb.append('/'); break;
                    case 'b': sb.append('\b'); break;
                    case 'f': sb.append('\f'); break;
                    case 'n': sb.append('\n'); break;
                    case 'r': sb.append('\r'); break;
                    case 't': sb.append('\t'); break;
                    case 'u':
                        if (pos + 4 > src.length()) throw new IllegalArgumentException("Incomplete Unicode escape");
                        int code = 0;
                        for (int i = 0; i < 4; i++) {
                            char digit = src.charAt(pos++);
                            int value = "0123456789abcdef".indexOf(Character.toLowerCase(digit));
                            if (value < 0 || digit > 127) throw new IllegalArgumentException("Invalid Unicode escape");
                            code = code * 16 + value;
                        }
                        sb.append((char) code);
                        break;
                    default: throw new IllegalArgumentException("Unknown JSON escape");
                }
            }
            throw new IllegalArgumentException("Unterminated JSON string");
        }

        private void digits() {
            int start = pos;
            while (peek() >= '0' && peek() <= '9') pos++;
            if (start == pos) throw new IllegalArgumentException("Expected a digit");
        }

        private Json parseNumber() {
            int start = pos;
            take('-');
            if (!take('0')) digits();
            if (take('.')) digits();
            if (take('e') || take('E')) {
                if (!take('+')) take('-');
                digits();
            }
            return ofNumber(src.substring(start, pos));
        }
    }

    /** Parses a JSON document string into a Json tree. Returns null on failure. */
    public static Json parse(String json) {
        if (json == null) return null;
        try {
            Parser p = new Parser(json);
            Json v = p.parseValue(0);
            p.skipWhitespace();
            return p.pos == json.length() ? v : null;
        } catch (Exception e) {
            return null;
        }
    }

    /**
     * Extracts the first balanced {...} or [...] JSON block from free text
     * (LLMs sometimes wrap JSON in prose or ```json fences).
     */
    public static String extractJsonBlock(String raw) {
        if (raw == null) return null;
        String s = raw.replace("```json", "```");
        int fence = s.indexOf("```");
        if (fence >= 0) {
            int end = s.indexOf("```", fence + 3);
            if (end > fence) s = s.substring(fence + 3, end);
        }
        int start = -1;
        for (int i = 0; i < s.length(); i++) {
            char c = s.charAt(i);
            if (c == '{' || c == '[') { start = i; break; }
        }
        if (start == -1) return null;
        char open = s.charAt(start);
        char close = open == '{' ? '}' : ']';
        int depth = 0;
        boolean inString = false;
        for (int i = start; i < s.length(); i++) {
            char c = s.charAt(i);
            if (inString) {
                if (c == '\\') i++;
                else if (c == '"') inString = false;
            } else {
                if (c == '"') inString = true;
                else if (c == open) depth++;
                else if (c == close) {
                    depth--;
                    if (depth == 0) return s.substring(start, i + 1);
                }
            }
        }
        return null;
    }
}
