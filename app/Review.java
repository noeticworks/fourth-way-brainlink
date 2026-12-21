package gr.fourthway.brainlink2;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.nio.file.attribute.*;
import java.text.SimpleDateFormat;
import java.util.*;

/** SessionReview 27-62, 196-430, 500-544. The recording stays immutable. */
final class Review {
    static final String STATE_NONE = "";
    static final String[] BUCKETS = {"body_calm", "body_effort", "thoughts", "daydream", "drowsy"};
    static final String[] DAY_STATE_KEYS = {"calm", "stressed", "hyperaroused", "tired"};
    static final String[] BODY_FEELING_KEYS = {"relaxed", "tense", "restless", "heavy"};
    static final String[] OVERALL_KEYS = {"body_calm", "body_effort", "mixed", "thoughts", "daydream"};
    private static long taps;
    private static final Map<String, Long> written = new HashMap<>();

    static final class Segment {
        final long startMs;
        long endMs;
        final String label;
        String state;

        Segment(long startMs, long endMs, String label, String state) {
            this.startMs = startMs;
            this.endMs = endMs;
            this.label = label;
            this.state = normalizeBucket(state);
        }
    }
    long tap; // order of the snapshot on the screen; 0 when not a snapshot
    long updatedUnixMs;
    boolean explicit; // After seeding or saving a review, an empty field means it was cleared.
    String eyes = "";              // closed | open | mixed | ""
    String posture = "";           // sitting | lying | active | ""
    String dayState = "";          // calm | stressed | hyperaroused | tired | ""
    String bodyFeeling = "";       // relaxed | tense | restless | heavy | ""
    String overallPresence = "";   // body_calm | body_effort | mixed | thoughts | daydream | ""
    String comment = "";
    final List<Segment> segments = new ArrayList<>();

    static File companion(File log, String suffix) {
        if (log == null || !log.getName().endsWith(".jsonl")) return null;
        String name = log.getName();
        return new File(log.getParentFile(), name.substring(0, name.length() - 6) + suffix);
    }

    static File reviewFileFor(File log) { return companion(log, ".review.json"); }

    static String pick(Review r, String val, String fallback) {
        return r != null && (r.explicit || !val.isEmpty()) ? val : fallback;
    }

    boolean hasMarkedSegments() {
        for (Segment s : segments) if (!s.state.isEmpty()) return true;
        return false;
    }

    boolean hasContent() {
        return !overallPresence.isEmpty() || !comment.trim().isEmpty() || !dayState.isEmpty() || !bodyFeeling.isEmpty() || hasMarkedSegments();
    }

    /** SessionReview 252-287, including its five-second grace and short final slot. */
    void ensureDefaultSegments(long durationMs) {
        if (!segments.isEmpty() || durationMs < 20_000L) return;
        boolean halfMin = durationMs <= 215_000L;
        long step;
        if (halfMin) {
            step = 30_000L;
        } else if (durationMs <= 720_000L) {
            step = 60_000L;
        } else if (durationMs <= 3_600_000L) {
            step = 600_000L;
        } else {
            step = Math.max(1_800_000L, (durationMs + 7) / 8);
        }
        int count = (int) Math.max(1, (durationMs + step - 8_000L) / step);
        if (count > 10) {
            step = (durationMs + 9) / 10;
            count = 10;
            halfMin = step < 60_000L;
        }
        boolean useClock = halfMin || durationMs > 3_600_000L;
        for (int i = 0; i < count; i++) {
            long s0 = i * step;
            long s1 = Math.min(durationMs, (i + 1) * step);
            if (s1 - s0 < 10_000L && i > 0) {
                segments.get(segments.size() - 1).endMs = durationMs;
                break;
            }
            String lbl;
            if (useClock) {
                lbl = Texts.dialClock(s0) + "–" + Texts.dialClock(s1 + 500L);
            } else {
                lbl = (s0 / 60_000L) + "–" + Math.max(1, (s1 + 29_999L) / 60_000L) + "′";
            }
            segments.add(new Segment(s0, s1, lbl, STATE_NONE));
        }
    }

    static String normalizeBucket(String raw) {
        String key = raw == null ? "" : raw.trim();
        switch (key) {
            case "deep": return "body_calm";
            case "partial": return "body_effort";
            case "lost": return "thoughts";
            default: return Arrays.asList(BUCKETS).contains(key) ? key : "";
        }
    }

