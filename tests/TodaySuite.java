package gr.fourthway.brainlink2;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

/**
 * The suite "today": the rules of the Today tab, each with its value from the first app's code at the lines named, or from the plan where the
 * rule is v2's own (the tab a window shows, the test build's first reminder). The file is SQLite on the phone; here it is a list in memory that can fail.
 */
final class TodaySuite {
    /** The file, in memory: what was written, how often it was asked, and a switch that makes every write fail. */
    static final class Memory implements Today.Disk {
        final Map<String, Today.Aim> aims = new TreeMap<>();
        final Map<Long, Today.Passage> passages = new TreeMap<>();
        final Map<String, String> settings = new TreeMap<>();
        long next = 1;
        int calls;
        boolean fail;

        @Override public boolean putSetting(String name, String value) { calls++; if (!fail) settings.put(name, value); return !fail; }
        @Override public boolean putAim(Today.Aim a) { calls++; if (!fail) aims.put(a.date, a); return !fail; }
        @Override public boolean deleteAim(String date) { calls++; if (!fail) aims.remove(date); return !fail; }
        @Override public boolean deletePassage(long id) { calls++; return !fail && passages.remove(id) != null; }
        @Override public long addPassage(String title, String body, long added) { calls++; if (!fail) passages.put(next, new Today.Passage(next, title, body, added)); return fail ? -1 : next++; }
    }

    static void run() throws Exception {
        recordingThreadQuit();
        Suites.check("Σταμάτησε πρώτα την καταγραφή.".equals(Texts.STOP_RECORDING_FIRST.el)
            && "Stop the recording first.".equals(Texts.STOP_RECORDING_FIRST.en), "active recording refusal in both languages");
        databaseGuard(); restoredTab();
        days(); aims(); month(); passages(); export(); unreadable(); failedWrites(); tabs(); reminderTimes(); reminders(); restoreAlarm();
    }

    private static void recordingThreadQuit() throws Exception {
        RecordingThread.Timed noTimer = new RecordingThread.Timed() {
            public long due() { return RecordingThread.NEVER; }
            public void run(long nowMs) { throw new AssertionError("idle timer fired"); }
        };
        AtomicReference<Thread> worker = new AtomicReference<>();
        RecordingThread idle = new RecordingThread(() -> 0L, noTimer);
        idle.post(() -> worker.set(Thread.currentThread()));
        idle.start();
        idle.quit(5_000L);
        Suites.check(worker.get() != null && !worker.get().isAlive(), "bounded quit drains the queue and joins an idle thread");

        RecordingThread busy = new RecordingThread(() -> 0L, noTimer);
        CountDownLatch entered = new CountDownLatch(1), release = new CountDownLatch(1);
        busy.post(() -> {
            worker.set(Thread.currentThread());
            entered.countDown();
            try { release.await(3, TimeUnit.SECONDS); }  // even a broken, untimed join cannot hang the suite
            catch (InterruptedException interrupted) { Thread.currentThread().interrupt(); }
        });
        busy.start();
        try {
            if (!entered.await(5, TimeUnit.SECONDS)) throw new AssertionError("worker never took the task");
            long start = System.nanoTime();
            busy.quit(50L);
            long elapsed = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
            Suites.check(elapsed < 1_000L && worker.get().isAlive(), "a 50 ms quit returns while queued work is still blocked");
        } finally {
            release.countDown();
            busy.quit();
        }
        Suites.check(!worker.get().isAlive(), "unblocking finishes teardown and untimed quit joins the thread");
    }

    private static void databaseGuard() throws Exception {
        File dir = Files.createTempDirectory("today-db-guard-").toFile();
        File db = new File(dir,"today.db");
        try {
            Suites.check(!Today.emptyDatabase(db) && !Today.emptyDatabase(dir),"first install and directories are not zero-byte databases");
            Files.createFile(db.toPath());
            Suites.check(Today.emptyDatabase(db) && db.isFile() && db.length() == 0,"existing empty database is left for recovery");
            Suites.check(Today.lostDatabase(db,false),"empty with no first creation under way, also one left by 2.0.0: the data are gone, so it is kept and the app warns");
            Suites.check(!Today.lostDatabase(db,true),"empty while the first creation was under way: it was cut short, so the tables are made now");
            Files.write(db.toPath(),new byte[]{1});
            Suites.check(!Today.lostDatabase(db,true) && !Today.lostDatabase(db,false),"a file with content is SQLite's to judge");
            Suites.check(!Today.emptyDatabase(db),"nonempty files go through SQLite's usual open and rollback handling");
        } finally { Files.deleteIfExists(db.toPath()); Files.delete(dir.toPath()); }
    }

