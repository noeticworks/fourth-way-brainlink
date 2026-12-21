package gr.fourthway.brainlink2;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A small JSON reader and writer, so that the core needs no library.
 *
 * Objects are LinkedHashMap, arrays ArrayList, numbers Long or Double, and JSON null is Java null.
 * The typed reads follow the rules of the reader the first app used, so that a recording is read
 * the same way: a missing or null value gives the fallback, and a number is cut to the type asked.
 */
final class Json {
    static final class Bad extends Exception {
        Bad(String message) { super(message); }
    }

    private final String s;
    private int i;

    private Json(String s) { this.s = s; }

    /** Reads one whole JSON object; anything else is an error. Text after the object is ignored, as in the first app. */
    @SuppressWarnings("unchecked")
    static Map<String, Object> object(String text) throws Bad {
        Object v = parse(text);
        if (!(v instanceof Map)) throw new Bad("not an object");
        return (Map<String, Object>) v;
    }

    static Object parse(String text) throws Bad {
        Json p = new Json(text);
        return p.value(0);   // text after the value is ignored, as the first app's reader does
    }

    private void space() {
        while (i < s.length() && s.charAt(i) <= ' ') i++;
    }

    private Object value(int depth) throws Bad {
        space();
        if (i >= s.length()) throw new Bad("ends early");
        char c = s.charAt(i);
        if (depth >= 64 && (c == '{' || c == '[')) throw new Bad("nesting too deep");
        if (c == '{') {
            i++;
            Map<String, Object> out = new LinkedHashMap<>();
            space();
            if (i < s.length() && s.charAt(i) == '}') { i++; return out; }
            while (true) {
                space();
                if (i >= s.length() || s.charAt(i) != '"') throw new Bad("a key is expected at " + i);
                String key = string();
                space();
                if (i >= s.length() || s.charAt(i) != ':') throw new Bad("':' is expected at " + i);
                i++;
                out.put(key, value(depth + 1));
                space();
                if (i >= s.length()) throw new Bad("ends early");
                char d = s.charAt(i++);
                if (d == '}') return out;
                if (d != ',') throw new Bad("',' or '}' is expected at " + (i - 1));
            }
        }
        if (c == '[') {
            i++;
            List<Object> out = new ArrayList<>();
            space();
            if (i < s.length() && s.charAt(i) == ']') { i++; return out; }
            while (true) {
                out.add(value(depth + 1));
                space();
                if (i >= s.length()) throw new Bad("ends early");
                char d = s.charAt(i++);
                if (d == ']') return out;
                if (d != ',') throw new Bad("',' or ']' is expected at " + (i - 1));
            }
        }
        if (c == '"') return string();
        int start = i;
        while (i < s.length() && ",]} \t\r\n".indexOf(s.charAt(i)) < 0) i++;
        String word = s.substring(start, i);
        if (word.equals("true")) return Boolean.TRUE;
        if (word.equals("false")) return Boolean.FALSE;
        if (word.equals("null")) return null;
        try {
            if (word.indexOf('.') < 0 && word.indexOf('e') < 0 && word.indexOf('E') < 0) {
                try { return Long.parseLong(word); } catch (NumberFormatException tooLong) { /* as a double */ }
            }
            if (word.isEmpty() || "-0123456789".indexOf(word.charAt(0)) < 0) throw new NumberFormatException();
            double number = Double.parseDouble(word);
            if (Double.isNaN(number) || Double.isInfinite(number)) throw new NumberFormatException();   // JSON has no such number
            return number;
        } catch (NumberFormatException e) {
            throw new Bad("not a value at " + start);
        }
    }

    private String string() throws Bad {
        StringBuilder out = new StringBuilder();
        i++;
        while (true) {
            if (i >= s.length()) throw new Bad("a string does not end");
            char c = s.charAt(i++);
            if (c == '"') return out.toString();
            if (c != '\\') { out.append(c); continue; }
            if (i >= s.length()) throw new Bad("a string does not end");
            char e = s.charAt(i++);
            switch (e) {
                case 'b': out.append('\b'); break;
                case 'f': out.append('\f'); break;
                case 'n': out.append('\n'); break;
                case 'r': out.append('\r'); break;
                case 't': out.append('\t'); break;
                case 'u':
                    if (i + 4 > s.length()) throw new Bad("a string does not end");
                    try { out.append((char) Integer.parseInt(s.substring(i, i + 4), 16)); }
                    catch (NumberFormatException bad) { throw new Bad("bad escape at " + i); }
                    i += 4;
                    break;
                default: out.append(e);
            }
        }
    }

