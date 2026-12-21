package gr.fourthway.brainlink2;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * Plays a real packet capture through Frames, SecondStats and Reference.Builder, on a 1000 ms grid,
 * and writes the result in the layout of reference/CaptureDump.java (which did the same with the
 * first app's classes).
 */
final class Replay {
    private long now;
    private MessageDigest events;
    private final SecondStats stats = new SecondStats();
    private final Reference.Builder builder = new Reference.Builder();
    private final List<String> lines = new ArrayList<>();
    // v1 dated contact at delivery. Keep the measured wait for each tick, including carried contact.
    private long contactDelay;
    final List<Long> contactDelays = new ArrayList<>();

    private void event(String line) {
        events.update((line + "\n").getBytes(StandardCharsets.UTF_8));
    }

    static List<String> capture(File capture) throws Exception {
        LiveSuite.Capture c = LiveSuite.packets(capture);
        return new Replay().play(c.at, c.bytes);
    }

    List<String> play(long[] at, byte[][] packets) throws Exception {
        events = MessageDigest.getInstance("SHA-256");
        Frames decoder = new Frames(new Frames.Listener() {
            @Override public void raw(int value) {
                event("r " + value);
                stats.raw(value);
            }
            @Override public void summary(Frames.Summary s) {
                StringBuilder b = new StringBuilder("s ").append(s.poorSignal).append(' ').append(s.attention).append(' ')
                    .append(s.meditation).append(' ').append(s.ap).append(' ').append(s.batteryCapacity).append(' ')
                    .append(s.grind).append(' ').append(s.hardwareVersion).append(' ').append(s.temperatureC).append(' ')
                    .append(s.heartRate).append(' ');
                if (s.bands == null) b.append('-');
                else for (int i = 0; i < s.bands.length; i++) b.append(i > 0 ? "," : "").append(s.bands[i]);
                event(b.toString());
                if (s.poorSignal >= 0) contactDelay = s.atMs >= 0 ? now - s.atMs : 0;
                stats.summary(now, s);
            }
            @Override public void gravity(int x, int y, int z) {
                event("g " + x + " " + y + " " + z);
                stats.gravity(now, x, y, z);
            }
            @Override public void hrv(int[] rrMs, int oxygen) {
                StringBuilder b = new StringBuilder("h ").append(oxygen);
                for (int rr : rrMs) b.append(' ').append(rr);
                event(b.toString());
            }
        });
        String reference = null;
        int ticks = 0;
        long next = -1L;
        for (int i = 0; i < at.length; i++) {
            long ms = at[i];
            if (next < 0L) next = ms + 1000L;
            while (ms >= next) {
                tick(decoder, next);
                if (++ticks == 60) reference = reference();
                next += 1000L;
            }
            now = ms;
            decoder.accept(packets[i], ms);
        }
        if (next >= 0L) tick(decoder, next);
        if (reference == null) reference = reference();

        List<String> out = new ArrayList<>();
        out.add("frames raw=" + decoder.rawFrames() + " summary=" + decoder.summaryFrames() + " gravity=" + decoder.gravityFrames()
            + " hrv=" + decoder.hrvFrames() + " rejected=" + decoder.rejectedChecksums());
        StringBuilder hex = new StringBuilder();
        for (byte b : events.digest()) hex.append(String.format("%02x", b));
        out.add("events sha256=" + hex);
        out.addAll(lines);
        out.add("reference " + reference);
        return out;
    }

    private void tick(Frames decoder, long at) {
        now = at;
        decoder.flushPendingIfIdle(at, 150L);
        SecondStats.Second s = stats.close(at, 1000L, true);
        contactDelays.add(s.poorSignal >= 0 ? contactDelay : 0L);
        builder.add(s);
        lines.add("second " + flat(v1Signal(s.row()), ""));
    }

    /** Check the new fields before comparing the original keys in their frozen order. */
    static Map<String,Object> v1Signal(Map<String,Object> signal) {
        Map<String,Object> row = new LinkedHashMap<>(signal);
        int count = Json.integer(row, "grind_count", -1);
        Suites.check(count >= 0 && count <= Json.integer(row, "summary_count", -1)
            && row.containsKey("grind_age_ms") && (row.get("grind") != null) == (row.get("grind_age_ms") != null)
            && (row.get("grind") == null || Json.lng(row, "grind_age_ms", -1) >= 0), "grind count and age agree with the signal");
        row.remove("grind_count");
        row.remove("grind_age_ms");
        return row;
    }

    private String reference() {
        Reference r = builder.finish(0L, "brainlink_pro", "closed", "sitting");
        if (r == null) return "null";
        Map<String, Object> json = r.toJson();
        json.remove("created_unix_ms");
        return flat(json, "");
    }

    /** key=value; pairs, a nested object as prefix.key and a list of integers joined by commas. */
    static String flat(Map<String, Object> map, String prefix) {
        StringBuilder b = new StringBuilder();
        for (Map.Entry<String, Object> e : map.entrySet()) {
            Object v = e.getValue();
            if (v instanceof Map) {
                @SuppressWarnings("unchecked") Map<String, Object> inner = (Map<String, Object>) v;
                b.append(flat(inner, prefix + e.getKey() + "."));
                continue;
            }
            b.append(prefix).append(e.getKey()).append('=');
            if (v instanceof int[]) {
                int[] a = (int[]) v;
                for (int i = 0; i < a.length; i++) b.append(i > 0 ? "," : "").append(a[i]);
            } else if (v instanceof List) {   // the same list read back from a file
                List<?> list = (List<?>) v;
                for (int i = 0; i < list.size(); i++) b.append(i > 0 ? "," : "").append(list.get(i));
            } else {
                b.append(v);
            }
            b.append(';');
        }
        return b.toString();
    }
}