    private static void restoredTab() {
        Recorder.Snapshot s = new Recorder.Snapshot();
        s.phase = Recorder.Phase.IDLE;
        for (int tab = 0; tab <= 7; tab++)
            Suites.check(Today.tab(Today.Way.RESTORED,tab,s) == tab,"idle recreation restores tab "+tab);
        for (int invalid : new int[]{-1,8,Integer.MAX_VALUE})
            Suites.check(Today.tab(Today.Way.RESTORED,invalid,s) == Today.TODAY,"invalid saved tab safely opens Today");
        for (Recorder.Phase phase : new Recorder.Phase[]{Recorder.Phase.REFERENCE,Recorder.Phase.RECORDING,Recorder.Phase.CLOSING}) {
            s.phase = phase;
            s.day = false;
            Suites.check(Today.tab(Today.Way.RESTORED,Today.HISTORY,s) == Today.PRACTICE,"active exercise wins during "+phase);
            s.day = true;
            Suites.check(Today.tab(Today.Way.RESTORED,9,s) == (phase == Recorder.Phase.REFERENCE ? Today.PRACTICE : Today.DAY),
                "active recorder wins even over an invalid restored tab");
        }
    }

    private static Today fresh(Memory disk) { return new Today(disk, true, new ArrayList<>(), new ArrayList<>()); }

    private static void restoreAlarm() {
        Memory disk = new Memory();
        Today t = fresh(disk);
        List<Long> alarms = new ArrayList<>();
        java.util.function.LongSupplier noDraw = () -> { throw new AssertionError("unexpected reminder draw"); };
        t.scheduleReminder(100, true, noDraw, alarms::add);
        Suites.check(alarms.isEmpty() && disk.calls == 0, "opening with reminders off leaves the alarm and settings alone");
        t.saveReminders(t.reminders().turned(true));
        t.scheduleReminder(100, true, () -> 200, alarms::add);
        Suites.check(alarms.equals(Arrays.asList(200L)) && "200".equals(disk.settings.get("next_reminder")),
            "an enabled pre-update store without an alarm draws and saves its first time");
        t = new Today(disk, true, new ArrayList<>(), new ArrayList<>(), disk.settings);
        int writes = disk.calls;
        t.scheduleReminder(199, true, noDraw, alarms::add);
        Suites.check(alarms.equals(Arrays.asList(200L, 200L)) && disk.calls == writes + 1, "a reopened window restores the original future time");
        t.scheduleReminder(200, true, () -> 310, alarms::add);
        Suites.check(alarms.get(2) == 310L && "310".equals(disk.settings.get("next_reminder")), "a due time draws a new alarm and saves it");
        t.scheduleReminder(350, true, () -> 410, alarms::add);
        Suites.check(alarms.get(3) == 410L && "410".equals(disk.settings.get("next_reminder")), "an overdue time draws afresh");
        t.scheduleReminder(360, false, () -> 500, alarms::add);
        Suites.check(alarms.get(4) == 500L && "500".equals(disk.settings.get("next_reminder")), "a replacement alarm saves its new time");
        disk.settings.put("next_reminder", "broken");
        t = new Today(disk, true, new ArrayList<>(), new ArrayList<>(), disk.settings);
        t.scheduleReminder(370, true, () -> 510, alarms::add);
        Suites.check(alarms.get(5) == 510L && "510".equals(disk.settings.get("next_reminder")), "bad stored time is read as none");
    }

    /** An aim of a date with its verdict; with none it waits for its review. */
    private static void aim(Today t, String date, String verdict) {
        if (t.saveAim(date, "Aim of " + date, "", 1) && verdict != null) t.review(date, verdict, 2);
    }

