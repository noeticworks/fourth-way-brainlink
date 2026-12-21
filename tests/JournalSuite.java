package gr.fourthway.brainlink2;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** JournalPane 63-108, 136-181 and Journal 299-350, 388-444, with one Today store. */
final class JournalSuite {
    static final class Memory implements Journal.Disk {
        final Map<Long, Journal.Entry> rows = new LinkedHashMap<>();
        final Set<String> removed = new HashSet<>();
        long next = 1;
        int calls;
        boolean fail;

        @Override public long putEntry(Journal.Entry e) {
            calls++;
            if (fail) return -1;
            long id = e.id == 0 ? next++ : e.id;
            rows.put(id, new Journal.Entry(id, e.timeMs, e.text, e.session, e.state, e.tags, e.key));
            if (!e.key.isEmpty()) removed.remove(e.key);
            return id;
        }

        @Override public boolean deleteEntry(Journal.Entry e) {
            calls++;
            if (fail || rows.remove(e.id) == null) return false;
            if (!e.key.isEmpty()) removed.add(e.key);
            return true;
        }

        Journal open(Today today) { return new Journal(this, today, new ArrayList<>(rows.values())); }
    }

    static void run() {
        Today today = new Today(new TodaySuite.Memory(), true, Collections.emptyList(), Collections.emptyList());
        Memory disk = new Memory();
        Journal journal = disk.open(today);
        Suites.check(!journal.add(" \n  ", 4) && !journal.add(null, 4) && disk.calls == 0, "blank notes never reach the disk");
        Suites.check(journal.add("  first\nline  ", 100) && journal.add("older", 80) && journal.add("last", 100), "three standalone notes saved");
        List<Journal.Entry> entries = journal.entries();
        Suites.check(entries.size() == 3 && entries.get(0).id == 3 && entries.get(1).id == 1 && entries.get(2).id == 2,
            "sort by descending time, then descending id on a tie");
        Journal.Entry note = entries.get(1);
        Suites.check(note.text.equals("first\nline") && note.session.isEmpty() && note.key.isEmpty() && note.state.isEmpty() && note.tags.isEmpty(),
            "manual note is trimmed, preserving newlines, with no recording or answer");
        Suites.check(journal.remove(2) && !journal.remove(2) && disk.removed.isEmpty(), "delete by id, unknown id refused, standalone note leaves no key");
        disk.fail = true;
        Suites.check(!journal.add("unsaved", 200) && !journal.remove(1) && journal.entries().size() == 2 && journal.entries().get(1).id == 1,
            "failed add and delete leave memory intact");
        disk.fail = false;
        journal = disk.open(today);
        Suites.check(journal.entries().size() == 2 && journal.entries().get(0).id == 3, "opening again reads the committed notes in display order");
        reviews(disk, today);
        separateRecordings(today);
        sharedAim(journal, today);
        unreadable(disk);
    }