    static String nextCycleState(String current) {
        int next = Arrays.asList(BUCKETS).indexOf(normalizeBucket(current)) + 1;
        return next == BUCKETS.length ? "" : BUCKETS[next];
    }

    static String stateLabel(String state) {
        return label(BUCKETS, Texts.PERIOD_NAMES, normalizeBucket(state), "—");
    }

    static String overallLabel(String overall) {
        return "mixed".equals(overall) ? Texts.SHIFTS_MIXED.toString() : label(BUCKETS, Texts.PRESENCE_NAMES, normalizeBucket(overall), "");
    }

    static String dayStateLabel(String key) { return label(DAY_STATE_KEYS, Texts.REVIEW_DAY_STATES, key, ""); }
    static String bodyFeelingLabel(String key) { return label(BODY_FEELING_KEYS, Texts.BODY_FEELINGS, key, ""); }

    private static String label(String[] keys, Texts.T[] labels, String key, String fallback) {
        int index = Arrays.asList(keys).indexOf(key);
        return index < 0 ? fallback : labels[index].toString();
    }

    static String tagsLine(Review r) {
        List<String> tags = new ArrayList<>();
        for (String value : Arrays.asList(overallLabel(r.overallPresence), dayStateLabel(r.dayState), bodyFeelingLabel(r.bodyFeeling)))
            if (!value.isEmpty()) tags.add(value);
        return String.join(" · ", tags);
    }

    boolean writeJournal(Journal journal, File file, String title, long endUnixMs) {
        return journal.upsertPostReview(file.getName(), title, endUnixMs, comment, tagsLine(this));
    }

    private static String key(File file) { return file.getAbsoluteFile().toPath().normalize().toString(); }

    static synchronized boolean stale(File file, Review r) {
        return file != null && r != null && r.tap != 0 && r.tap < written.getOrDefault(key(file), 0L);
    }

    static synchronized Review current(File file, Review fallback) {
        if (!stale(file, fallback)) return fallback;
        Review latest = load(file);
        return latest != null ? latest : fallback;
    }

    static synchronized Boolean store(File file, Review r, Journal journal, String title, long endUnixMs) {
        if (file == null || r == null) return null;
        if (stale(file,r)) return Boolean.TRUE;
        if (!save(file, r)) return null;
        if (r.tap != 0) written.put(key(file), r.tap);
        return r.writeJournal(journal, file, title, endUnixMs);
    }

    Map<String, Object> json(long updated) {
        List<Object> slots = new ArrayList<>();
        for (Segment s : segments) slots.add(Json.of("start_ms", s.startMs, "end_ms", s.endMs, "label", s.label, "state", normalizeBucket(s.state)));
        return Json.of("version", 2, "updated_unix_ms", updated, "eyes", eyes, "posture", posture,
            "day_state", dayState, "body_feeling", bodyFeeling, "overall_presence", overallPresence, "comment", comment, "segments", slots);
    }

    static Review load(File log) {
        File f = reviewFileFor(log);
        if (f == null || !f.isFile()) return null;
        try {
            Map<String, Object> o = Json.object(new String(Files.readAllBytes(f.toPath()), StandardCharsets.UTF_8));
            Review r = fromJson(o, f.lastModified());
            r.explicit = true;
            return r;
        } catch (IOException | Json.Bad | RuntimeException unreadable) { return null; }
    }

    Review copy() {
        Review c = fromJson(json(updatedUnixMs), updatedUnixMs);
        c.explicit = explicit;
        synchronized (Review.class) { c.tap = ++taps; }
        return c;
    }

    private static Review fromJson(Map<String,Object> o, long fallbackTime) {
        Review r = new Review();
        r.updatedUnixMs = Json.lng(o, "updated_unix_ms", fallbackTime);
        r.eyes = Json.str(o, "eyes", ""); r.posture = Json.str(o, "posture", "");
        r.dayState = Json.str(o, "day_state", ""); r.bodyFeeling = Json.str(o, "body_feeling", "");
        String overall = Json.str(o, "overall_presence", ""), normalized = normalizeBucket(overall);
        r.overallPresence = normalized.isEmpty() ? overall : normalized;
        r.comment = Json.str(o, "comment", "");
        Object slots = o.get("segments");
        if (slots instanceof List) for (Object slot : (List<?>) slots) {
            if (!(slot instanceof Map)) continue;
            @SuppressWarnings("unchecked") Map<String, Object> s = (Map<String, Object>) slot;
            r.segments.add(new Segment(Json.lng(s,"start_ms", 0), Json.lng(s,"end_ms", 0), Json.str(s,"label",""), Json.str(s,"state","")));
        }
        return r;
    }