    /** The day's key is the phone's local date, yyyy-MM-dd (DailyWorkStore 286-290). */
    private static void days() {
        long lateOn7th = java.time.Instant.parse("2026-12-07T23:30:00Z").toEpochMilli();
        Suites.check(Today.day(lateOn7th, ZoneId.of("Europe/Athens")).equals("2026-12-08") && Today.day(lateOn7th, ZoneId.of("UTC")).equals("2026-12-07"),
            "the day of an instant is its local date: 23:30 UTC on 7 Dec is 8 Dec in Athens and 7 Dec in UTC");
        Suites.check(Today.day(java.time.Instant.parse("2027-01-05T10:00:00Z").toEpochMilli(), ZoneId.of("UTC")).equals("2027-01-05"),
            "the month and the day have two digits: " + Today.day(java.time.Instant.parse("2027-01-05T10:00:00Z").toEpochMilli(), ZoneId.of("UTC")));
    }

    /** One aim per date (DailyWorkStore 313-336); Kept and Lost (357-375, with TodayPane 65 and 73 passing the old reflection). */
    private static void aims() {
        Memory disk = new Memory();
        Today t = fresh(disk);
        boolean saved = t.saveAim("2026-12-08", "  Remember myself at the door  ", "", 1000);
        Today.Aim a = t.aim("2026-12-08");
        Suites.check(saved && a != null && a.text.equals("Remember myself at the door") && a.verdict.equals(Today.PENDING) && a.reflection.isEmpty() && a.changed == 1000,
            "a new aim is saved trimmed, waiting for its verdict, with no reflection");
        t.saveAim("2026-12-08", "Sense the belly", "", 2000);
        t.saveAim("2026-12-09", "Tomorrow's", "", 2000);
        Suites.check(t.aim("2026-12-08").text.equals("Sense the belly") && t.aim("2026-12-09").text.equals("Tomorrow's") && disk.aims.size() == 2,
            "one aim per date: a second save of a date replaces its text, and another date has its own");
        t.saveAim("2026-12-08", "Sense the belly", "  first look  ", 3000);
        boolean kept = t.review("2026-12-08", Today.KEPT, 4000);
        a = t.aim("2026-12-08");
        Suites.check(kept && a.verdict.equals(Today.KEPT) && a.text.equals("Sense the belly") && a.reflection.equals("first look") && a.changed == 4000,
            "Kept sets the verdict and keeps the text and the reflection");
        t.review("2026-12-08", Today.LOST, 5000);
        a = t.aim("2026-12-08");
        Suites.check(a.verdict.equals(Today.LOST) && a.text.equals("Sense the belly") && a.reflection.equals("first look"), "Lost sets the verdict and keeps the text and the reflection");
        t.review("2026-12-08", "maybe", 5500);
        Suites.check(t.aim("2026-12-08").verdict.equals(Today.PENDING), "a verdict that is neither kept nor lost is pending (DailyWorkStore 366)");
        t.review("2026-12-08", Today.KEPT, 5600);
        t.saveAim("2026-12-08", "Sense the belly, twice", null, 6000);
        a = t.aim("2026-12-08");
        Suites.check(a.verdict.equals(Today.KEPT) && a.reflection.equals("first look") && a.text.equals("Sense the belly, twice"),
            "an edit keeps the verdict, and a reflection left out keeps the old one");
        t.saveAim("2026-12-08", "Sense the belly, twice", "", 6500);
        Suites.check(t.aim("2026-12-08").reflection.isEmpty() && t.aim("2026-12-08").verdict.equals(Today.KEPT), "a reflection given empty clears it, and the verdict stays");
        Suites.check(!t.review("2026-12-20", Today.KEPT, 7000) && t.aim("2026-12-20") == null && disk.aims.size() == 2,
            "a date without an aim takes no verdict and gets no aim");
        boolean removed = t.saveAim("2026-12-08", "   ", null, 8000);
        Suites.check(removed && t.aim("2026-12-08") == null && !disk.aims.containsKey("2026-12-08") && disk.aims.containsKey("2026-12-09"),
            "saving an empty aim removes it from the file, and the other date stays");
        int asked = disk.calls;
        Suites.check(t.saveAim("2026-12-20", "  ", null, 8500) && disk.calls == asked && t.aim("2026-12-20") == null,
            "an empty aim on a date that has none counts as saved and asks the file nothing");
        // What the file holds is what is shown when it is read again, as after the app is closed and opened.
        Today again = new Today(disk, true, new ArrayList<>(disk.aims.values()), new ArrayList<>());
        Suites.check(again.aim("2026-12-09") != null && again.aim("2026-12-09").text.equals("Tomorrow's") && again.aim("2026-12-08") == null,
            "the aims read again from the file are the ones last saved");
    }