    // ---- typed reads ----

    static boolean has(Map<String, Object> o, String key) { return o.containsKey(key); }

    static boolean isNull(Map<String, Object> o, String key) { return o.get(key) == null; }

    static String str(Map<String, Object> o, String key, String fallback) {
        Object v = o.get(key);
        if (v == null) return fallback;
        return v instanceof String ? (String) v : write(v);
    }

    private static Number number(Object v) {
        if (v instanceof Number) return (Number) v;
        if (v instanceof String) {
            try { return Long.parseLong((String) v); } catch (NumberFormatException notLong) { /* next */ }
            try { return Double.parseDouble((String) v); } catch (NumberFormatException notNumber) { /* none */ }
        }
        return null;
    }

    static long lng(Map<String, Object> o, String key, long fallback) {
        Number n = number(o.get(key));
        return n == null ? fallback : n.longValue();
    }

    static int integer(Map<String, Object> o, String key, int fallback) {
        Number n = number(o.get(key));
        return n == null ? fallback : n.intValue();
    }

    static double dbl(Map<String, Object> o, String key, double fallback) {
        Number n = number(o.get(key));
        return n == null ? fallback : n.doubleValue();
    }

    static boolean bool(Map<String, Object> o, String key, boolean fallback) {
        Object v = o.get(key);
        if (v instanceof Boolean) return (Boolean) v;
        if (v instanceof String) {
            if (((String) v).equalsIgnoreCase("true")) return true;
            if (((String) v).equalsIgnoreCase("false")) return false;
        }
        return fallback;
    }

    @SuppressWarnings("unchecked")
    static Map<String, Object> obj(Map<String, Object> o, String key) {
        Object v = o.get(key);
        return v instanceof Map ? (Map<String, Object>) v : null;
    }

    // ---- writing ----

    /** An object from key, value, key, value. */
    static Map<String, Object> of(Object... pairs) {
        Map<String, Object> out = new LinkedHashMap<>();
        for (int k = 0; k + 1 < pairs.length; k += 2) out.put((String) pairs[k], pairs[k + 1]);
        return out;
    }

    /** A number for writing: null when there is none (NaN or infinite). */
    static Object num(double v) {
        return Double.isNaN(v) || Double.isInfinite(v) ? null : (Object) v;
    }

    static String write(Object v) {
        StringBuilder out = new StringBuilder();
        write(out, v);
        return out.toString();
    }

    private static void write(StringBuilder out, Object v) {
        if (v == null) {
            out.append("null");
        } else if (v instanceof String) {
            quote(out, (String) v);
        } else if (v instanceof Double || v instanceof Float) {
            double d = ((Number) v).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) throw new IllegalArgumentException("not a JSON number: " + d);
            // A whole number is written without ".0", as the first app's writer did.
            if (d == (double) (long) d && !(d == 0.0 && 1.0 / d < 0)) out.append((long) d);
            else out.append(d);
        } else if (v instanceof Number || v instanceof Boolean) {
            out.append(v);
        } else if (v instanceof Map) {
            out.append('{');
            boolean first = true;
            for (Map.Entry<?, ?> e : ((Map<?, ?>) v).entrySet()) {
                if (!first) out.append(',');
                first = false;
                quote(out, String.valueOf(e.getKey()));
                out.append(':');
                write(out, e.getValue());
            }
            out.append('}');
        } else if (v instanceof Iterable) {
            out.append('[');
            boolean first = true;
            for (Object item : (Iterable<?>) v) {
                if (!first) out.append(',');
                first = false;
                write(out, item);
            }
            out.append(']');
        } else if (v instanceof int[]) {
            out.append('[');
            int[] a = (int[]) v;
            for (int k = 0; k < a.length; k++) out.append(k > 0 ? "," : "").append(a[k]);
            out.append(']');
        } else {
            throw new IllegalArgumentException("cannot write " + v.getClass().getName());
        }
    }

    private static void quote(StringBuilder out, String text) {
        out.append('"');
        for (int k = 0; k < text.length(); k++) {
            char c = text.charAt(k);
            if (c == '"' || c == '\\') out.append('\\').append(c);
            else if (c == '\n') out.append("\\n");
            else if (c == '\r') out.append("\\r");
            else if (c == '\t') out.append("\\t");
            else if (c < 0x20) out.append(String.format("\\u%04x", (int) c));
            else out.append(c);
        }
        out.append('"');
    }
}
