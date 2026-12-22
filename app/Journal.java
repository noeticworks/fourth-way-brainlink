package gr.fourthway.brainlink2;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** Journal 299-351 and 388-444. Today owns the daily aim. Its SQLite writer owns the notes and deleted keys. */
final class Journal {
    static final class Entry {
        final long id, timeMs;
        final String text, session, state, tags, key;

        Entry(long id, long timeMs, String text, String session, String state, String tags, String key) {
            this.id = id;
            this.timeMs = timeMs;
            this.text = text;
            this.session = session;
            this.state = state;
            this.tags = tags;
            this.key = key;
        }
    }

    interface Disk {
        /** Insert (id zero) or update, clearing any deleted key in the same transaction. Return the id or -1. */
        long putEntry(Entry entry);
        /** Delete the entry and remember its nonempty key in the same transaction. */
        boolean deleteEntry(Entry entry);
    }

    private final Disk disk;
    private final Today today;
    private final Map<Long, Entry> notes = new HashMap<>();

    Journal(Disk disk, Today today, List<Entry> saved) {
        this.disk = disk;
        this.today = today;
        for (Entry entry : saved) notes.put(entry.id, entry);
        today.journal = this;
    }

    boolean readable() { return today.readable(); }
    Today.Aim aim(String date) { return today.aim(date); }
    boolean saveAim(String date, String text, long now) { return today.saveAim(date, text, null, now); }

    synchronized List<Entry> entries() {
        List<Entry> sorted = new ArrayList<>(notes.values());
        sorted.sort(Comparator.comparingLong((Entry e) -> e.timeMs).thenComparingLong(e -> e.id).reversed());
        return sorted;
    }

    /** The notes for Today's export: the first app's keys, an empty field left out (Journal 220-228). */
    List<Object> export() {
        List<Object> out = new ArrayList<>();
        for (Entry e : entries()) {
            Map<String, Object> note = Json.of("time_ms", e.timeMs, "text", e.text, "session", e.session, "state", e.state, "tags", e.tags, "key", e.key);
            note.values().removeIf(""::equals);
            out.add(note);
        }
        return out;
    }

    synchronized boolean add(String text, long now) {
        String clean = text == null ? "" : text.trim();
        return readable() && !clean.isEmpty() && save(new Entry(0, now, clean, "", "", "", ""));
    }

    synchronized boolean remove(long id) {
        Entry e = notes.get(id);
        if (!readable() || e == null || !disk.deleteEntry(e)) return false;
        notes.remove(id);
        return true;
    }

    synchronized boolean upsertPostReview(String sessionFileName, String sessionTitle, long endUnixMs, String comment, String tagsStr) {
        if (!readable() || sessionFileName == null || sessionFileName.trim().isEmpty()) return false;
        String key = sessionFileName + "#post_review", text = comment == null ? "" : comment.trim();
        String tags = tagsStr == null ? "" : tagsStr;
        for (Entry e : notes.values()) {
            if (key.equals(e.key)) return text.isEmpty() ? remove(e.id) : save(new Entry(e.id, e.timeMs, text, e.session, e.state, tags, key));
        }
        return text.isEmpty() || save(new Entry(0, endUnixMs, text, sessionTitle == null ? "" : sessionTitle, "note_only", tags, key));
    }

    private boolean save(Entry e) {
        long id = disk.putEntry(e);
        if (id < 0) return false;
        notes.put(id, id == e.id ? e : new Entry(id, e.timeMs, e.text, e.session, e.state, e.tags, e.key));
        return true;
    }
}