    /** The month's count, kept against reviewed and its percent (DailyWorkStore 382-394, keptPercent 82; TodayPane 90-96). */
    private static void month() {
        Today t = fresh(new Memory());
        aim(t, "2026-11-30", Today.KEPT);
        aim(t, "2026-12-01", null);
        Suites.check(t.month("2026-12") == null, "no line while no aim of the month has a verdict, even with one of the month before");
        t.review("2026-12-01", Today.KEPT, 2);
        boolean before = Texts.greek;
        Texts.greek = true;
        String el = t.month("2026-12");
        Texts.greek = false;
        String en = t.month("2026-12");
        Suites.check("Αυτόν τον μήνα: 1 / 1 τηρήθηκαν (100%)".equals(el) && "This month: 1 / 1 kept (100%)".equals(en), "one kept of one: " + el + " | " + en);
        t.review("2026-12-01", Today.LOST, 3);
        Suites.check("This month: 0 / 1 kept (0%)".equals(t.month("2026-12")), "one lost of one: " + t.month("2026-12"));
        t.review("2026-12-01", Today.KEPT, 4);
        aim(t, "2026-12-02", Today.KEPT);
        aim(t, "2026-12-03", Today.LOST);
        aim(t, "2026-12-04", null);
        Suites.check("This month: 2 / 3 kept (67%)".equals(t.month("2026-12")), "two kept of three reviewed, the one waiting left out, rounded: " + t.month("2026-12"));
        for (int d = 10; d <= 16; d++) aim(t, "2026-12-" + d, Today.LOST);
        Suites.check("This month: 2 / 10 kept (20%)".equals(t.month("2026-12")), "two of ten: " + t.month("2026-12"));
        for (int d = 17; d <= 20; d++) aim(t, "2026-12-" + d, d % 2 == 1 ? Today.KEPT : Today.LOST);
        Suites.check("This month: 4 / 14 kept (29%)".equals(t.month("2026-12")) && "This month: 1 / 1 kept (100%)".equals(t.month("2026-11")),
            "four of fourteen is 28.6%, shown 29%, and each month counts only its own dates: " + t.month("2026-12"));
        Texts.greek = before;
    }

    /** His own passages (DailyWorkStore 536-571) and the passage of the day (574-579, TodayPane 109-110). */
    private static void passages() {
        Memory disk = new Memory();
        Today t = fresh(disk);
        Suites.check(t.passageOf("2026-12-08") == null, "with no passage there is no passage of the day");
        Suites.check(!t.addPassage("A title", "   ", 1) && t.passages().isEmpty() && disk.passages.isEmpty(), "a passage needs its body");
        t.addPassage("  ", "  The older one  ", 10);
        t.addPassage("  From the book  ", "The newer one", 20);
        List<Today.Passage> list = t.passages();
        Suites.check(list.size() == 2 && list.get(0).body.equals("The newer one") && list.get(0).title.equals("From the book")
            && list.get(1).body.equals("The older one") && list.get(1).title.isEmpty() && disk.passages.size() == 2,
            "passages are saved trimmed, the title may be empty, and the newest comes first");
        Today.Passage onFileOld = disk.passages.get(list.get(1).id), onFileNew = disk.passages.get(list.get(0).id);
        Suites.check(onFileOld.title.isEmpty() && onFileOld.body.equals("The older one") && onFileOld.added == 10
            && onFileNew.title.equals("From the book") && onFileNew.body.equals("The newer one") && onFileNew.added == 20,
            "the file gets each passage as it is shown: title and body trimmed, and its time");
        // Day of the year: 1 Jan is 1 (odd), 2 Jan is 2 (even), 31 Dec 2026 is 365, 31 Dec 2028 is 366 (a leap year).
        Suites.check(t.passageOf("2026-01-02").body.equals("The newer one") && t.passageOf("2026-01-01").body.equals("The older one")
            && t.passageOf("2026-12-08").body.equals("The newer one") && t.passageOf("2026-12-31").body.equals("The older one"),
            "with two passages the newest is the passage of an even day of the year and the older of an odd one");
        t.addPassage("", "The newest of three", 30);
        Suites.check(t.passageOf("2026-12-31").body.equals("The older one") && t.passageOf("2028-12-31").body.equals("The newest of three")
            && t.passageOf("2026-01-01").body.equals("The newer one"),
            "with three: day 365 is the third (the oldest), day 366 of a leap year the first, day 1 the second");
        long newer = t.passages().get(1).id;
        boolean deleted = t.deletePassage(newer);
        Suites.check(deleted && t.passages().size() == 2 && t.passages().get(0).body.equals("The newest of three") && t.passages().get(1).body.equals("The older one")
            && !disk.passages.containsKey(newer), "Delete takes one passage out of the list and the file");
        Suites.check(!t.deletePassage(9999) && t.passages().size() == 2, "a passage that is not there is not deleted");
        List<Today.Passage> onFile = new ArrayList<>(disk.passages.values());   // read as the store reads them: the newest id first
        java.util.Collections.reverse(onFile);
        Today again = new Today(disk, true, new ArrayList<>(), onFile);
        Suites.check(again.passages().size() == 2 && again.passageOf("2026-01-02").body.equals("The newest of three"),
            "the passages read again keep their order, the newest first");
    }