    /** Keep the original bytes before replacing a damaged companion. A failed move aborts the save. */
    static synchronized File preserveUnreadable(File log) throws IOException {
        File f = reviewFileFor(log);
        if (f == null || !f.isFile() || load(log) != null) return null;
        return keepCorrupt(f);
    }

    static File keepCorrupt(File f) throws IOException {
        String stem = f.getName() + ".corrupt-" + new SimpleDateFormat("yyyyMMdd-HHmmss", Locale.ROOT).format(new Date());
        File kept = new File(f.getParentFile(), stem);
        for (int i = 1; kept.exists(); i++) kept = new File(f.getParentFile(), stem + "-" + i);
        Files.move(f.toPath(), kept.toPath());
        return kept;
    }

    static synchronized boolean save(File log, Review r) {
        File f = reviewFileFor(log);
        if (f == null || !log.isFile() || r == null) return false;
        long now = System.currentTimeMillis();
        if (!writeCompanion(log, f, r.json(now), () -> preserveUnreadable(log))) return false;
        r.explicit = true;
        r.updatedUnixMs = now;
        return true;
    }

    interface Preserve { void run() throws IOException; }

    static synchronized boolean writeCompanion(File log, File f, Map<String, Object> json, Preserve preserve) {
        if (log == null || !log.isFile() || f == null) return false;
        try {
            return replace(f, (Json.write(json) + "\n").getBytes(StandardCharsets.UTF_8), log, preserve, 0);
        } catch (IOException | RuntimeException failed) { return false; }
    }

    static void healCompanions(File dir) {
        if (dir == null) return;
        File[] files = dir.listFiles((d,n) -> n.endsWith(".review.json") || n.endsWith(".analysis.json") || n.endsWith(".local_report.json"));
        if (files == null) return;
        for (File f : files) try {
            Path p = f.toPath();
            PosixFileAttributeView view = Files.getFileAttributeView(p, PosixFileAttributeView.class);
            if (view == null) return;
            PosixFileAttributes attrs = view.readAttributes();
            if (!attrs.isRegularFile() || attrs.permissions().contains(PosixFilePermission.GROUP_READ)) continue;
            synchronized (Review.class) {
                if (!f.isFile() || view.readAttributes().permissions().contains(PosixFilePermission.GROUP_READ)) continue;
                replace(f, Files.readAllBytes(p), null, null, f.lastModified());
            }
        } catch (IOException | RuntimeException ignored) { }
    }

    // A sibling created with the normal process umask inherits Android's external-storage group access.
    // Android FUSE can reject mode or timestamp changes even when replacement is allowed.
    private static boolean replace(File f, byte[] bytes, File log, Preserve preserve, long mtime) throws IOException {
        File tempFile = new File(f.getAbsoluteFile().getParentFile(), f.getName() + "." + UUID.randomUUID() + ".tmp");
        if (!tempFile.createNewFile()) return false;
        Path temp = tempFile.toPath();
        try {
            PosixFileAttributeView view = Files.getFileAttributeView(temp, PosixFileAttributeView.class);
            if (view != null) {
                Set<PosixFilePermission> mode = view.readAttributes().permissions();
                if (mode.contains(PosixFilePermission.OTHERS_READ) || !mode.contains(PosixFilePermission.GROUP_READ)) {
                    mode.remove(PosixFilePermission.OTHERS_READ);
                    mode.add(PosixFilePermission.GROUP_READ);
                    try { view.setPermissions(mode); } catch (IOException | UnsupportedOperationException ignored) { }
                }
            }
            try (FileOutputStream out = new FileOutputStream(tempFile)) {
                out.write(bytes);
                out.getFD().sync();
            }
            if (log != null) {
                if (!log.isFile()) return false;
                preserve.run();
            } else if (mtime > 0) tempFile.setLastModified(mtime);
            Files.move(temp, f.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
            return true;
        } finally { Files.deleteIfExists(temp); }
    }
}
