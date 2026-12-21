package gr.fourthway.brainlink2;

import java.lang.reflect.Array;
import java.lang.reflect.Field;
import java.lang.reflect.Modifier;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Collections;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;

/**
 * Writes a summary in the layout of the frozen reference files (reference/ReferenceDump.java),
 * so that the two can be compared as text: every field, sorted by name, numbers in full.
 */
final class Dump {
    private static final String OWN_PACKAGE = "gr.fourthway.brainlink2";

    static String of(String stem, Summary r) throws Exception {
        StringBuilder sb = new StringBuilder();
        sb.append("{\n\"recording\": ").append(quote(stem)).append(",\n\"report\": ");
        dump(sb, r, 0, Collections.newSetFromMap(new IdentityHashMap<Object, Boolean>()));
        sb.append("\n}\n");
        return sb.toString();
    }

    private static void dump(StringBuilder sb, Object o, int depth, Set<Object> seen) throws Exception {
        if (o == null) { sb.append("null"); return; }
        if (o instanceof Boolean || o instanceof Integer || o instanceof Long || o instanceof Short || o instanceof Byte) {
            sb.append(o); return;
        }
        if (o instanceof Double || o instanceof Float) {
            double d = ((Number) o).doubleValue();
            if (Double.isNaN(d) || Double.isInfinite(d)) sb.append(quote(String.valueOf(d)));
            else sb.append(Double.toString(d));
            return;
        }
        if (o instanceof CharSequence || o instanceof Character || o instanceof Enum) { sb.append(quote(String.valueOf(o))); return; }
        if (o.getClass().isArray()) {
            List<Object> items = new ArrayList<>();
            for (int i = 0; i < Array.getLength(o); i++) items.add(Array.get(o, i));
            dumpList(sb, items, depth, seen);
            return;
        }
        if (o instanceof Collection) { dumpList(sb, new ArrayList<Object>((Collection<?>) o), depth, seen); return; }
        String cls = o.getClass().getName();
        if (!cls.startsWith(OWN_PACKAGE) || depth > 6 || !seen.add(o)) { sb.append(quote(cls)); return; }
        Map<String, Object> fields = new TreeMap<>();
        for (Field f : o.getClass().getDeclaredFields()) {
            if (Modifier.isStatic(f.getModifiers()) || f.isSynthetic()) continue;
            f.setAccessible(true);
            fields.put(f.getName(), f.get(o));
        }
        String gap = depth == 0 ? ",\n" : ", ";
        sb.append(depth == 0 ? "{\n" : "{");
        boolean first = true;
        for (Map.Entry<String, Object> e : fields.entrySet()) {
            if (!first) sb.append(gap);
            first = false;
            sb.append(quote(e.getKey())).append(": ");
            dump(sb, e.getValue(), depth + 1, seen);
        }
        sb.append(depth == 0 ? "\n}" : "}");
        seen.remove(o);
    }

    private static void dumpList(StringBuilder sb, List<Object> items, int depth, Set<Object> seen) throws Exception {
        boolean perLine = depth == 1 && !items.isEmpty();
        sb.append(perLine ? "[\n" : "[");
        for (int i = 0; i < items.size(); i++) {
            if (i > 0) sb.append(perLine ? ",\n" : ", ");
            dump(sb, items.get(i), depth + 1, seen);
        }
        sb.append(perLine ? "\n]" : "]");
    }

    private static String quote(String s) {
        StringBuilder sb = new StringBuilder("\"");
        for (int i = 0; i < s.length(); i++) {
            char ch = s.charAt(i);
            if (ch == '"' || ch == '\\') sb.append('\\').append(ch);
            else if (ch < 0x20) sb.append(String.format("\\u%04x", (int) ch));
            else sb.append(ch);
        }
        return sb.append('"').toString();
    }
}