    /** The export (DailyWorkStore 790-806): every aim and passage under the first app's keys, and no reminder settings. */
    private static void export() throws Exception {
        Today t = fresh(new Memory());
        t.saveAim("2026-12-07", "Say \"no\" once\nand mean it", "Ένα «όχι»", 1);
        t.review("2026-12-07", Today.LOST, 2);
        t.saveAim("2026-12-08", "Sense the belly", "", 3);
        t.addPassage("Gurdjieff", "Remember yourself always and everywhere.", 4);
        t.addPassage("", "Μια δική μου φράση", 5);
        Map<String, Object> root = Json.object(t.export());
        List<?> aims = (List<?>) root.get("aims"), notes = (List<?>) root.get("personal_notes");
        Suites.check(root.keySet().equals(new java.util.HashSet<>(Arrays.asList("aims", "personal_notes"))) && aims.size() == 2 && notes.size() == 2,
            "the export holds the aims and the passages, and nothing else: " + root.keySet());
        Map<?, ?> lost = (Map<?, ?>) aims.get(0), open = (Map<?, ?>) aims.get(1);
        Suites.check(lost.keySet().equals(new java.util.HashSet<>(Arrays.asList("date", "text", "verdict", "reflection")))
            && "2026-12-07".equals(lost.get("date")) && "Say \"no\" once\nand mean it".equals(lost.get("text")) && Today.LOST.equals(lost.get("verdict"))
            && "Ένα «όχι»".equals(lost.get("reflection")) && "2026-12-08".equals(open.get("date")) && Today.PENDING.equals(open.get("verdict")),
            "each aim has its date, text, verdict and reflection, under the first app's keys, quotes and lines kept");
        Suites.check(Today.PENDING.equals("pending") && Today.KEPT.equals("kept") && Today.LOST.equals("lost"),
            "the verdicts are written with the first app's words (DailyWorkStore 33-35)");
        String[] doc = t.export().split("\n", -1);
        Suites.check(doc.length == 9 && doc[0].equals("{\"aims\": [") && doc[3].equals("],") && doc[4].equals("\"personal_notes\": [") && doc[7].equals("]}") && doc[8].isEmpty()
            && doc[1].startsWith("  {") && doc[1].endsWith("},") && doc[2].endsWith("}") && doc[5].endsWith("},") && doc[6].endsWith("}"),
            "the export is one document, one entry to a line, with nothing after its closing brace");
        Map<?, ?> newest = (Map<?, ?>) notes.get(0), older = (Map<?, ?>) notes.get(1);
        Suites.check(newest.keySet().equals(new java.util.HashSet<>(Arrays.asList("title", "body", "starred")))
            && "".equals(newest.get("title")) && "Μια δική μου φράση".equals(newest.get("body")) && Boolean.FALSE.equals(newest.get("starred"))
            && "Gurdjieff".equals(older.get("title")),
            "each passage has its title, body and starred (false), the newest first");
        File dir = Files.createTempDirectory("fw2-today").toFile();
        File old = new File(dir, "daily_work_export.json");
        Files.write(old.toPath(), "the last export".getBytes(StandardCharsets.UTF_8));
        File written = t.writeExport(dir);
        String[] left = dir.list();
        Suites.check(written != null && written.equals(old) && Suites.text(old).equals(t.export()) && left != null && left.length == 1,
            "Export writes daily_work_export.json over the last one, and leaves no other file: " + Arrays.toString(left));
        old.delete();
        dir.delete();
    }