    private static void reviews(Memory disk, Today today) {
        Journal j = disk.open(today);
        String file = "exercise.jsonl", key = file + "#post_review";
        Suites.check(j.upsertPostReview(file, "Sitting", 150, "  noticed  ", "quiet · tired"), "first review inserts");
        Journal.Entry e = j.entries().get(0);
        long id = e.id;
        Suites.check(e.key.equals(key) && e.text.equals("noticed") && e.session.equals("Sitting") && e.timeMs == 150
            && e.state.equals("note_only") && e.tags.equals("quiet · tired"), "session filename key, end time, title, note state and tags");
        Suites.check(j.upsertPostReview(file, "Sitting", 150, "second", "calm") && j.entries().size() == 3
            && j.entries().get(0).id == id && j.entries().get(0).text.equals("second") && j.entries().get(0).tags.equals("calm"),
            "editing updates the same entry, including its tags");
        disk.fail = true;
        Suites.check(!j.upsertPostReview(file, "Sitting", 150, "lost", "lost") && !j.upsertPostReview(file, "Sitting", 150, "", "")
            && j.entries().get(0).text.equals("second") && j.entries().get(0).tags.equals("calm") && !disk.removed.contains(key),
            "a refused review edit or removal keeps the committed row and removal set");
        disk.fail = false;
        Suites.check(j.remove(id) && disk.removed.equals(Collections.singleton(key)) && j.entries().size() == 2,
            "long-press delete of a recording note records its key");
        j = disk.open(today);
        disk.fail = true;
        Suites.check(!j.upsertPostReview(file, "Sitting", 150, "again", "") && j.entries().size() == 2 && disk.removed.contains(key),
            "a failed re-entry preserves both the tombstone and the list");
        disk.fail = false;
        Suites.check(j.upsertPostReview(file, "Sitting", 150, "again", "") && !disk.removed.contains(key), "an explicit new review clears its tombstone");
        Suites.check(j.upsertPostReview(file, "Sitting", 150, "   ", "old tags") && j.entries().size() == 2 && disk.removed.contains(key),
            "blank comment removes just this recording's entry");
        Suites.check(j.upsertPostReview(file, "Sitting", 150, null, "") && j.upsertPostReview(file, "Sitting", 150, "new", null)
            && j.entries().get(0).text.equals("new") && j.entries().get(0).tags.isEmpty() && !disk.removed.contains(key),
            "repeated clearing is harmless and a later comment succeeds");
        Suites.check(!j.upsertPostReview(" ", "", 200, "no file", ""), "a review must identify its recording");
        boolean greek = Texts.greek;
        try {
            for (boolean el : Arrays.asList(true, false)) {
                Texts.greek = el;
                Suites.check(Texts.journalDetail("note_only", "x").equals((el ? "Σημείωση" : "Note") + "  ·  x")
                    && Texts.journalDetail("", "").isEmpty(), "the journal shows a localized state and its tags only when present");
            }
        } finally { Texts.greek = greek; }
    }

    private static void sharedAim(Journal j, Today today) {
        String date = "2026-12-08";
        today.saveAim(date, "morning", "evening reflection", 1);
        today.review(date, Today.KEPT, 2);
        Suites.check(j.aim(date) == today.aim(date) && j.saveAim(date, " edited ", 3), "Journal edits the very same daily aim as Today");
        Today.Aim edited = today.aim(date);
        Suites.check(edited.text.equals("edited") && edited.reflection.equals("evening reflection") && edited.verdict.equals(Today.KEPT)
            && edited.changed == 3, "editing only the text preserves the evening verdict and reflection");
    }

    private static void separateRecordings(Today today) {
        Journal j = new Memory().open(today);
        j.upsertPostReview("one.jsonl", "Sitting", 90, "first comment", "one");
        j.upsertPostReview("two.jsonl", "Sitting", 90, "second comment", "two");
        List<Journal.Entry> both = j.entries();
        Suites.check(both.size() == 2 && both.get(0).key.equals("two.jsonl#post_review") && both.get(1).key.equals("one.jsonl#post_review"),
            "recordings with identical titles and times have independent review entries");
        j.upsertPostReview("two.jsonl", "Sitting", 90, "edited", "");
        Suites.check(j.entries().get(0).text.equals("edited") && j.entries().get(1).text.equals("first comment"),
            "an edit matches only the file key");
        j.upsertPostReview("two.jsonl", "Sitting", 90, "", "");
        Suites.check(j.entries().size() == 1 && j.entries().get(0).key.equals("one.jsonl#post_review"), "clearing one review keeps its neighbour");
    }

    private static void unreadable(Memory disk) {
        Today damaged = new Today(new TodaySuite.Memory(), false, Collections.emptyList(), Collections.emptyList());
        Journal j = disk.open(damaged);
        int calls = disk.calls, size = j.entries().size();
        Suites.check(!j.readable() && !j.add("new", 100) && !j.remove(j.entries().get(0).id)
            && !j.upsertPostReview("exercise.jsonl", "", 1, "replacement", "") && !j.upsertPostReview("exercise.jsonl", "", 1, "", "")
            && !j.saveAim("2026-12-08", "change", 3) && j.entries().size() == size && disk.calls == calls,
            "an unreadable shared store refuses every write before touching disk or memory");
    }
}