    /** A store that cannot be read: the warning, every save and the export refused, and the file never asked (TodayPane 43, DailyWorkStore 737 and 810). */
    private static void unreadable() throws Exception {
        Memory disk = new Memory();
        Today t = new Today(disk, false, new ArrayList<>(), new ArrayList<>());
        File dir = Files.createTempDirectory("fw2-today").toFile();
        File old = new File(dir, "daily_work_export.json");
        Files.write(old.toPath(), "the last export".getBytes(StandardCharsets.UTF_8));
        boolean refused = !t.readable() && !t.saveAim("2026-12-08", "An aim", "", 1) && !t.saveAim("2026-12-08", "", null, 1) && !t.review("2026-12-08", Today.KEPT, 2)
            && !t.addPassage("", "A passage", 3) && !t.deletePassage(1) && t.export() == null && t.writeExport(dir) == null;
        // The app never has an unreadable store with something in it (TodayStore.read gives it empty); the refusals hold even so.
        disk.passages.put(7L, new Today.Passage(7, "", "Held", 1));
        Today held = new Today(disk, false, Arrays.asList(new Today.Aim("2026-12-08", "Held", Today.PENDING, "", 1)), new ArrayList<>(disk.passages.values()));
        refused = refused && !held.saveAim("2026-12-08", "", null, 2) && !held.review("2026-12-08", Today.KEPT, 3) && !held.deletePassage(7)
            && disk.passages.size() == 1;
        Suites.check(refused && disk.calls == 0 && Suites.text(old).equals("the last export") && dir.list().length == 1,
            "with the store unreadable every save and the export are refused, the file is never written, and the last export stays");
        old.delete();
        dir.delete();
    }

    /** A write that fails changes nothing in what is shown (DailyWorkStore 304-305: memory changes only after the file). */
    private static void failedWrites() {
        Memory disk = new Memory();
        Today t = fresh(disk);
        t.saveAim("2026-12-08", "Kept as it was", "a note", 1);
        t.addPassage("", "Stays", 2);
        disk.fail = true;
        boolean none = !t.saveAim("2026-12-08", "Changed", null, 3) && !t.saveAim("2026-12-08", "", null, 4) && !t.review("2026-12-08", Today.KEPT, 5)
            && !t.addPassage("", "New", 6) && !t.deletePassage(t.passages().get(0).id);
        Today.Aim a = t.aim("2026-12-08");
        Suites.check(none && a != null && a.text.equals("Kept as it was") && a.verdict.equals(Today.PENDING) && a.reflection.equals("a note")
            && t.passages().size() == 1 && t.passages().get(0).body.equals("Stays"),
            "when the file refuses a write, the aim and the passages stay as they were");
    }

    /** When the next reminder comes (WorkPingScheduler 19-45), two hours ahead of UTC; each expected time is worked by hand from those lines. */
    private static void reminderTimes() {
        ZoneId zone = ZoneOffset.ofHours(2);
        String[][] cases = {   // now, a day, the hours, the draw, the minute, expected
            {"2026-12-08T10:00:00", "3", "9", "21", "0.5", "0", "2026-12-08T14:00:00"},           // a mean gap of four hours, at the middle of the draw
            {"2026-12-08T10:00:00", "3", "9", "21", "0", "0", "2026-12-08T12:36:00"},              // the smallest draw: 0.65 of it
            {"2026-12-08T10:00:00", "3", "9", "21", "max", "0", "2026-12-08T15:23:59.999"},        // the largest, 1 - 2^-53: 1.3499999999999999 of it
            {"2026-12-08T09:10:00", "12", "9", "10", "0.5", "0", "2026-12-08T09:30:00"},           // a gap is never under 20 minutes
            {"2026-12-08T03:00:00.250", "3", "9", "21", "0.5", "44", "2026-12-08T09:44:00.250"},   // before the hours: into their first 45 minutes
            {"2026-12-08T19:00:00", "3", "9", "21", "0.5", "0", "2026-12-09T09:00:00"},            // after them: the next day
            {"2026-11-30T19:00:00", "3", "9", "21", "0.5", "30", "2026-12-01T09:30:00"},           // over the end of a month
            {"2026-12-08T17:00:00", "3", "9", "21", "0.5", "5", "2026-12-09T09:05:00"},            // 21:00 itself is after them
            {"2026-12-08T16:59:00", "3", "9", "21", "0.5", "5", "2026-12-08T20:59:00"},
            {"2026-12-08T10:00:00", "99", "9", "21", "0.5", "0", "2026-12-08T11:00:00"},           // more than 12 a day counts as 12
            {"2026-12-08T07:00:00", "0", "9", "21", "0", "0", "2026-12-08T14:48:00"},              // fewer than 1 as 1
        };
        StringBuilder wrong = new StringBuilder();
        for (String[] c : cases) {
            long now = LocalDateTime.parse(c[0]).atZone(zone).toInstant().toEpochMilli();
            long at = Today.reminderAt(now, Integer.parseInt(c[1]), Integer.parseInt(c[2]), Integer.parseInt(c[3]), c[4].equals("max") ? Math.nextDown(1.0) : Double.parseDouble(c[4]),
                Integer.parseInt(c[5]), zone);
            LocalDateTime got = Instant.ofEpochMilli(at).atZone(zone).toLocalDateTime();
            if (!got.equals(LocalDateTime.parse(c[6]))) wrong.append(c[0]).append(" with ").append(c[1]).append(" a day gave ").append(got).append(", not ").append(c[6]).append("; ");
        }
        Suites.check(wrong.length() == 0, "the next reminder comes 0.65 to 1.35 mean gaps ahead, never under 20 minutes, and one outside the hours moves into the next window's first 45 minutes: " + wrong);
        long now = 1_000_000L, byRule = 9_000_000L;
        String test = "gr.fourthway.brainlink2.test", normal = "gr.fourthway.brainlink2";
        Suites.check(Today.nextReminder(test, true, now, byRule) == now + 60_000L && Today.nextReminder(test, false, now, byRule) == byRule
            && Today.nextReminder(normal, true, now, byRule) == byRule && Today.nextReminder(normal, false, now, byRule) == byRule,
            "the test build's first reminder after turning them on comes a minute ahead; every later one, and each of the normal build's, at the rule's time");
        int set = Today.SET_NEXT, show = Today.SHOW;
        Suites.check(Today.onCall(false, true, false, true) == (set | show) && Today.onCall(false, true, true, true) == set && Today.onCall(false, true, false, false) == set
            && Today.onCall(true, true, false, true) == set && Today.onCall(false, false, false, true) == 0 && Today.onCall(true, false, false, true) == 0,
            "a reminder that is due sets the next one and is shown, but not while a recording runs or without the permission; a restart of the phone sets the next one; turned off, nothing");
    }

    /** His settings (DailyWorkStore 588-616, at first 634-643), the prompt of a reminder (618-628) and the card's line (TodayPane 136-140). */
    private static void reminders() {
        Memory disk = new Memory();
        Today t = fresh(disk);
        Today.Reminders first = t.reminders();
        Suites.check(!first.on && first.perDay == 3 && first.bell && first.prompts.isEmpty(), "at first the reminders are off, three a day, with the sitting bell on and no prompts of his own");
        boolean greek = Texts.greek;
        Texts.greek = true;
        Suites.check(t.prompt(0).equals("Στάσου. Θυμήσου τον εαυτό σου τώρα.") && t.prompt(4).equals("Είσαι παρών στο σώμα σου αυτή τη στιγμή;") && t.prompt(-1).equals("Τι παρατηρεί αυτή τη στιγμή;"),
            "with no prompts of his own a reminder shows one of the three built in, by its seed");
        Suites.check(Texts.remindersOn(4).equals("Ενεργές · 4/ημέρα (9:00–21:00) · σιωπή σε συνεδρία") && Texts.remindersCount(4).equals("Υπενθυμίσεις/ημέρα: 4\nΏρες (σταθερές): 9:00 – 21:00"),
            "the card's line and the dialog's count read as the first app's: " + Texts.remindersOn(4));
        Texts.greek = greek;
        boolean saved = t.saveReminders(new Today.Reminders(true, 99, false, "  Stop.  \n\n Where is my attention?\r\n"));
        Today.Reminders r = t.reminders();
        Suites.check(saved && r.on && r.perDay == 12 && !r.bell && r.prompts.equals(Arrays.asList("Stop.", "Where is my attention?")) && new Today.Reminders(true, 0, true, "").perDay == 1,
            "saved, the count is held between 1 and 12 and his prompts are one to a line, trimmed, the empty lines dropped");
        Suites.check(t.prompt(0).equals("Stop.") && t.prompt(3).equals("Where is my attention?") && t.prompt(-1).equals("Where is my attention?"), "with prompts of his own a reminder shows one of them");
        Today.Reminders back = new Today(disk, true, new ArrayList<>(), new ArrayList<>(), disk.settings).reminders(), off = back.turned(false);
        Suites.check(back.on && back.perDay == 12 && !back.bell && back.promptsText().equals("Stop.\nWhere is my attention?") && !off.on && off.perDay == 12 && !off.bell && off.prompts.equals(r.prompts),
            "what was saved is read back from the file, and turning them off keeps the rest");
        Suites.check(!t.export().contains("Stop."), "the export holds no reminder settings");
        disk.fail = true;
        Suites.check(!t.saveReminders(new Today.Reminders(false, 5, true, "")) && t.reminders().on && t.reminders().perDay == 12, "when the file refuses, the settings stay as they were");
        int calls = disk.calls;
        Today closed = new Today(disk, false, new ArrayList<>(), new ArrayList<>(), disk.settings);
        Map<String, String> broken = new TreeMap<>();
        broken.put("reminders", "{not json");
        Suites.check(!closed.saveReminders(new Today.Reminders(false, 5, true, "")) && disk.calls == calls && new Today(disk, true, new ArrayList<>(), new ArrayList<>(), broken).reminders().bell,
            "an unreadable store refuses the settings without asking the file, and a row that cannot be read gives the first settings");
    }

    /** The tab numbers and active destination from PracticeActivity 50-57, 356-371. */
    private static void tabs() {
        Suites.check(Today.TODAY == 0 && Today.DAY == 2 && Today.PRACTICE == 3 && Today.HISTORY == 4 && Today.SETTINGS == 7,
            "Today, Day, Practice, History and Settings occupy the first app's places");
        Recorder.Snapshot state = new Recorder.Snapshot();
        Suites.check(Today.JOURNAL == 6, "Journal takes tab 6, after the reserved Insights place");
        for (int shown : new int[] {0, 1, 2, 3, 4, Today.INSIGHTS, 6, 7}) {
            for (Recorder.Phase phase : Recorder.Phase.values()) {
                for (boolean day : new boolean[] {false, true}) {
                    state.phase = phase;
                    state.day = day;   // idle can still name the day recording that just finished
                    int running = phase == Recorder.Phase.REFERENCE || !day ? 3 : 2;
                    Suites.check(Today.tab(Today.Way.MADE, shown, state) == (phase == Recorder.Phase.IDLE ? 0 : running)
                        && Today.tab(Today.Way.NOTIFICATION, shown, state) == (phase == Recorder.Phase.IDLE ? shown : running),
                        "launch and notification from tab " + shown + " during " + phase + ", day=" + day);
                    Suites.check(Today.tab(Today.Way.RETURN, shown, state) == shown
                        && Today.tab(Today.Way.BACK_KEY, shown, state) == (shown == 0 ? -1 : 0), "return and Back keep their destinations");
                    Suites.check(Today.tab(Today.Way.PILL, shown, state) == 1, "headset pill opens Live in every phase");
                    Suites.check(Today.tab(Today.Way.OBSERVE, shown, state) == 6 && Today.tab(Today.Way.SIGNAL, shown, state) == 1,
                        "Observe opens Journal and EEG opens Live, including during a recording");
                    for (Today.Way shortcut : new Today.Way[] {Today.Way.FORGET, Today.Way.SITTING})
                        Suites.check(Today.tab(shortcut, shown, state) == 3, shortcut + " opens Practice, even during a day recording");
                }
            }
        }
    }
}
